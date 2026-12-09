package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.material.BedContent;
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
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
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
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The sampler on plants (FM5 item 1): only with the botany upgrade, a planted crop at any age or a sapling gives a
 * fresh {@code CROP} or {@code SAPLING} specimen named after the plant for one vial and the MU per sample, and the
 * plant stays as it was; crops and saplings by class or by tag; the upgrade's recipes; the plant card.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class BotanySamplingGameTests {
    private static final int VIAL_SLOT = 20;
    private static final int VIALS = 8;
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final BlockPos SOIL = new BlockPos(3, 0, 1);
    private static final BlockPos PLANT = SOIL.above();
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("botany_sampling_needs_upgrade", BotanySamplingGameTests::needsUpgrade),
            Map.entry("botany_sampling_crop_any_age", BotanySamplingGameTests::cropAnyAge),
            Map.entry("botany_sampling_sapling", BotanySamplingGameTests::sapling),
            Map.entry("botany_sampling_tagged_plants", BotanySamplingGameTests::taggedPlants),
            Map.entry("botany_sampling_plant_part", BotanySamplingGameTests::plantPart),
            Map.entry("botany_sampling_berries_not_picked", BotanySamplingGameTests::berriesNotPicked),
            Map.entry("botany_sampling_ignores_other_blocks", BotanySamplingGameTests::ignoresOtherBlocks),
            Map.entry("botany_sampling_upgrade_recipe", BotanySamplingGameTests::upgradeRecipe),
            Map.entry("botany_sampling_card", BotanySamplingGameTests::card));

    private BotanySamplingGameTests() {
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
                .registerEnvironment(MaxtechFarms.id("botany_sampling"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 20, 0, true)));
        }
    }

    /** A plain sampler refuses a crop with the botany line: no use, no vial, no MU, no specimen; the crop stays. */
    private static void needsUpgrade(GameTestHelper helper) {
        Player player = player(helper, false);
        BlockState wheat = ((CropBlock) Blocks.WHEAT).getStateForAge(3);
        BlockPos pos = plant(helper, Blocks.FARMLAND, wheat);
        SamplerItem.Refusal refusal = SamplerItem.refusal(player, sampler(player),
                helper.getLevel().getBlockState(pos));
        helper.assertTrue(refusal == SamplerItem.Refusal.NO_BOTANY_UPGRADE, "refusal " + refusal);
        helper.assertValueEqual(Objects.requireNonNull(refusal).translationKey(),
                "message.maxtech_farms.sampler.no_botany_upgrade", "refusal line");
        helper.assertTrue(use(player, pos) == InteractionResult.PASS, "a refusal passes");
        helper.assertFalse(player.isUsingItem(), "not sampling");
        helper.assertFalse(SamplerItem.complete(player, sampler(player)), "no sample");
        helper.assertValueEqual(SamplerItem.vials(player), VIALS, "vials");
        helper.assertValueEqual(SamplerItem.charge(sampler(player)), SamplerItem.capacity(), "charge");
        helper.assertValueEqual(specimens(player), 0, "specimens");
        helper.assertValueEqual(helper.getLevel().getBlockState(pos), wheat, "the crop stays");
        helper.succeed();
    }

    /** Wheat just planted and fully grown both give a fresh wheat crop specimen; each stays at its age. */
    private static void cropAnyAge(GameTestHelper helper) {
        Player player = player(helper, true);
        CropBlock wheat = (CropBlock) Blocks.WHEAT;
        int samples = 0;
        for (int age : new int[]{0, wheat.getMaxAge()}) {
            BlockState state = wheat.getStateForAge(age);
            BlockPos pos = plant(helper, Blocks.FARMLAND, state);
            samples++;
            sample(helper, player, pos, samples, SpecimenKind.CROP, Blocks.WHEAT, "wheat at age " + age);
            helper.assertValueEqual(helper.getLevel().getBlockState(pos), state, "the crop stays at age " + age);
        }
        helper.assertValueEqual(SamplerItem.vials(player), VIALS - samples, "one vial per sample");
        helper.assertValueEqual(SamplerItem.charge(sampler(player)),
                SamplerItem.capacity() - samples * SamplerItem.costPerSample(), "MU per sample");
        helper.succeed();
    }

    /** An oak sapling (by class) and an azalea (by {@code minecraft:saplings} only) give sapling specimens. */
    private static void sapling(GameTestHelper helper) {
        Player player = player(helper, true);
        int samples = 0;
        for (Block sapling : List.of(Blocks.OAK_SAPLING, Blocks.AZALEA)) {
            BlockState state = sapling.defaultBlockState();
            BlockPos pos = plant(helper, Blocks.DIRT, state);
            samples++;
            sample(helper, player, pos, samples, SpecimenKind.SAPLING, sapling, sapling.toString());
            helper.assertValueEqual(helper.getLevel().getBlockState(pos), state, "the sapling stays");
        }
        helper.succeed();
    }

    /**
     * Crops with no crop class: a modded-style one in {@code c:crops} (the chorus flower, by the GameTest pack) and
     * sugar cane in {@code maxtech_farms:crops}.
     */
    private static void taggedPlants(GameTestHelper helper) {
        Player player = player(helper, true);
        BlockPos pos = plant(helper, Blocks.END_STONE, Blocks.CHORUS_FLOWER.defaultBlockState());
        sample(helper, player, pos, 1, SpecimenKind.CROP, Blocks.CHORUS_FLOWER, "chorus flower in c:crops");
        helper.assertTrue(helper.getLevel().getBlockState(pos).is(Blocks.CHORUS_FLOWER), "the flower stays");

        helper.setBlock(SOIL.east(), Blocks.WATER);
        pos = plant(helper, Blocks.SAND, Blocks.SUGAR_CANE.defaultBlockState());
        sample(helper, player, pos, 2, SpecimenKind.CROP, Blocks.SUGAR_CANE, "sugar cane");
        helper.assertTrue(helper.getLevel().getBlockState(pos).is(Blocks.SUGAR_CANE), "the cane stays");
        helper.succeed();
    }

    /** A part with no item of its own counts as its plant: an attached melon stem gives a melon stem specimen. */
    private static void plantPart(GameTestHelper helper) {
        Player player = player(helper, true);
        helper.setBlock(PLANT.east(), Blocks.MELON);
        BlockPos pos = plant(helper, Blocks.FARMLAND,
                Blocks.ATTACHED_MELON_STEM.defaultBlockState().setValue(AttachedStemBlock.FACING, Direction.EAST));
        sample(helper, player, pos, 1, SpecimenKind.CROP, Blocks.MELON_STEM, "attached melon stem");
        helper.assertTrue(helper.getLevel().getBlockState(pos).is(Blocks.ATTACHED_MELON_STEM), "the stem stays");
        helper.succeed();
    }

    /**
     * Sampling a ripe sweet berry bush starts before the bush's own use, so a right click samples it and leaves the
     * berries on; without the upgrade the click passes on to picking.
     */
    private static void berriesNotPicked(GameTestHelper helper) {
        Player player = player(helper, true);
        BlockState ripe = Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 3);
        BlockPos pos = plant(helper, Blocks.GRASS_BLOCK, ripe);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        helper.assertTrue(sampler(player).onItemUseFirst(new UseOnContext(player, InteractionHand.MAIN_HAND, hit))
                .consumesAction(), "sampling wins over picking");
        player.getUseItem().finishUsingItem(helper.getLevel(), player);
        player.stopUsingItem();
        helper.assertValueEqual(
                Objects.<Object>requireNonNullElse(SpecimenItem.data(player.getInventory().getItem(1)), "none"),
                Specimen.fresh(SpecimenKind.CROP, Blocks.SWEET_BERRY_BUSH.builtInRegistryHolder().key().location()),
                "berry bush specimen");
        helper.assertValueEqual(helper.getLevel().getBlockState(pos), ripe, "the berries stay on");

        Player plain = player(helper, false);
        helper.assertTrue(
                sampler(plain).onItemUseFirst(
                        new UseOnContext(plain, InteractionHand.MAIN_HAND, hit)) == InteractionResult.PASS,
                "a refusal passes on to the bush");
        helper.succeed();
    }

    /**
     * Stone and grass are no plants; a sampler with only the botany upgrade still refuses a living mineral; a plant
     * stops counting once it is gone.
     */
    private static void ignoresOtherBlocks(GameTestHelper helper) {
        Player player = player(helper, true);
        for (BlockState state : List.of(Blocks.STONE.defaultBlockState(), Blocks.SHORT_GRASS.defaultBlockState())) {
            BlockPos pos = plant(helper, Blocks.DIRT, state);
            helper.assertTrue(
                    SamplerItem.refusal(player, sampler(player),
                            helper.getLevel().getBlockState(pos)) == SamplerItem.Refusal.NOT_A_SPECIMEN,
                    "not a plant: " + state);
            helper.assertTrue(use(player, pos) == InteractionResult.PASS, "passes");
            helper.assertFalse(player.isUsingItem(), "not sampling");
        }
        helper.setBlock(SOIL, MineralBed.PHOSPHORITE.oreBlock());
        helper.setBlock(PLANT, BedContent.specimen(MineralBed.PHOSPHORITE).get());
        helper.assertTrue(
                SamplerItem.refusal(player, sampler(player),
                        helper.getLevel()
                                .getBlockState(helper.absolutePos(PLANT))) == SamplerItem.Refusal.NO_MINERAL_UPGRADE,
                "the botany upgrade is no mineral upgrade");

        BlockPos pos = plant(helper, Blocks.DIRT, Blocks.BIRCH_SAPLING.defaultBlockState());
        helper.assertTrue(use(player, pos).consumesAction(), "sampling starts");
        helper.setBlock(PLANT, Blocks.AIR);
        helper.assertFalse(SamplerItem.complete(player, sampler(player)), "no sample of a removed sapling");
        player.stopUsingItem();
        helper.assertValueEqual(SamplerItem.vials(player), VIALS, "vials");
        helper.assertValueEqual(specimens(player), 0, "specimens");
        helper.succeed();
    }

    /** The botany upgrade crafts from four bone meal around any sapling and applies to a sampler once. */
    private static void upgradeRecipe(GameTestHelper helper) {
        ItemStack meal = new ItemStack(Items.BONE_MEAL);
        for (ItemStack sapling : List.of(new ItemStack(Items.OAK_SAPLING), new ItemStack(Items.CHERRY_SAPLING))) {
            CraftingInput grid = CraftingInput.of(3, 3, List.of(ItemStack.EMPTY, meal, ItemStack.EMPTY, meal, sapling,
                    meal, ItemStack.EMPTY, meal, ItemStack.EMPTY));
            Optional<RecipeHolder<CraftingRecipe>> found = helper.getLevel().getRecipeManager()
                    .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
            helper.assertTrue(found.isPresent(), "upgrade recipe found with " + sapling);
            helper.assertTrue(found.orElseThrow().value().assemble(grid, helper.getLevel().registryAccess())
                    .is(FarmsContent.upgrade(SamplerUpgrades.Kind.BOTANY, 1).get()), "makes the botany upgrade");
        }

        SamplerUpgradeRecipe recipe = new SamplerUpgradeRecipe();
        ItemStack sampler = new ItemStack(FarmsContent.SAMPLER.get());
        SamplerItem.setCharge(sampler, 1234);
        SamplerUpgrades.setTier(sampler, SamplerUpgrades.Kind.MINERAL, 1);
        ItemStack upgrade = new ItemStack(FarmsContent.upgrade(SamplerUpgrades.Kind.BOTANY, 1).get());
        CraftingInput input = CraftingInput.of(2, 1, List.of(sampler, upgrade));
        helper.assertTrue(recipe.matches(input, helper.getLevel()), "sampler and botany upgrade match");
        ItemStack result = recipe.assemble(input, helper.getLevel().registryAccess());
        helper.assertTrue(SamplerUpgrades.hasBotany(result), "the result has the botany upgrade");
        helper.assertTrue(SamplerUpgrades.hasMineral(result), "the mineral upgrade is kept");
        helper.assertValueEqual(SamplerItem.charge(result), 1234L, "charge kept");
        helper.assertFalse(recipe.matches(CraftingInput.of(2, 1, List.of(result, upgrade)), helper.getLevel()),
                "a second botany upgrade does not apply");
        helper.succeed();
    }

    /**
     * A crop's card shows the plant fully grown and a grey Crop tag, four meters, and is named after the block; a
     * sapling's shows the sapling and a grey Sapling tag.
     */
    private static void card(GameTestHelper helper) {
        Specimen crop = new Specimen(SpecimenKind.CROP, key(Blocks.CARROTS), 3, 4, 2, 5, Set.of());
        ItemStack stack = SpecimenItem.of(crop);
        TooltipLayout layout = SpecimenTooltip.card(crop, stack).build();
        helper.assertValueEqual(layout.portrait().flatMap(portrait -> portrait.block()).orElse(null),
                ((CropBlock) Blocks.CARROTS).getStateForAge(((CropBlock) Blocks.CARROTS).getMaxAge()),
                "portrait: grown carrots");
        List<String> tags = new ArrayList<>();
        List<Integer> lit = new ArrayList<>();
        for (TooltipLayout.Row row : layout.rows(0)) {
            if (row instanceof TooltipLayout.Tag tag) {
                tags.add(key(tag.text()) + " " + Integer.toHexString(tag.argb()));
            } else if (row instanceof TooltipLayout.Meter meter) {
                lit.add(meter.lit());
            }
        }
        helper.assertValueEqual(tags, List.of("specimen.maxtech_farms.kind.crop ffaaaaaa"), "grey Crop tag");
        helper.assertValueEqual(lit, List.of(3, 4, 2, 5), "meters (stability, growth, gain, strength)");
        Component name = stack.getHoverName();
        helper.assertValueEqual(key(name), "item.maxtech_farms.specimen.named", "name key");
        Object[] args = ((TranslatableContents) name.getContents()).getArgs();
        helper.assertValueEqual(args.length == 1 && args[0] instanceof Component arg ? key(arg) : "?",
                Blocks.CARROTS.getDescriptionId(), "named after the block");

        Specimen sapling = Specimen.fresh(SpecimenKind.SAPLING, key(Blocks.CHERRY_SAPLING));
        TooltipLayout saplingLayout = SpecimenTooltip.card(sapling, SpecimenItem.of(sapling)).build();
        helper.assertValueEqual(saplingLayout.portrait().flatMap(portrait -> portrait.block()).orElse(null),
                Blocks.CHERRY_SAPLING.defaultBlockState(), "portrait: the sapling");
        List<String> saplingTags = new ArrayList<>();
        for (TooltipLayout.Row row : saplingLayout.rows(0)) {
            if (row instanceof TooltipLayout.Tag tag) {
                saplingTags.add(key(tag.text()));
            }
        }
        helper.assertValueEqual(saplingTags, List.of("specimen.maxtech_farms.kind.sapling"), "Sapling tag");
        helper.succeed();
    }

    /**
     * Samples the plant at {@code pos} (absolute) to the end and checks the {@code count}th specimen in the player's
     * inventory is a fresh {@code kind} of {@code plant}.
     */
    private static void sample(GameTestHelper helper, Player player, BlockPos pos, int count, SpecimenKind kind,
            Block plant, String what) {
        helper.assertTrue(use(player, pos).consumesAction(), "sampling starts on " + what);
        helper.assertTrue(player.isUsingItem(), "using the sampler on " + what);
        player.getUseItem().finishUsingItem(helper.getLevel(), player);
        player.stopUsingItem();
        // The same plant's specimens stack, so the newest is the last non-empty specimen slot.
        Object newest = "none";
        for (ItemStack stack : player.getInventory().items) {
            Specimen data = SpecimenItem.data(stack);
            if (data != null) {
                newest = data;
            }
        }
        helper.assertValueEqual(newest, Specimen.fresh(kind, key(plant)), "specimen of " + what);
        helper.assertValueEqual(specimens(player), count, "specimens after " + what);
    }

    private static ResourceLocation key(Block block) {
        return block.builtInRegistryHolder().key().location();
    }

    private static String key(Component component) {
        return component.getContents() instanceof TranslatableContents translatable
                ? translatable.getKey()
                : component.getString();
    }

    /** A survival mock player at (1, 1, 1) holding a full sampler in slot 0, with or without the botany upgrade. */
    private static Player player(GameTestHelper helper, boolean botany) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        ItemStack sampler = new ItemStack(FarmsContent.SAMPLER.get());
        if (botany) {
            SamplerUpgrades.setTier(sampler, SamplerUpgrades.Kind.BOTANY, 1);
        }
        player.getInventory().setItem(0, sampler);
        player.getInventory().selected = 0;
        player.getInventory().setItem(VIAL_SLOT, new ItemStack(FarmsContent.VIAL.get(), VIALS));
        return player;
    }

    /** {@code soil} at {@link #SOIL} with {@code plant} on top; returns the plant's absolute position. */
    private static BlockPos plant(GameTestHelper helper, Block soil, BlockState plant) {
        helper.setBlock(PLANT, Blocks.AIR);
        helper.setBlock(SOIL, soil);
        helper.setBlock(PLANT, plant);
        return helper.absolutePos(PLANT);
    }

    private static ItemStack sampler(Player player) {
        return player.getInventory().getItem(0);
    }

    /** Uses the held sampler on the top face of {@code pos} (absolute) as a right click does: first, then on. */
    private static InteractionResult use(Player player, BlockPos pos) {
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        UseOnContext context = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
        InteractionResult first = sampler(player).onItemUseFirst(context);
        return first != InteractionResult.PASS ? first : sampler(player).useOn(context);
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
