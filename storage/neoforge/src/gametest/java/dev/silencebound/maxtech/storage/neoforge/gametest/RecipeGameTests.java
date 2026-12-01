package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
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
 * switches and per-slot overrides survive a save, and recipes the api refuses do not decode.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class RecipeGameTests {
    private static final String[] NAMES = {"recipe_codec_round_trip", "recipe_overrides_survive_save",
            "recipe_codec_refusals"};
    private static final KindKey<ItemKey> IRON_ORE = StorageKeys.of(ItemKey.of(Items.IRON_ORE));
    private static final KindKey<ItemKey> IRON = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));
    private static final KindKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final KindKey<FluidKey> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));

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
                new Recipe(UUID.randomUUID(), Recipe.Mode.CRAFTING, List.of(ore, ore), iron, Optional.empty(),
                        Optional.empty(), WorkerType.crafter(), 5, true, Recipe.Source.MANUAL,
                        new Recipe.Substitutes(true, false), Map.of()),
                new Recipe(UUID.randomUUID(), Recipe.Mode.PROCESSING, List.of(),
                        List.of(new PatternOutput(COBBLE, 1, 1f)), Optional.empty(), Optional.empty(),
                        new WorkerType.Generator(new WorkerType.Target.Block(
                                ResourceLocation.fromNamespaceAndPath("othermod", "cobble_gen"))),
                        1, true, Recipe.Source.MANUAL, Recipe.Substitutes.NONE, Map.of()),
                new Recipe(UUID.randomUUID(), Recipe.Mode.STONECUTTING, List.of(ore), iron,
                        Optional.of(ResourceLocation.withDefaultNamespace("stonecutting")), Optional.empty(),
                        new WorkerType.Machine(new WorkerType.Target.RecipeType(
                                ResourceLocation.withDefaultNamespace("stonecutting"))),
                        0, true, Recipe.Source.DETECTED, new Recipe.Substitutes(false, true), Map.of()),
                new Recipe(UUID.randomUUID(), Recipe.Mode.SMITHING, List.of(ore, ore, ore), iron, Optional.empty(),
                        Optional.empty(), WorkerType.crafter(), 0, true, Recipe.Source.MANUAL, Recipe.Substitutes.NONE,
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

    /** Recipes the api refuses are decode errors, not exceptions. */
    private static void refusals(GameTestHelper helper) {
        RegistryOps<JsonElement> ops = json(helper);
        String valid = RecipeCodecs.RECIPE.encodeStart(ops, processing()).getOrThrow().toString();
        helper.assertTrue(RecipeCodecs.RECIPE.parse(ops, JsonParser.parseString(valid)).isSuccess(), "the sample");
        String crafting = valid.replace("\"mode\":\"processing\"", "\"mode\":\"crafting\"");
        helper.assertTrue(RecipeCodecs.RECIPE.parse(ops, JsonParser.parseString(crafting)).isError(),
                "a crafting recipe for a machine decodes");
        String generator = valid.replace("\"type\":\"machine\"", "\"type\":\"generator\"");
        helper.assertTrue(RecipeCodecs.RECIPE.parse(ops, JsonParser.parseString(generator)).isError(),
                "a generator recipe with inputs decodes");
        String outOfRange = valid.replace("\"slot\":2", "\"slot\":3");
        helper.assertTrue(RecipeCodecs.RECIPE.parse(ops, JsonParser.parseString(outOfRange)).isError(),
                "an override without an input decodes");
        String twice = valid.replace("\"slot\":2", "\"slot\":1");
        helper.assertTrue(RecipeCodecs.RECIPE.parse(ops, JsonParser.parseString(twice)).isError(),
                "a slot overridden twice decodes");
        String blank = valid.replace("\"label\":\"smelters\"", "\"label\":\" \"");
        helper.assertTrue(RecipeCodecs.RECIPE.parse(ops, JsonParser.parseString(blank)).isError(),
                "a blank group label decodes");
        helper.succeed();
    }
}
