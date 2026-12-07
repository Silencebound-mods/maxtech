package dev.silencebound.maxtech.farms.neoforge.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.FarmsOre;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MaterialMode;
import dev.silencebound.maxtech.farms.material.MaterialSwitch;
import dev.silencebound.maxtech.farms.material.MaterialTags;
import dev.silencebound.maxtech.farms.material.MaterialWorldgen;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.material.StandIns;
import dev.silencebound.maxtech.farms.neoforge.material.MaterialModeCondition;
import dev.silencebound.maxtech.farms.registry.FarmsCreativeTab;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The material switch (FM4 item 5) in each mode: which recipes and biome modifiers load, Farms' ores and beds placing
 * nothing without worldgen, the crafted crystal seed, a vanilla stand-in taken by a recipe that stays, and the creative
 * tab leaving turned-off items out. The mode is forced for one synchronous check at a time and restored before the test
 * returns.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class MaterialSwitchGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    // Far from every test structure and from the other worldgen tests' chunks; emptied again afterwards.
    private static final int CHUNK_X = 3_300;
    private static final int CHUNK_Z = 3_300;
    private static final int CHUNK = 16;
    private static final int BED_Y = 4;
    private static final String RECIPES = "recipe";
    private static final Map<String, Consumer<GameTestHelper>> TESTS = new LinkedHashMap<>();
    static {
        TESTS.put("material_switch_recipes_per_mode", MaterialSwitchGameTests::recipesPerMode);
        TESTS.put("material_switch_biome_modifiers_per_mode", MaterialSwitchGameTests::modifiersPerMode);
        TESTS.put("material_switch_no_worldgen", MaterialSwitchGameTests::noWorldgen);
        TESTS.put("material_switch_crystal_seed_crafts", MaterialSwitchGameTests::crystalSeed);
        TESTS.put("material_switch_vanilla_stand_in", MaterialSwitchGameTests::standIn);
        TESTS.put("material_switch_creative_tab_per_mode", MaterialSwitchGameTests::creativeTab);
    }

    private MaterialSwitchGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechFarms.id("material_switch"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 100, 0, true)));
        }
    }

    /** {@code check} with the mode forced to {@code mode}, restored afterwards. */
    private static <T> T in(MaterialMode mode, Supplier<T> check) {
        MaterialSwitch.overrideMode(mode);
        try {
            return check.get();
        } finally {
            MaterialSwitch.overrideMode(null);
        }
    }

    /**
     * Every Farms recipe file loads in a mode exactly when its result is on there: all in {@code full} and
     * {@code light}; in {@code vanilla} none that makes a mineral or alloy, and all the others (the bio-forge itself,
     * bioplastic, lab glass, the crystal seed).
     */
    private static void recipesPerMode(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Map<ResourceLocation, Resource> files = level.getServer().getResourceManager().listResources(RECIPES,
                id -> id.getNamespace().equals(MaxtechFarms.MOD_ID) && id.getPath().endsWith(".json"));
        int gated = 0;
        for (Map.Entry<ResourceLocation, Resource> file : files.entrySet()) {
            String path = file.getKey().getPath();
            ResourceLocation id = MaxtechFarms
                    .id(path.substring(RECIPES.length() + 1, path.length() - ".json".length()));
            Optional<RecipeHolder<?>> loaded = level.getRecipeManager().byKey(id);
            if (id.getPath().startsWith("starter_specimen/")) {
                helper.assertFalse(loaded.isPresent(), "starter recipe " + id + " does not load in full mode");
                loaded = Optional.of(starterHolder(id));
            }
            helper.assertTrue(loaded.isPresent(), "recipe " + id + " loads in full mode");
            Item result = loaded.get().value().getResultItem(level.registryAccess()).getItem();
            List<ICondition> conditions = conditions(file.getValue());
            // Starter mineral specimens stand in for the beds, so they load only where beds do not generate.
            boolean starter = id.getPath().startsWith("starter_specimen/");
            for (MaterialMode mode : MaterialMode.values()) {
                boolean loads = in(mode, () -> materialConditionsHold(conditions));
                helper.assertValueEqual(loads,
                        !MaterialSwitch.turnedOff(result, mode) && !(starter && mode == MaterialMode.FULL),
                        id + " (makes " + result + ") loads in " + mode.getSerializedName());
            }
            if (!in(MaterialMode.VANILLA, () -> materialConditionsHold(conditions))) {
                gated++;
            }
        }
        helper.assertTrue(gated > 0 && gated < files.size(), "some recipes but not all are off in vanilla: " + gated);
        helper.succeed();
    }

    /** A starter specimen recipe stands for its result, a specimen; it is not loaded in the full mode test server. */
    private static RecipeHolder<?> starterHolder(ResourceLocation id) {
        return new RecipeHolder<>(id,
                new net.minecraft.world.item.crafting.ShapelessRecipe("",
                        net.minecraft.world.item.crafting.CraftingBookCategory.MISC,
                        new ItemStack(dev.silencebound.maxtech.farms.registry.FarmsContent.SPECIMEN.get()),
                        net.minecraft.core.NonNullList.create()));
    }

    private static boolean materialConditionsHold(List<ICondition> conditions) {
        for (ICondition condition : conditions) {
            if (condition instanceof MaterialModeCondition && !condition.test(ICondition.IContext.EMPTY)) {
                return false;
            }
        }
        return true;
    }

    private static List<ICondition> conditions(Resource resource) {
        JsonObject json = read(resource).getAsJsonObject();
        JsonElement conditions = json.get("neoforge:conditions");
        if (conditions == null) {
            return List.of();
        }
        return ICondition.LIST_CODEC.parse(JsonOps.INSTANCE, conditions).getOrThrow();
    }

    private static JsonElement read(Resource resource) {
        try (Reader reader = resource.openAsReader()) {
            return JsonParser.parseReader(reader);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The three biome modifiers load in {@code full} only (they are loaded now, the test server being full). */
    private static void modifiersPerMode(GameTestHelper helper) {
        ResourceManager resources = helper.getLevel().getServer().getResourceManager();
        for (String name : List.of("overworld_ores", "nether_ores", "end_ores")) {
            ResourceLocation file = MaxtechFarms.id("neoforge/biome_modifier/" + name + ".json");
            Optional<Resource> resource = resources.getResource(file);
            helper.assertTrue(resource.isPresent(), "biome modifier file " + file);
            List<ICondition> conditions = conditions(resource.get());
            helper.assertFalse(conditions.isEmpty(), name + " has a condition");
            for (MaterialMode mode : MaterialMode.values()) {
                helper.assertValueEqual(in(mode, () -> materialConditionsHold(conditions)), mode == MaterialMode.FULL,
                        name + " loads in " + mode.getSerializedName());
            }
        }
        helper.succeed();
    }

    /**
     * Outside {@code full}, the zinc feature and the phosphorite bed place nothing on ground where {@code full} places
     * ore and specimens, so a pack that moves the features into its own biome modifier still gets no Farms worldgen.
     */
    private static void noWorldgen(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x0 = CHUNK_X * CHUNK;
        int z0 = CHUNK_Z * CHUNK;
        int bottom = FarmsServerConfig.worldgenMinY(FarmsOre.ZINC);
        int top = FarmsServerConfig.worldgenMaxY(FarmsOre.ZINC);
        level.setChunkForced(CHUNK_X, CHUNK_Z, true);
        try {
            for (MaterialMode mode : List.of(MaterialMode.LIGHT, MaterialMode.VANILLA, MaterialMode.FULL)) {
                boolean full = mode == MaterialMode.FULL;
                fill(level, x0, z0, bottom, top, false);
                boolean ore = in(mode, () -> MaterialWorldgen.ZINC_ORE.get().placeVeins(level,
                        level.getChunkSource().getGenerator(), RandomSource.create(42L), new BlockPos(x0, bottom, z0)));
                helper.assertValueEqual(ore, full, "zinc placed in " + mode.getSerializedName());
                helper.assertValueEqual(
                        count(level, x0, z0, bottom, top, MaterialContent.ZINC_ORE.get(),
                                MaterialContent.DEEPSLATE_ZINC_ORE.get()) > 0,
                        full, "zinc ore in the chunk in " + mode.getSerializedName());
                fill(level, x0, z0, bottom, top, true);
                bedFloor(level, x0, z0, false);
                boolean bed = in(mode, () -> MaterialWorldgen.PHOSPHORITE_BED.get().decorate(level,
                        RandomSource.create(7L), new BlockPos(x0, BED_Y, z0), 1.0, 1.0));
                helper.assertValueEqual(bed, full, "phosphorite bed decorated in " + mode.getSerializedName());
                helper.assertValueEqual(
                        count(level, x0, z0, BED_Y + 1, BED_Y + 1,
                                BedContent.specimen(MineralBed.PHOSPHORITE).get()) > 0,
                        full, "phosphor moss in " + mode.getSerializedName());
                bedFloor(level, x0, z0, true);
            }
            helper.succeed();
        } finally {
            fill(level, x0, z0, bottom, top, true);
            bedFloor(level, x0, z0, true);
            level.setChunkForced(CHUNK_X, CHUNK_Z, false);
        }
    }

    private static void bedFloor(ServerLevel level, int x0, int z0, boolean clear) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = BED_Y + 5; y >= BED_Y - 1; y--) {
            for (int x = 0; x < CHUNK; x++) {
                for (int z = 0; z < CHUNK; z++) {
                    BlockState state = clear || y > BED_Y
                            ? Blocks.AIR.defaultBlockState()
                            : y == BED_Y
                                    ? MaterialContent.PHOSPHORITE_ORE.get().defaultBlockState()
                                    : Blocks.STONE.defaultBlockState();
                    level.setBlock(pos.set(x0 + x, y, z0 + z), state, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static void fill(ServerLevel level, int x0, int z0, int bottom, int top, boolean clear) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = bottom; y <= top; y++) {
            BlockState state = clear
                    ? Blocks.AIR.defaultBlockState()
                    : y < 0 ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.STONE.defaultBlockState();
            for (int x = 0; x < CHUNK; x++) {
                for (int z = 0; z < CHUNK; z++) {
                    level.setBlock(pos.set(x0 + x, y, z0 + z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    private static int count(ServerLevel level, int x0, int z0, int bottom, int top, Block... blocks) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int found = 0;
        for (int y = bottom; y <= top; y++) {
            for (int x = 0; x < CHUNK; x++) {
                for (int z = 0; z < CHUNK; z++) {
                    BlockState state = level.getBlockState(pos.set(x0 + x, y, z0 + z));
                    for (Block block : blocks) {
                        if (state.is(block)) {
                            found++;
                        }
                    }
                }
            }
        }
        return found;
    }

    /** An amethyst shard and biomass craft a crystal seed; the recipe loads in every mode. */
    private static void crystalSeed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CraftingInput input = CraftingInput.of(2, 1,
                List.of(new ItemStack(Items.AMETHYST_SHARD), new ItemStack(BioForgeContent.BIOMASS.get())));
        ItemStack result = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                .map(holder -> holder.value().assemble(input, level.registryAccess())).orElse(ItemStack.EMPTY);
        helper.assertTrue(result.is(BedContent.CRYSTAL_SEED.get()) && result.getCount() == 1,
                "amethyst shard and biomass make a crystal seed, got " + result);
        helper.succeed();
    }

    /**
     * Every default stand-in is loaded; the bio-forge's and the sampler mineral upgrade's recipes take Farms' own zinc
     * and phosphorite in {@code full}, copper and bone meal in {@code vanilla}, and either in {@code light}, which has
     * no ores to mine.
     */
    private static void standIn(GameTestHelper helper) {
        for (TagKey<Item> material : List.of(MaterialTags.item("ingots", FarmsOre.ZINC),
                MaterialTags.item("ingots", FarmsOre.CINDERITE), MaterialTags.item("ingots", FarmsOre.VITRIUM),
                MaterialTags.item("gems", FarmsOre.PHOSPHORITE), MaterialTags.item("gems", FarmsOre.VOID_SALT))) {
            helper.assertTrue(StandIns.get(material).isPresent(), "stand-in for " + material.location());
        }
        for (RegistryEntry<Item, Item> alloy : BioForgeContent.alloys()) {
            helper.assertTrue(StandIns.get(BioForgeContent.ingotTag(alloy)).isPresent(), "stand-in for " + alloy.id());
        }
        ServerLevel level = helper.getLevel();
        CraftingRecipe forge = level.getRecipeManager().byKey(MaxtechFarms.id("bio_forge"))
                .map(holder -> (CraftingRecipe) holder.value()).orElseThrow();
        CraftingInput vanilla = forgeGrid(Items.COPPER_INGOT, Items.BONE_MEAL);
        CraftingInput farms = forgeGrid(MaterialContent.ZINC_INGOT.get(), MaterialContent.PHOSPHORITE.get());
        CraftingRecipe upgrade = level.getRecipeManager().byKey(MaxtechFarms.id("sampler_mineral_upgrade_1"))
                .map(holder -> (CraftingRecipe) holder.value()).orElseThrow();
        CraftingInput copper = upgradeGrid(Items.COPPER_INGOT);
        CraftingInput zinc = upgradeGrid(MaterialContent.ZINC_INGOT.get());
        for (MaterialMode mode : MaterialMode.values()) {
            boolean standIns = mode != MaterialMode.FULL;
            boolean own = mode != MaterialMode.VANILLA;
            helper.assertValueEqual(in(mode, () -> forge.matches(vanilla, level)), standIns,
                    "copper and bone meal make a bio-forge in " + mode.getSerializedName());
            helper.assertValueEqual(in(mode, () -> forge.matches(farms, level)), own,
                    "zinc and phosphorite make a bio-forge in " + mode.getSerializedName());
            helper.assertValueEqual(in(mode, () -> upgrade.matches(copper, level)), standIns,
                    "copper makes a mineral upgrade in " + mode.getSerializedName());
            helper.assertValueEqual(in(mode, () -> upgrade.matches(zinc, level)), own,
                    "zinc makes a mineral upgrade in " + mode.getSerializedName());
        }
        helper.succeed();
    }

    private static CraftingInput upgradeGrid(Item metal) {
        ItemStack m = new ItemStack(metal);
        ItemStack seed = new ItemStack(BedContent.CRYSTAL_SEED.get());
        return CraftingInput.of(3, 3, List.of(ItemStack.EMPTY, m, ItemStack.EMPTY, m.copy(), seed, m.copy(),
                ItemStack.EMPTY, m.copy(), ItemStack.EMPTY));
    }

    private static CraftingInput forgeGrid(Item metal, Item mineral) {
        ItemStack m = new ItemStack(metal);
        return CraftingInput.of(3, 3, List.of(m, m.copy(), m.copy(), m.copy(), new ItemStack(Items.FURNACE), m.copy(),
                m.copy(), new ItemStack(mineral), m.copy()));
    }

    /**
     * {@code vanilla} leaves every mineral and alloy out of Farms' tab and keeps the rest (biomass, bioplastic, lab
     * glass, the crystal seed, the bio-forge); {@code light} lists what {@code full} lists.
     */
    private static void creativeTab(GameTestHelper helper) {
        List<Item> full = in(MaterialMode.FULL, () -> tab(helper));
        List<Item> light = in(MaterialMode.LIGHT, () -> tab(helper));
        List<Item> vanilla = in(MaterialMode.VANILLA, () -> tab(helper));
        tab(helper);
        helper.assertValueEqual(light, full, "light lists what full lists");
        List<Item> expected = new ArrayList<>(full);
        expected.removeAll(MaterialSwitch.vanillaOff());
        helper.assertValueEqual(vanilla, expected, "vanilla leaves minerals and alloys out");
        helper.assertTrue(Collections.disjoint(vanilla, MaterialSwitch.vanillaOff()) && full.size() > vanilla.size(),
                "vanilla lists fewer items");
        for (Item kept : List.of(BioForgeContent.BIOMASS.get(), BioForgeContent.BIOPLASTIC.get(),
                BioForgeContent.LAB_GLASS_ITEM.get(), BioForgeContent.BIO_FORGE_ITEM.get(),
                BedContent.CRYSTAL_SEED.get())) {
            helper.assertTrue(vanilla.contains(kept), kept + " stays in vanilla");
        }
        for (Item off : List.of(MaterialContent.ZINC_INGOT.get(), MaterialContent.PHOSPHORITE.get(),
                BioForgeContent.VOID_ALLOY_INGOT.get(), BioForgeContent.NITRATE_DUST.get(),
                BedContent.specimen(MineralBed.CINDERITE).get().asItem())) {
            helper.assertTrue(full.contains(off) && !vanilla.contains(off), off + " is off in vanilla only");
        }
        helper.succeed();
    }

    private static List<Item> tab(GameTestHelper helper) {
        CreativeModeTab tab = FarmsCreativeTab.FARMS.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(helper.getLevel().enabledFeatures(), false,
                helper.getLevel().registryAccess()));
        List<Item> items = new ArrayList<>();
        for (ItemStack stack : tab.getDisplayItems()) {
            items.add(stack.getItem());
        }
        return items;
    }
}
