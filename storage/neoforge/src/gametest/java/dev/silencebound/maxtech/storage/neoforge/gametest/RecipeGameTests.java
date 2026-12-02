package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The Recipe Book's api types (recipe book PR 2): the recipe codec keeps every field of every worker type, substitute
 * switches and per-slot overrides survive a save, and recipes the api refuses (smithing or stonecutting on a machine,
 * an override or picked key of another kind than its slot, since PR 4) do not decode.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class RecipeGameTests {
    private static final String[] NAMES = {"recipe_codec_round_trip", "recipe_overrides_survive_save",
            "recipe_codec_refusals"};
    private static final StoredKey<ItemKey> IRON_ORE = StorageKeys.of(ItemKey.of(Items.IRON_ORE));
    private static final StoredKey<ItemKey> IRON = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final StoredKey<ItemKey> COAL = StorageKeys.of(ItemKey.of(Items.COAL));
    private static final StoredKey<FluidKey> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));

    static {
        register(NAMES[0], RecipeGameTests::codecRoundTrip);
        register(NAMES[1], RecipeGameTests::overridesSurviveSave);
        register(NAMES[2], RecipeGameTests::refusals);
    }

    private RecipeGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("recipe"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 100);
        }
    }

    private static PatternInput input(PatternIngredient ingredient, long amount) {
        return new PatternInput(ingredient, amount, Optional.empty(), false);
    }

    /**
     * A processing recipe with every field off its default: a group target, a tag input, a fluid input on a face, a
     * returned input, a chance byproduct, both substitute switches and an override of each kind.
     */
    static Recipe processing() {
        return new Recipe(UUID.fromString("6a3f1d2e-0000-4000-8000-00000000abcd"), Recipe.Mode.PROCESSING,
                List.of(input(new PatternIngredient.ItemTag(ItemTags.COALS), 1),
                        new PatternInput(new PatternIngredient.Exact(WATER), 250, Optional.of(Direction.UP), false),
                        new PatternInput(new PatternIngredient.Exact(IRON_ORE), 2, Optional.empty(), true)),
                List.of(COAL, WATER, IRON_ORE),
                List.of(new PatternOutput(IRON, 2, 1f), new PatternOutput(COBBLE, 1, 0.25f)),
                Optional.of(ResourceLocation.fromNamespaceAndPath("othermod", "mixing")),
                Optional.of(ResourceLocation.fromNamespaceAndPath("othermod", "iron_mix")),
                new WorkerType.Machine(new WorkerType.Target.Group("smelters")), -3, false, Recipe.Source.RECORDED,
                new Recipe.Substitutes(true, true),
                Map.of(0, new Recipe.SlotOverride.PinExact(StorageKeys.of(ItemKey.of(Items.CHARCOAL))), 1,
                        new Recipe.SlotOverride.OpenTag(
                                TagKey.create(Registries.FLUID, ResourceLocation.fromNamespaceAndPath("c", "water"))),
                        2, new Recipe.SlotOverride.OpenTag(ItemTags.IRON_ORES)));
    }

    /** One recipe per worker type and target, plus the smithing and stonecutting layouts. */
    static List<Recipe> samples() {
        PatternInput ore = input(new PatternIngredient.Exact(IRON_ORE), 1);
        List<PatternOutput> iron = List.of(new PatternOutput(IRON, 1, 1f));
        return List.of(processing(),
                new Recipe(UUID.randomUUID(), Recipe.Mode.CRAFTING, List.of(ore, ore), List.of(IRON_ORE, IRON_ORE),
                        iron, Optional.empty(), Optional.empty(), WorkerType.crafter(), 5, true, Recipe.Source.MANUAL,
                        new Recipe.Substitutes(true, false), Map.of()),
                new Recipe(UUID.randomUUID(), Recipe.Mode.PROCESSING, List.of(), List.of(),
                        List.of(new PatternOutput(COBBLE, 1, 1f)), Optional.empty(), Optional.empty(),
                        new WorkerType.Generator(new WorkerType.Target.Block(
                                ResourceLocation.fromNamespaceAndPath("othermod", "cobble_gen"))),
                        1, true, Recipe.Source.MANUAL, Recipe.Substitutes.NONE, Map.of()),
                new Recipe(UUID.randomUUID(), Recipe.Mode.STONECUTTING, List.of(ore), List.of(IRON_ORE), iron,
                        Optional.of(ResourceLocation.withDefaultNamespace("stonecutting")), Optional.empty(),
                        WorkerType.crafter(), 0, true, Recipe.Source.DETECTED, new Recipe.Substitutes(false, true),
                        Map.of()),
                new Recipe(UUID.randomUUID(), Recipe.Mode.SMITHING, List.of(ore, ore, ore),
                        List.of(IRON_ORE, IRON_ORE, IRON_ORE), iron, Optional.empty(), Optional.empty(),
                        WorkerType.crafter(), 0, true, Recipe.Source.MANUAL, Recipe.Substitutes.NONE,
                        Map.of(1, new Recipe.SlotOverride.PinExact(IRON_ORE))));
    }

    private static RegistryOps<JsonElement> json(GameTestHelper helper) {
        return helper.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
    }

    /** Every sample comes back equal through JSON, so a field the codec drops or defaults fails. */
    private static void codecRoundTrip(GameTestHelper helper) {
        RegistryOps<JsonElement> ops = json(helper);
        for (Recipe recipe : samples()) {
            JsonElement encoded = RecipeCodecs.RECIPE.encodeStart(ops, recipe).getOrThrow();
            Recipe back = RecipeCodecs.RECIPE.parse(ops, encoded).getOrThrow();
            helper.assertValueEqual(back, recipe, "round trip of " + recipe.mode() + " for " + recipe.worker());
        }
        helper.succeed();
    }

    /** Through NBT, the save format: overrides by slot and both substitute switches come back. */
    private static void overridesSurviveSave(GameTestHelper helper) {
        RegistryOps<Tag> ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Recipe recipe = processing();
        Tag saved = RecipeCodecs.RECIPE.encodeStart(ops, recipe).getOrThrow();
        Recipe loaded = RecipeCodecs.RECIPE.parse(ops, saved).getOrThrow();
        helper.assertValueEqual(loaded.substitutes(), new Recipe.Substitutes(true, true), "substitutes");
        helper.assertValueEqual(loaded.override(0),
                Optional.of(new Recipe.SlotOverride.PinExact(StorageKeys.of(ItemKey.of(Items.CHARCOAL)))), "slot 0");
        helper.assertValueEqual(loaded.override(1), recipe.override(1), "slot 1, a fluid tag");
        helper.assertValueEqual(loaded.override(2), Optional.of(new Recipe.SlotOverride.OpenTag(ItemTags.IRON_ORES)),
                "slot 2, an item tag");
        helper.assertValueEqual(loaded.overrides().size(), 3, "override count");
        helper.assertValueEqual(loaded.enabled(), false, "enabled");
        helper.succeed();
    }

    /**
     * Recipes the api refuses are decode errors, not exceptions, and the api constructors refuse them too. Every case
     * is checked before the test fails, so the failure names each case that got through.
     */
    private static void refusals(GameTestHelper helper) {
        RegistryOps<JsonElement> ops = json(helper);
        List<Recipe> samples = samples();
        Recipe processing = samples.get(0);
        Recipe crafting = samples.get(1);
        Recipe stonecutting = samples.get(3);
        Recipe smithing = samples.get(4);
        List<String> accepted = new ArrayList<>();
        refuse(ops, accepted, processing, "the unchanged sample", json -> {
        });
        if (!accepted.isEmpty()) {
            accepted.clear();
        } else {
            throw new GameTestAssertException("the unchanged sample does not decode");
        }

        refuse(ops, accepted, processing, "a crafting recipe for a machine",
                json -> json.addProperty("mode", "crafting"));
        refuse(ops, accepted, processing, "a generator recipe with inputs",
                json -> json.getAsJsonObject("worker").addProperty("type", "generator"));
        refuse(ops, accepted, processing, "an override without an input",
                json -> override(json, 2).addProperty("slot", 3));
        refuse(ops, accepted, processing, "a slot overridden twice", json -> override(json, 2).addProperty("slot", 1));
        refuse(ops, accepted, processing, "a blank group label", json -> target(json).addProperty("label", " "));
        refuse(ops, accepted, processing, "a 65 character group label",
                json -> target(json).addProperty("label", "g".repeat(WorkerType.Target.MAX_LABEL + 1)));
        refuse(ops, accepted, crafting, "an unknown mode", json -> json.addProperty("mode", "baking"));
        refuse(ops, accepted, processing, "an unknown source", json -> json.addProperty("source", "stolen"));
        refuse(ops, accepted, processing, "an unknown worker type",
                json -> json.getAsJsonObject("worker").addProperty("type", "robot"));
        refuse(ops, accepted, processing, "an unknown target type", json -> target(json).addProperty("type", "planet"));
        refuse(ops, accepted, processing, "an unknown override type",
                json -> override(json, 0).getAsJsonObject("override").addProperty("type", "block_tag"));
        refuse(ops, accepted, processing, "a Crafter running a processing recipe", json -> crafter(json));
        refuse(ops, accepted, processing, "no outputs", json -> json.add("outputs", new JsonArray()));
        refuse(ops, accepted, processing, "an energy pin",
                json -> override(json, 0).getAsJsonObject("override").add("key", StoredKey.CODEC
                        .encodeStart(ops, new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE)).getOrThrow()));
        refuse(ops, accepted, processing, "a fluid pin on an item slot", json -> override(json, 0)
                .getAsJsonObject("override").add("key", StoredKey.CODEC.encodeStart(ops, WATER).getOrThrow()));
        refuse(ops, accepted, processing, "an item tag opened on a fluid slot", json -> {
            JsonObject open = override(json, 1).getAsJsonObject("override");
            open.addProperty("type", "item_tag");
            open.addProperty("tag", "minecraft:logs");
        });
        refuse(ops, accepted, processing, "a picked key other than the exact input's",
                json -> json.getAsJsonArray("picked").set(2, StoredKey.CODEC.encodeStart(ops, IRON).getOrThrow()));
        refuse(ops, accepted, processing, "a fluid picked for an item tag",
                json -> json.getAsJsonArray("picked").set(0, StoredKey.CODEC.encodeStart(ops, WATER).getOrThrow()));
        refuse(ops, accepted, processing, "a picked key missing", json -> json.getAsJsonArray("picked").remove(2));
        refuse(ops, accepted, crafting, "ten crafting inputs", json -> inputs(json, 10));
        refuse(ops, accepted, crafting, "a crafting recipe without inputs", json -> inputs(json, 0));
        refuse(ops, accepted, smithing, "two smithing inputs", json -> inputs(json, 2));
        refuse(ops, accepted, stonecutting, "two stonecutting inputs", json -> inputs(json, 2));
        refuse(ops, accepted, stonecutting, "a stonecutting recipe for a machine", json -> machine(json));
        refuse(ops, accepted, smithing, "a smithing recipe for a machine", json -> machine(json));

        refuseNew(accepted, "an energy pin (api)",
                () -> new Recipe.SlotOverride.PinExact(new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE)));
        refuseNew(accepted, "a block tag override (api)", () -> new Recipe.SlotOverride.OpenTag(
                TagKey.create(Registries.BLOCK, ResourceLocation.withDefaultNamespace("logs"))));
        refuseNew(accepted, "a 65 character group label (api)",
                () -> new WorkerType.Target.Group("g".repeat(WorkerType.Target.MAX_LABEL + 1)));
        refuseNew(accepted, "a stonecutting recipe for a machine (api)",
                () -> new Recipe(UUID.randomUUID(), Recipe.Mode.STONECUTTING, stonecutting.inputs(),
                        stonecutting.picked(), stonecutting.outputs(), Optional.empty(), Optional.empty(),
                        new WorkerType.Machine(
                                new WorkerType.Target.Block(ResourceLocation.withDefaultNamespace("stonecutter"))),
                        0, true, Recipe.Source.MANUAL, Recipe.Substitutes.NONE, Map.of()));
        helper.assertTrue(accepted.isEmpty(), "accepted: " + String.join("; ", accepted));
        helper.succeed();
    }

    /** Encodes {@code recipe}, changes the JSON and notes {@code name} when it still decodes. */
    private static void refuse(RegistryOps<JsonElement> ops, List<String> accepted, Recipe recipe, String name,
            Consumer<JsonObject> change) {
        JsonObject json = RecipeCodecs.RECIPE.encodeStart(ops, recipe).getOrThrow().getAsJsonObject().deepCopy();
        change.accept(json);
        if (RecipeCodecs.RECIPE.parse(ops, json).isSuccess()) {
            accepted.add(name);
        }
    }

    /** Notes {@code name} when {@code make} does not throw {@link IllegalArgumentException}. */
    private static void refuseNew(List<String> accepted, String name, Runnable make) {
        try {
            make.run();
            accepted.add(name);
        } catch (IllegalArgumentException expected) {
            // refused, as it should be
        }
    }

    private static JsonObject target(JsonObject json) {
        return json.getAsJsonObject("worker").getAsJsonObject("target");
    }

    /** The override entry of input slot {@code slot}. */
    private static JsonObject override(JsonObject json, int slot) {
        for (JsonElement entry : json.getAsJsonArray("overrides")) {
            if (entry.getAsJsonObject().get("slot").getAsInt() == slot) {
                return entry.getAsJsonObject();
            }
        }
        throw new GameTestAssertException("no override for slot " + slot);
    }

    /** The first input and its picked key repeated {@code count} times. */
    private static void inputs(JsonObject json, int count) {
        JsonElement first = json.getAsJsonArray("inputs").get(0);
        JsonElement firstPicked = json.getAsJsonArray("picked").get(0);
        JsonArray inputs = new JsonArray();
        JsonArray picked = new JsonArray();
        for (int i = 0; i < count; i++) {
            inputs.add(first.deepCopy());
            picked.add(firstPicked.deepCopy());
        }
        json.add("inputs", inputs);
        json.add("picked", picked);
    }

    private static void crafter(JsonObject json) {
        JsonObject worker = new JsonObject();
        worker.addProperty("type", "crafter");
        json.add("worker", worker);
    }

    private static void machine(JsonObject json) {
        JsonObject target = new JsonObject();
        target.addProperty("type", "block");
        target.addProperty("id", "minecraft:stonecutter");
        JsonObject worker = new JsonObject();
        worker.addProperty("type", "machine");
        worker.add("target", target);
        json.add("worker", worker);
    }
}
