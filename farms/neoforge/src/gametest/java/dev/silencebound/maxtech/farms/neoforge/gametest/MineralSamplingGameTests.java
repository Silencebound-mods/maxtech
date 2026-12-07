package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgradeRecipe;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.specimen.SpecimenTooltip;
import dev.silencebound.maxtech.lib.api.text.TooltipLayout;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The sampler on living mineral specimens (FM4 item 7): only with the mineral upgrade, one vial and the MU per sample,
 * the block stays, a fresh {@code MINERAL} specimen of the block's id; the upgrade's recipes; the mineral card.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class MineralSamplingGameTests {
    private static final int VIAL_SLOT = 20;
    private static final int VIALS = 8;
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final BlockPos ORE = new BlockPos(3, 0, 1);
    private static final BlockPos SPECIMEN = ORE.above();
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("mineral_sampling_needs_upgrade", MineralSamplingGameTests::needsUpgrade),
            Map.entry("mineral_sampling_takes_specimen", MineralSamplingGameTests::takesSpecimen),
            Map.entry("mineral_sampling_cancel_costs_nothing", MineralSamplingGameTests::cancelCostsNothing),
            Map.entry("mineral_sampling_ignores_other_blocks", MineralSamplingGameTests::ignoresOtherBlocks),
            Map.entry("mineral_sampling_upgrade_recipe", MineralSamplingGameTests::upgradeRecipe),
            Map.entry("mineral_sampling_card", MineralSamplingGameTests::card),
            Map.entry("mineral_sampling_starter_recipes", MineralSamplingGameTests::starterRecipes));

    private MineralSamplingGameTests() {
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
                .registerEnvironment(MaxtechFarms.id("mineral_sampling"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 20, 0, true)));
        }
    }

    /** A plain sampler refuses a living specimen: no use, no vial, no MU, no specimen. */
    private static void needsUpgrade(GameTestHelper helper) {
        Player player = player(helper, false);
        BlockPos pos = bed(helper, MineralBed.PHOSPHORITE);
        helper.assertTrue(SamplerItem.refusal(player, sampler(player),
                helper.getLevel().getBlockState(pos)) == SamplerItem.Refusal.NO_MINERAL_UPGRADE, "refusal");
        helper.assertTrue(use(player, pos) == InteractionResult.PASS, "a refusal passes");
        helper.assertFalse(player.isUsingItem(), "not sampling");
        helper.assertFalse(SamplerItem.complete(player, sampler(player)), "no sample");
        helper.assertValueEqual(SamplerItem.vials(player), VIALS, "vials");
        helper.assertValueEqual(SamplerItem.charge(sampler(player)), SamplerItem.capacity(), "charge");
        helper.assertValueEqual(specimens(player), 0, "specimens");
        helper.succeed();
    }

    /** With the upgrade each bed's specimen gives a fresh mineral specimen of its block for one vial; it stays. */
    private static void takesSpecimen(GameTestHelper helper) {
        Player player = player(helper, true);
        int samples = 0;
        for (MineralBed bed : MineralBed.values()) {
            BlockPos pos = bed(helper, bed);
            helper.assertTrue(use(player, pos).consumesAction(), "sampling starts on " + bed);
            helper.assertTrue(player.isUsingItem(), "using the sampler");
            helper.assertValueEqual(player.getUseItem().getUseDuration(player), SamplerItem.BASE_USE_TICKS,
                    "sample length");
            player.getUseItem().finishUsingItem(helper.getLevel(), player);
            player.stopUsingItem();
            samples++;
            ItemStack specimen = player.getInventory().getItem(samples);
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(BedContent.specimen(bed).get());
            helper.assertValueEqual(Objects.<Object>requireNonNullElse(SpecimenItem.data(specimen), "none"),
                    Specimen.fresh(SpecimenKind.MINERAL, id), "specimen of " + bed);
            helper.assertValueEqual(SamplerItem.vials(player), VIALS - samples, "one vial per sample");
            helper.assertValueEqual(SamplerItem.charge(sampler(player)),
                    SamplerItem.capacity() - samples * SamplerItem.costPerSample(), "MU per sample");
            helper.assertTrue(helper.getLevel().getBlockState(pos).is(BedContent.specimen(bed).get()),
                    "the block stays");
        }
        helper.assertValueEqual(specimens(player), samples, "specimens");
        helper.succeed();
    }

    /** The specimen gone or out of reach before the end: no specimen, the vial and MU kept. */
    private static void cancelCostsNothing(GameTestHelper helper) {
        Player player = player(helper, true);
        BlockPos pos = bed(helper, MineralBed.CINDERITE);
        helper.assertTrue(use(player, pos).consumesAction(), "sampling starts");
        helper.setBlock(SPECIMEN, Blocks.AIR);
        helper.assertFalse(SamplerItem.complete(player, sampler(player)), "no sample of a removed specimen");
        player.stopUsingItem();

        pos = bed(helper, MineralBed.CINDERITE);
        helper.assertTrue(use(player, pos).consumesAction(), "sampling starts again");
        player.setPos(player.position().add(0, 0, 20));
        helper.assertFalse(SamplerItem.complete(player, sampler(player)), "no sample out of reach");
        player.stopUsingItem();

        helper.assertValueEqual(SamplerItem.vials(player), VIALS, "vials");
        helper.assertValueEqual(SamplerItem.charge(sampler(player)), SamplerItem.capacity(), "charge");
        helper.assertValueEqual(specimens(player), 0, "specimens");
        helper.succeed();
    }

    /** Ore, crystals and stone are no specimens, so the sampler stays out of their way. */
    private static void ignoresOtherBlocks(GameTestHelper helper) {
        Player player = player(helper, true);
        bed(helper, MineralBed.VOID_SALT);
        for (BlockPos pos : List.of(ORE, new BlockPos(5, 0, 1))) {
            helper.assertTrue(
                    SamplerItem.refusal(player, sampler(player),
                            helper.getLevel()
                                    .getBlockState(helper.absolutePos(pos))) == SamplerItem.Refusal.NOT_A_SPECIMEN,
                    "not a specimen at " + pos);
            helper.assertTrue(use(player, helper.absolutePos(pos)) == InteractionResult.PASS, "passes");
            helper.assertFalse(player.isUsingItem(), "not sampling");
        }
        helper.setBlock(SPECIMEN, BedContent.cluster(MineralBed.VOID_SALT).get());
        helper.assertTrue(use(player, helper.absolutePos(SPECIMEN)) == InteractionResult.PASS,
                "a crystal cluster passes");
        helper.assertValueEqual(SamplerItem.vials(player), VIALS, "vials");
        helper.succeed();
    }

    /**
     * The mineral upgrade crafts from four zinc around a crystal seed, and applies to a sampler once, keeping its
     * charge and other upgrades.
     */
    private static void upgradeRecipe(GameTestHelper helper) {
        ItemStack zinc = new ItemStack(MaterialContent.ZINC_INGOT.get());
        ItemStack seed = new ItemStack(BedContent.CRYSTAL_SEED.get());
        CraftingInput grid = CraftingInput.of(3, 3, List.of(ItemStack.EMPTY, zinc, ItemStack.EMPTY, zinc, seed, zinc,
                ItemStack.EMPTY, zinc, ItemStack.EMPTY));
        Optional<RecipeHolder<net.minecraft.world.item.crafting.CraftingRecipe>> found = helper.getLevel()
                .getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(), "upgrade recipe found");
        helper.assertTrue(found.orElseThrow().value().assemble(grid, helper.getLevel().registryAccess())
                .is(FarmsContent.upgrade(SamplerUpgrades.Kind.MINERAL, 1).get()), "makes the mineral upgrade");
        ItemStack copper = new ItemStack(Items.COPPER_INGOT);
        CraftingInput wrong = CraftingInput.of(3, 3, List.of(ItemStack.EMPTY, copper, ItemStack.EMPTY, copper, seed,
                copper, ItemStack.EMPTY, copper, ItemStack.EMPTY));
        helper.assertFalse(helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, wrong, helper.getLevel()).isPresent(),
                "copper is no zinc in the full material mode");

        SamplerUpgradeRecipe recipe = new SamplerUpgradeRecipe();
        ItemStack sampler = new ItemStack(FarmsContent.SAMPLER.get());
        SamplerItem.setCharge(sampler, 1234);
        SamplerUpgrades.setTier(sampler, SamplerUpgrades.Kind.RANGE, 2);
        ItemStack upgrade = new ItemStack(FarmsContent.upgrade(SamplerUpgrades.Kind.MINERAL, 1).get());
        CraftingInput input = CraftingInput.of(2, 1, List.of(sampler, upgrade));
        helper.assertTrue(recipe.matches(input, helper.getLevel()), "sampler and mineral upgrade match");
        ItemStack result = recipe.assemble(input, helper.getLevel().registryAccess());
        helper.assertTrue(SamplerUpgrades.hasMineral(result), "the result has the mineral upgrade");
        helper.assertFalse(SamplerUpgrades.hasMineral(sampler), "the input sampler is untouched");
        helper.assertValueEqual(SamplerUpgrades.tier(result, SamplerUpgrades.Kind.RANGE), 2, "range kept");
        helper.assertValueEqual(SamplerItem.charge(result), 1234L, "charge kept");
        helper.assertFalse(recipe.matches(CraftingInput.of(2, 1, List.of(result, upgrade)), helper.getLevel()),
                "a second mineral upgrade does not apply");
        helper.succeed();
    }

    /**
     * A mineral specimen's card: the living specimen block as portrait, a grey Mineral tag (no class), its bed's
     * dimension, four meters; its name is the block's.
     */
    private static void card(GameTestHelper helper) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(BedContent.specimen(MineralBed.CINDERITE).get());
        Specimen specimen = new Specimen(SpecimenKind.MINERAL, id, 3, 4, 2, 5, java.util.Set.of());
        ItemStack stack = SpecimenItem.of(specimen);
        TooltipLayout layout = SpecimenTooltip.card(specimen, stack).build();
        helper.assertValueEqual(
                layout.portrait().flatMap(portrait -> portrait.block()).map(state -> state.getBlock()).orElse(null),
                BedContent.specimen(MineralBed.CINDERITE).get(), "portrait block");
        List<String> tags = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        List<Integer> lit = new ArrayList<>();
        for (TooltipLayout.Row row : layout.rows(0)) {
            if (row instanceof TooltipLayout.Tag tag) {
                tags.add(key(tag.text()) + " " + Integer.toHexString(tag.argb()));
            } else if (row instanceof TooltipLayout.Meter meter) {
                lit.add(meter.lit());
            }
        }
        // The plain lines as text-only views get them.
        SpecimenTooltip.card(specimen, stack).appendTo(line -> keys(line, lines));
        helper.assertValueEqual(tags, List.of("specimen.maxtech_farms.kind.mineral ffaaaaaa"), "grey Mineral tag");
        helper.assertTrue(lines.contains(SpecimenTooltip.BED_KEY + "nether"), "Nether bed line in " + lines);
        helper.assertValueEqual(lit, List.of(3, 4, 2, 5), "meters (stability, growth, gain, strength)");
        Component name = stack.getHoverName();
        helper.assertValueEqual(key(name), "item.maxtech_farms.specimen.named", "name key");
        Object[] args = ((TranslatableContents) name.getContents()).getArgs();
        helper.assertValueEqual(args.length == 1 && args[0] instanceof Component arg ? key(arg) : "?",
                SpecimenItem.MINERAL_KEY + "cinderite", "named after the mineral");
        helper.succeed();
    }

    /** Every translation key in {@code component} and its siblings. */
    private static void keys(Component component, List<String> out) {
        if (component.getContents() instanceof TranslatableContents translatable) {
            out.add(translatable.getKey());
        }
        for (Component sibling : component.getSiblings()) {
            keys(sibling, out);
        }
    }

    /**
     * Each bed's starter recipe (light and vanilla modes only, so read from its file on this full-mode server) makes a
     * fresh mineral specimen of the bed's living specimen from a vial, a crystal seed and two items of its dimension.
     */
    private static void starterRecipes(GameTestHelper helper) {
        Map<MineralBed, List<net.minecraft.world.item.Item>> inputs = Map.of(MineralBed.PHOSPHORITE,
                List.of(Items.MOSS_BLOCK, Items.BONE_MEAL), MineralBed.CINDERITE,
                List.of(Items.CRIMSON_FUNGUS, Items.MAGMA_CREAM), MineralBed.VOID_SALT,
                List.of(Items.CHORUS_FLOWER, Items.ENDER_PEARL));
        var ops = helper.getLevel().registryAccess()
                .createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
        for (Map.Entry<MineralBed, List<net.minecraft.world.item.Item>> entry : inputs.entrySet()) {
            MineralBed bed = entry.getKey();
            ResourceLocation file = MaxtechFarms.id("recipe/starter_specimen/" + bed.getSerializedName() + ".json");
            var resource = helper.getLevel().getServer().getResourceManager().getResource(file);
            helper.assertTrue(resource.isPresent(), "starter recipe file " + file);
            com.google.gson.JsonElement json;
            try (java.io.Reader reader = resource.orElseThrow().openAsReader()) {
                json = com.google.gson.JsonParser.parseReader(reader);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            net.minecraft.world.item.crafting.Recipe<?> parsed = net.minecraft.world.item.crafting.Recipe.CODEC
                    .parse(ops, json).getOrThrow();
            if (!(parsed instanceof net.minecraft.world.item.crafting.CraftingRecipe recipe)) {
                helper.fail("not a crafting recipe: " + file);
                return;
            }
            CraftingInput grid = CraftingInput.of(2, 2,
                    List.of(new ItemStack(FarmsContent.VIAL.get()), new ItemStack(BedContent.CRYSTAL_SEED.get()),
                            new ItemStack(entry.getValue().get(0)), new ItemStack(entry.getValue().get(1))));
            helper.assertTrue(recipe.matches(grid, helper.getLevel()), "starter inputs match for " + bed);
            ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
            helper.assertValueEqual(Objects.<Object>requireNonNullElse(SpecimenItem.data(result), "none"),
                    SamplerItem.specimenOf(BedContent.specimen(bed).get()), "starter specimen of " + bed);
        }
        helper.succeed();
    }

    private static String key(Component component) {
        return component.getContents() instanceof TranslatableContents translatable
                ? translatable.getKey()
                : component.getString();
    }

    /** A survival mock player at (1, 1, 1) holding a full sampler in slot 0, with or without the mineral upgrade. */
    private static Player player(GameTestHelper helper, boolean mineral) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        ItemStack sampler = new ItemStack(FarmsContent.SAMPLER.get());
        if (mineral) {
            SamplerUpgrades.setTier(sampler, SamplerUpgrades.Kind.MINERAL, 1);
        }
        player.getInventory().setItem(0, sampler);
        player.getInventory().selected = 0;
        player.getInventory().setItem(VIAL_SLOT, new ItemStack(FarmsContent.VIAL.get(), VIALS));
        return player;
    }

    /** The bed's ore at {@link #ORE} with its living specimen on top; returns the specimen's absolute position. */
    private static BlockPos bed(GameTestHelper helper, MineralBed bed) {
        helper.setBlock(ORE, bed.oreBlock());
        helper.setBlock(SPECIMEN, BedContent.specimen(bed).get());
        return helper.absolutePos(SPECIMEN);
    }

    private static ItemStack sampler(Player player) {
        return player.getInventory().getItem(0);
    }

    /** Uses the held sampler on the top face of the block at {@code pos} (absolute), as a right click does. */
    private static InteractionResult use(Player player, BlockPos pos) {
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        return sampler(player).useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
    }

    private static int specimens(Player player) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.getItem() instanceof SpecimenItem) {
                count += stack.getCount();
            }
        }
        return count;
    }
}
