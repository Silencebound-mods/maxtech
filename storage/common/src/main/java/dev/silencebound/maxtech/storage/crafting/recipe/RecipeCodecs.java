package dev.silencebound.maxtech.storage.crafting.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;

/**
 * Codecs for the api recipe types, which carry none of their own (like {@link PatternCodecs}, whose input, output and
 * key codecs they reuse). Recipes are player data (the book save, the share item, payloads), so list sizes are capped
 * and the records' constructor checks turn into decode errors. Enums and variants are saved by lower-case name, never
 * by ordinal.
 */
public final class RecipeCodecs {
    private static final Codec<Recipe.Mode> MODE = enumCodec(Recipe.Mode.values(), "recipe mode");
    private static final Codec<Recipe.Source> SOURCE = enumCodec(Recipe.Source.values(), "recipe source");

    private static final Codec<String> LABEL = Codec.string(1, WorkerType.Target.MAX_LABEL);

    private static final MapCodec<WorkerType.Target.RecipeType> RECIPE_TYPE_TARGET = ResourceLocation.CODEC
            .fieldOf("id").xmap(WorkerType.Target.RecipeType::new, WorkerType.Target.RecipeType::id);
    private static final MapCodec<WorkerType.Target.Block> BLOCK_TARGET = ResourceLocation.CODEC.fieldOf("id")
            .xmap(WorkerType.Target.Block::new, WorkerType.Target.Block::id);
    private static final MapCodec<WorkerType.Target.Group> GROUP_TARGET = LABEL
            .validate(
                    label -> label.isBlank() ? DataResult.error(() -> "blank group label") : DataResult.success(label))
            .fieldOf("label").xmap(WorkerType.Target.Group::new, WorkerType.Target.Group::label);

    /** A worker target as {@code {"type": "recipe_type"|"block"|"group", ...}}. */
    public static final Codec<WorkerType.Target> TARGET = typeName("recipe_type", "block", "group").dispatch("type",
            RecipeCodecs::targetType, RecipeCodecs::targetCodec);

    /** A Crafter with an optional group label; a Crafter saved before labels reads as any Crafter. */
    private static final MapCodec<WorkerType.Crafter> CRAFTER = LABEL
            .validate(
                    label -> label.isBlank() ? DataResult.error(() -> "blank group label") : DataResult.success(label))
            .optionalFieldOf("label").xmap(WorkerType.Crafter::new, WorkerType.Crafter::label);
    private static final MapCodec<WorkerType.Machine> MACHINE = TARGET.fieldOf("target").xmap(WorkerType.Machine::new,
            WorkerType.Machine::target);
    private static final MapCodec<WorkerType.Generator> GENERATOR = TARGET.fieldOf("target")
            .xmap(WorkerType.Generator::new, WorkerType.Generator::target);

    /** A worker type as {@code {"type": "crafter"|"machine"|"generator", ...}}. */
    public static final Codec<WorkerType> WORKER_TYPE = typeName("crafter", "machine", "generator").dispatch("type",
            RecipeCodecs::workerType, RecipeCodecs::workerCodec);

    public static final Codec<Recipe.Substitutes> SUBSTITUTES = RecordCodecBuilder.create(instance -> instance
            .group(Codec.BOOL.optionalFieldOf("items", false).forGetter(Recipe.Substitutes::items),
                    Codec.BOOL.optionalFieldOf("fluids", false).forGetter(Recipe.Substitutes::fluids))
            .apply(instance, Recipe.Substitutes::new));

    private static final MapCodec<Recipe.SlotOverride.PinExact> PIN = PatternCodecs.KEY.fieldOf("key")
            .xmap(Recipe.SlotOverride.PinExact::new, Recipe.SlotOverride.PinExact::key);
    private static final MapCodec<Recipe.SlotOverride.OpenTag> ITEM_TAG = TagKey.codec(Registries.ITEM).fieldOf("tag")
            .xmap(Recipe.SlotOverride.OpenTag::new, open -> TagKey.create(Registries.ITEM, open.tag().location()));
    private static final MapCodec<Recipe.SlotOverride.OpenTag> FLUID_TAG = TagKey.codec(Registries.FLUID).fieldOf("tag")
            .xmap(Recipe.SlotOverride.OpenTag::new, open -> TagKey.create(Registries.FLUID, open.tag().location()));

    /** A slot override as {@code {"type": "pin"|"item_tag"|"fluid_tag", ...}}. */
    public static final Codec<Recipe.SlotOverride> SLOT_OVERRIDE = typeName("pin", "item_tag", "fluid_tag")
            .dispatch("type", RecipeCodecs::overrideType, RecipeCodecs::overrideCodec);

    private static final Codec<Map.Entry<Integer, Recipe.SlotOverride>> OVERRIDE_ENTRY = RecordCodecBuilder
            .create(instance -> instance
                    .group(Codec.intRange(0, PatternCodecs.MAX_INPUTS - 1).fieldOf("slot").forGetter(Map.Entry::getKey),
                            SLOT_OVERRIDE.fieldOf("override").forGetter(Map.Entry::getValue))
                    .apply(instance, Map::entry));

    /** The overrides as a list of {@code {slot, override}}; a slot named twice is a decode error. */
    private static final Codec<Map<Integer, Recipe.SlotOverride>> OVERRIDES = OVERRIDE_ENTRY
            .listOf(0, PatternCodecs.MAX_INPUTS)
            .comapFlatMap(RecipeCodecs::overrides, map -> List.copyOf(new ArrayList<>(map.entrySet())));

    /** A whole recipe; a recipe the api refuses (inputs that do not fit the mode or worker) is a decode error. */
    public static final Codec<Recipe> RECIPE = RecordCodecBuilder.<Raw>create(instance -> instance
            .group(UUIDUtil.CODEC.fieldOf("id").forGetter(Raw::id), MODE.fieldOf("mode").forGetter(Raw::mode),
                    PatternCodecs.INPUT.listOf(0, PatternCodecs.MAX_INPUTS).fieldOf("inputs").forGetter(Raw::inputs),
                    PatternCodecs.KEY.listOf(0, PatternCodecs.MAX_INPUTS).fieldOf("picked").forGetter(Raw::picked),
                    PatternCodecs.OUTPUT.listOf(1, PatternCodecs.MAX_OUTPUTS).fieldOf("outputs")
                            .forGetter(Raw::outputs),
                    ResourceLocation.CODEC.optionalFieldOf("recipe_type").forGetter(Raw::recipeType),
                    ResourceLocation.CODEC.optionalFieldOf("recipe").forGetter(Raw::recipe),
                    WORKER_TYPE.fieldOf("worker").forGetter(Raw::worker),
                    Codec.INT.fieldOf("priority").forGetter(Raw::priority),
                    Codec.BOOL.fieldOf("enabled").forGetter(Raw::enabled),
                    SOURCE.fieldOf("source").forGetter(Raw::source),
                    SUBSTITUTES.optionalFieldOf("substitutes", Recipe.Substitutes.NONE).forGetter(Raw::substitutes),
                    OVERRIDES.optionalFieldOf("overrides", Map.of()).forGetter(Raw::overrides))
            .apply(instance, Raw::new)).flatXmap(RecipeCodecs::build, recipe -> DataResult.success(Raw.of(recipe)));

    public static final StreamCodec<RegistryFriendlyByteBuf, Recipe> STREAM_CODEC = ByteBufCodecs
            .fromCodecWithRegistries(RECIPE);

    private RecipeCodecs() {
    }

    /**
     * A variant's {@code type} name, checked before dispatch: a name not in {@code names} is a decode error instead of
     * a fallback variant.
     */
    private static Codec<String> typeName(String... names) {
        List<String> known = List.of(names);
        return Codec.STRING.validate(name -> known.contains(name)
                ? DataResult.success(name)
                : DataResult.error(() -> "unknown type: " + name));
    }

    private static <E extends Enum<E>> Codec<E> enumCodec(E[] values, String what) {
        return Codec.STRING.comapFlatMap(name -> {
            for (E value : values) {
                if (value.name().toLowerCase(Locale.ROOT).equals(name)) {
                    return DataResult.success(value);
                }
            }
            return DataResult.error(() -> "unknown " + what + ": " + name);
        }, value -> value.name().toLowerCase(Locale.ROOT));
    }

    private static String targetType(WorkerType.Target target) {
        return switch (target) {
            case WorkerType.Target.RecipeType type -> "recipe_type";
            case WorkerType.Target.Block block -> "block";
            case WorkerType.Target.Group group -> "group";
        };
    }

    private static MapCodec<? extends WorkerType.Target> targetCodec(String type) {
        return switch (type) {
            case "recipe_type" -> RECIPE_TYPE_TARGET;
            case "block" -> BLOCK_TARGET;
            case "group" -> GROUP_TARGET;
            default -> throw new IllegalStateException("unknown target type: " + type);
        };
    }

    private static String workerType(WorkerType worker) {
        return switch (worker) {
            case WorkerType.Crafter crafter -> "crafter";
            case WorkerType.Machine machine -> "machine";
            case WorkerType.Generator generator -> "generator";
        };
    }

    private static MapCodec<? extends WorkerType> workerCodec(String type) {
        return switch (type) {
            case "crafter" -> CRAFTER;
            case "generator" -> GENERATOR;
            case "machine" -> MACHINE;
            default -> throw new IllegalStateException("unknown worker type: " + type);
        };
    }

    private static String overrideType(Recipe.SlotOverride override) {
        return switch (override) {
            case Recipe.SlotOverride.PinExact pin -> "pin";
            case Recipe.SlotOverride.OpenTag open -> open.tag().isFor(Registries.FLUID) ? "fluid_tag" : "item_tag";
        };
    }

    private static MapCodec<? extends Recipe.SlotOverride> overrideCodec(String type) {
        return switch (type) {
            case "item_tag" -> ITEM_TAG;
            case "fluid_tag" -> FLUID_TAG;
            case "pin" -> PIN;
            default -> throw new IllegalStateException("unknown override type: " + type);
        };
    }

    private static DataResult<Map<Integer, Recipe.SlotOverride>> overrides(
            List<Map.Entry<Integer, Recipe.SlotOverride>> entries) {
        Map<Integer, Recipe.SlotOverride> map = new HashMap<>(entries.size());
        for (Map.Entry<Integer, Recipe.SlotOverride> entry : entries) {
            if (map.put(entry.getKey(), entry.getValue()) != null) {
                return DataResult.error(() -> "slot " + entry.getKey() + " overridden twice");
            }
        }
        return DataResult.success(map);
    }

    private static DataResult<Recipe> build(Raw raw) {
        try {
            return DataResult.success(new Recipe(raw.id, raw.mode, raw.inputs, raw.picked, raw.outputs, raw.recipeType,
                    raw.recipe, raw.worker, raw.priority, raw.enabled, raw.source, raw.substitutes, raw.overrides));
        } catch (IllegalArgumentException e) {
            return DataResult.error(e::getMessage);
        }
    }

    /** The fields before the api's checks. */
    private record Raw(UUID id, Recipe.Mode mode, List<PatternInput> inputs, List<StoredKey<?>> picked,
            List<PatternOutput> outputs, Optional<ResourceLocation> recipeType, Optional<ResourceLocation> recipe,
            WorkerType worker, int priority, boolean enabled, Recipe.Source source, Recipe.Substitutes substitutes,
            Map<Integer, Recipe.SlotOverride> overrides) {
        static Raw of(Recipe recipe) {
            return new Raw(recipe.id(), recipe.mode(), recipe.inputs(), recipe.picked(), recipe.outputs(),
                    recipe.recipeType(), recipe.recipe(), recipe.worker(), recipe.priority(), recipe.enabled(),
                    recipe.source(), recipe.substitutes(), recipe.overrides());
        }
    }
}
