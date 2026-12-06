package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabTubes;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.VatCage;
import dev.silencebound.maxtech.farms.vat.VatCageBlockEntity;
import dev.silencebound.maxtech.farms.vat.VatLook;
import dev.silencebound.maxtech.farms.vat.VatSize;
import dev.silencebound.maxtech.farms.vat.VatSizes;
import dev.silencebound.maxtech.farms.vat.VatStatus;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.multiblock.Need;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatSettings;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.transfer.PortFilter;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.util.List;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The gel vat's cage: touching cage blocks form one vat, which runs only when its box is exactly the size its mob needs
 * (its {@code vat_size} tag, else its hitbox; widths odd), idles with a need line otherwise, shrinks an oversized mob
 * only with a shrink card, keeps or drops its contents when blocks break, survives a save, joins a lab through any of
 * its blocks and counts as one vat.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class VatCageGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final String OPTIONS = "success.curve;success.maxPercent;danger.basicMaxClass";
    private static final String VALUES = "1=100;100;5";
    private static final BlockPos VAT = RollGameTests.VAT;
    /** Ticks a vat that must not run is watched. */
    private static final int QUIET = 60;
    private static final Map<String, Test> TESTS = Map.ofEntries(
            Map.entry("vat_cage_forms", new Test(VatCageGameTests::forms, "", "")),
            Map.entry("vat_cage_merge_drops_absorbed", new Test(VatCageGameTests::mergeDropsAbsorbed, "", "")),
            Map.entry("vat_cage_merge_moves_into_empty", new Test(VatCageGameTests::mergeMovesIntoEmpty, "", "")),
            Map.entry("vat_cage_split_keeps_contents", new Test(VatCageGameTests::splitKeepsContents, "", "")),
            Map.entry("vat_cage_item_keeps_settings", new Test(VatCageGameTests::itemKeepsSettings, "", "")),
            Map.entry("vat_cage_exact_sizes", new Test(VatCageGameTests::exactSizes, "", "")),
            Map.entry("vat_cage_wrong_size_idles", new Test(VatCageGameTests::wrongSizeIdles, "", "")),
            Map.entry("vat_cage_not_a_box_idles", new Test(VatCageGameTests::notABoxIdles, "", "")),
            Map.entry("vat_cage_baby_zombie", new Test(VatCageGameTests::babyZombie, "", "")),
            Map.entry("vat_cage_oversized_shrinks", new Test(VatCageGameTests::oversizedShrinks, ";vat.maxSize", ";1")),
            Map.entry("vat_cage_size_override", new Test(VatCageGameTests::sizeOverride, "", "")),
            Map.entry("vat_cage_model_size", new Test(VatCageGameTests::modelSize, "", "")),
            Map.entry("vat_cage_broken_mid_cycle", new Test(VatCageGameTests::brokenMidCycle, "", "")),
            Map.entry("vat_cage_save_load", new Test(VatCageGameTests::saveLoad, "", "")),
            Map.entry("vat_cage_tube_any_member", new Test(VatCageGameTests::tubeAnyMember, "", "")),
            Map.entry("vat_cage_limit_counts_vats",
                    new Test(VatCageGameTests::limitCountsVats, ";limits.maxVatsPerLab", ";1")));

    private VatCageGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            Consumer<GameTestHelper> function = test.getValue().function();
            event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                    MaxtechFarms.id(test.getKey()), () -> function);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            String name = test.getKey();
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(name),
                    new FarmsConfigEnvironment(name, OPTIONS + test.getValue().options(),
                            VALUES + test.getValue().values()));
            event.registerTest(MaxtechFarms.id(name), new FunctionGameTestInstance(
                    ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(name)),
                    new TestData<>(environment, STRUCTURE, 3 * RollGameTests.cycle() + 200, 0, true)));
        }
    }

    /** A column of three cage blocks is one vat with a 1x1x3 box; its core shows the box and the gel to clients. */
    private static void forms(GameTestHelper helper) {
        GelVat vat = RollGameTests.cage(helper, VAT, 1, 3, 1, -1);
        for (int y = 0; y < 3; y++) {
            helper.assertTrue(RollGameTests.vat(helper, VAT.above(y)) == vat, "block " + y + " is the same vat");
        }
        helper.assertTrue(vat.isBox(), "a column is a box");
        helper.assertValueEqual(vat.sizeY(), 3, "height");
        helper.assertValueEqual(vat.sizeX() * vat.sizeZ(), 1, "footprint");
        vat.setSpecimen(RollGameTests.specimen("wither_skeleton"));
        helper.assertTrue(vat.fits(), "a wither skeleton fits 1x1x3");
        if (!(helper.getLevel().getBlockEntity(vat.corePos()) instanceof VatCageBlockEntity core)) {
            throw new GameTestAssertException("no core block entity");
        }
        int[] look = core.look();
        helper.assertTrue(look != null && VatLook.box(look[0]) && VatLook.gel(look[0]), "the core shows box and gel");
        helper.succeed();
    }

    /**
     * Bridging two vats that both hold a specimen makes one; the absorbed vat's specimen and card drop, so both
     * specimens and the card are still there.
     */
    private static void mergeDropsAbsorbed(GameTestHelper helper) {
        GelVat first = RollGameTests.cage(helper, VAT, 1, 1, 1, -1);
        first.setSpecimen(RollGameTests.specimen("cow"));
        GelVat second = RollGameTests.cage(helper, VAT.east(2), 1, 1, 1, -1);
        second.setSpecimen(RollGameTests.specimen("chicken"));
        second.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1));
        helper.setBlock(VAT.east(), FarmsContent.VAT_CAGE.get());
        GelVat merged = RollGameTests.vat(helper, VAT);
        helper.assertTrue(RollGameTests.vat(helper, VAT.east(2)) == merged, "one vat");
        helper.assertValueEqual(merged.sizeX(), 3, "the merged width");
        helper.assertTrue(first.isAlive() && !second.isAlive(), "the vat placed first lives on");
        int held = merged.specimen().isEmpty() ? 0 : 1;
        int dropped = drops(helper, stack -> stack.is(FarmsContent.SPECIMEN.get()));
        helper.assertValueEqual(held + dropped, 2, "specimens held and dropped");
        helper.assertValueEqual(dropped, 1, "the absorbed specimen dropped");
        helper.assertValueEqual(cards(merged), 0, "cards held");
        helper.assertValueEqual(drops(helper, VatCageGameTests::isSpeedCard), 1, "the absorbed card dropped");
        helper.succeed();
    }

    /** Bridging an empty vat to one with a specimen and a card moves both into the survivor; nothing drops. */
    private static void mergeMovesIntoEmpty(GameTestHelper helper) {
        GelVat first = RollGameTests.cage(helper, VAT, 1, 1, 1, -1);
        GelVat second = RollGameTests.cage(helper, VAT.east(2), 1, 1, 1, -1);
        second.setSpecimen(RollGameTests.specimen("chicken"));
        second.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1));
        helper.setBlock(VAT.east(), FarmsContent.VAT_CAGE.get());
        GelVat merged = RollGameTests.vat(helper, VAT.east(2));
        helper.assertTrue(merged == first && !second.isAlive(), "the empty vat placed first lives on");
        helper.assertTrue(ItemStack.isSameItemSameComponents(merged.specimen(), RollGameTests.specimen("chicken")),
                "the specimen moved");
        helper.assertValueEqual(cards(merged), 1, "the card moved");
        helper.assertTrue(second.specimen().isEmpty() && cards(second) == 0, "the absorbed vat is empty");
        helper.assertValueEqual(drops(helper, stack -> stack.is(FarmsContent.SPECIMEN.get())), 0, "specimens dropped");
        helper.assertValueEqual(drops(helper, VatCageGameTests::isSpeedCard), 0, "cards dropped");
        helper.succeed();
    }

    /**
     * Breaking the middle of an wither skeleton's column splits it in two: one part keeps specimen and card, the other
     * is an empty, live vat, and nothing drops but the broken block.
     */
    private static void splitKeepsContents(GameTestHelper helper) {
        GelVat vat = RollGameTests.vatAt(helper, VAT, "wither_skeleton");
        vat.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1));
        helper.getLevel().destroyBlock(helper.absolutePos(VAT.above()), true);
        // Lib splits in its coalesced refill, on a block tick.
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        RollGameTests.vat(helper, VAT) != RollGameTests.vat(helper, VAT.above(2)), "two vats"))
                .thenExecute(() -> {
                    GelVat bottom = RollGameTests.vat(helper, VAT);
                    GelVat top = RollGameTests.vat(helper, VAT.above(2));
                    helper.assertTrue(bottom.isAlive() && top.isAlive(), "both parts live");
                    GelVat full = bottom.specimen().isEmpty() ? top : bottom;
                    GelVat empty = full == bottom ? top : bottom;
                    helper.assertTrue(ItemStack.isSameItemSameComponents(full.specimen(),
                            RollGameTests.specimen("wither_skeleton")), "one part keeps the specimen");
                    helper.assertValueEqual(cards(full), 1, "that part keeps the card");
                    helper.assertTrue(empty.specimen().isEmpty() && cards(empty) == 0, "the other part is empty");
                    helper.assertValueEqual(drops(helper, stack -> stack.is(FarmsContent.SPECIMEN.get())), 0,
                            "specimens dropped");
                    helper.assertValueEqual(drops(helper, VatCageGameTests::isSpeedCard), 0, "cards dropped");
                    helper.assertValueEqual(drops(helper, stack -> stack.is(FarmsContent.VAT_CAGE_ITEM.get())), 1,
                            "the broken block dropped");
                }).thenSucceed();
    }

    /**
     * The last block of a vat drops with the vat's filter and rate, whether the drops are worked out before the block
     * goes ({@code Level.destroyBlock}) or after (a player's break); placed again it forms a vat with those settings,
     * owned by the player who placed it. Placed into a vat that stands, it leaves that vat's settings alone.
     */
    private static void itemKeepsSettings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SlotFilter<ItemKey> allow = GelVat.NO_FILTER.withMode(PortFilter.Mode.ALLOW);
        GelVat first = RollGameTests.cage(helper, VAT, 1, 1, 1, -1);
        first.setFilter(allow);
        first.setChosenRate(RateMode.BOOST);
        VatSettings firstSettings = new VatSettings(allow, RateMode.BOOST);
        GelVat second = RollGameTests.cage(helper, VAT.east(2), 1, 1, 1, -1);
        second.setChosenRate(RateMode.AUTO);
        VatSettings secondSettings = new VatSettings(GelVat.NO_FILTER, RateMode.AUTO);
        RollGameTests.cage(helper, VAT.east(4), 1, 1, 1, -1);
        level.destroyBlock(helper.absolutePos(VAT), true);
        // A player's break: the block goes first, the drops follow with the block entity kept from before.
        BlockPos at = helper.absolutePos(VAT.east(2));
        BlockState state = level.getBlockState(at);
        BlockEntity entity = level.getBlockEntity(at);
        level.removeBlock(at, false);
        Block.dropResources(state, level, at, entity);
        level.destroyBlock(helper.absolutePos(VAT.east(4)), true);
        ItemStack firstItem = settingsDrop(helper, firstSettings);
        ItemStack secondItem = settingsDrop(helper, secondSettings);
        helper.assertValueEqual(drops(helper,
                stack -> stack.is(FarmsContent.VAT_CAGE_ITEM.get()) && !stack.has(FarmsContent.VAT_SETTINGS.get())), 1,
                "the default vat's plain block");
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        place(helper, player, firstItem, VAT);
        GelVat placed = RollGameTests.vat(helper, VAT);
        helper.assertTrue(placed != first, "a new vat");
        helper.assertValueEqual(placed.filter(), allow, "the filter came back");
        helper.assertValueEqual(placed.chosenRate(), RateMode.BOOST, "the rate came back");
        helper.assertValueEqual(placed.ownerRecord().owner(), player.getUUID(), "the placer owns it");
        place(helper, player, secondItem, VAT.above());
        helper.assertTrue(RollGameTests.vat(helper, VAT.above()) == placed, "the block joined the vat");
        helper.assertValueEqual(placed.chosenRate(), RateMode.BOOST, "the standing vat's rate wins");
        helper.assertValueEqual(placed.filter(), allow, "the standing vat's filter wins");
        helper.succeed();
    }

    /** The one cage item lying around with {@code settings}, taken; fails the test when there is none or more. */
    private static ItemStack settingsDrop(GameTestHelper helper, VatSettings settings) {
        AABB around = new AABB(helper.absolutePos(VAT)).inflate(6);
        List<ItemEntity> found = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around,
                entity -> entity.getItem().is(FarmsContent.VAT_CAGE_ITEM.get())
                        && settings.equals(entity.getItem().get(FarmsContent.VAT_SETTINGS.get())));
        helper.assertValueEqual(found.size(), 1, "cage items with " + settings);
        ItemStack stack = found.get(0).getItem().copy();
        found.get(0).discard();
        return stack;
    }

    /** {@code player} places {@code stack} at {@code pos} as a click would. */
    private static void place(GameTestHelper helper, Player player, ItemStack stack, BlockPos pos) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = helper.absolutePos(pos);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false)));
        helper.assertBlockPresent(FarmsContent.VAT_CAGE.get(), pos);
    }

    private static boolean isSpeedCard(ItemStack stack) {
        return stack.is(FarmsContent.vatUpgrade(VatUpgradeItem.Kind.SPEED, 1).get());
    }

    /** Upgrade cards in {@code vat}. */
    private static int cards(GelVat vat) {
        int total = 0;
        for (int slot = GelVat.UPGRADE_FIRST; slot < GelVat.SIZE; slot++) {
            total += vat.slots().stack(slot).getCount();
        }
        return total;
    }

    /** Chicken 1x1x1, creeper 1x1x2, wither skeleton 1x1x3, spider 3x3x1; one block more does not fit. */
    private static void exactSizes(GameTestHelper helper) {
        exact(helper, "chicken", 1, 1);
        exact(helper, "creeper", 1, 2);
        exact(helper, "wither_skeleton", 1, 3);
        exact(helper, "spider", 3, 1);
        helper.succeed();
    }

    private static void exact(GameTestHelper helper, String mob, int width, int height) {
        helper.assertValueEqual(RollGameTests.sizeOf(mob), new VatSize(width, height), mob + "'s size");
        GelVat vat = RollGameTests.vatAt(helper, VAT, mob);
        helper.assertTrue(vat.fits(), mob + " fits " + width + "x" + width + "x" + height);
        helper.assertTrue(vat.need().isEmpty(), mob + " needs nothing");
        BlockPos top = VAT.above(height);
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < width; z++) {
                helper.setBlock(top.offset(x, 0, -z), FarmsContent.VAT_CAGE.get());
            }
        }
        GelVat taller = RollGameTests.vat(helper, VAT);
        helper.assertFalse(taller.fits(), mob + " does not fit a box one block taller");
        taller.take();
        clear(helper);
    }

    /**
     * A wither skeleton in a 1x1x2 box idles with "Wither Skeleton needs 1x1x3" and runs once the box grows to 1x1x3.
     */
    private static void wrongSizeIdles(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        GelVat vat = RollGameTests.cage(helper, VAT, 1, 2, 1, -1);
        vat.setSpecimen(RollGameTests.specimen("wither_skeleton"));
        helper.assertValueEqual(VatStatus.of(vat), VatStatus.WRONG_SIZE, "status");
        assertNeed(helper, vat, GelVat.NEEDS_SIZE_KEY, "1x1x3");
        helper.startSequence().thenIdle(QUIET)
                .thenExecute(() -> helper.assertTrue(vat.nextRoll() < 0, "a wrong box starts no cycle"))
                .thenExecute(() -> helper.setBlock(VAT.above(2), FarmsContent.VAT_CAGE.get()))
                .thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "the right box starts a cycle"))
                .thenExecute(() -> helper.assertValueEqual(VatStatus.of(vat), VatStatus.RUNNING, "status"))
                .thenSucceed();
    }

    /**
     * Eight blocks of a 3x3 floor span a spider's 3x3x1 but are no box: the spider idles with its need line until the
     * ninth block goes in.
     */
    private static void notABoxIdles(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                if (x < 2 || z < 2) {
                    helper.setBlock(VAT.offset(x, 0, -z), FarmsContent.VAT_CAGE.get());
                }
            }
        }
        GelVat vat = RollGameTests.vat(helper, VAT);
        vat.setSpecimen(RollGameTests.specimen("spider"));
        helper.assertFalse(vat.isBox(), "a floor short of a corner is no box");
        helper.assertValueEqual(vat.sizeX() * 10 + vat.sizeZ(), 33, "its bounds");
        helper.assertValueEqual(VatStatus.of(vat), VatStatus.WRONG_SIZE, "status");
        assertNeed(helper, vat, GelVat.NEEDS_SIZE_KEY, "3x3x1");
        helper.startSequence().thenIdle(QUIET)
                .thenExecute(() -> helper.assertTrue(vat.nextRoll() < 0, "no box starts no cycle"))
                .thenExecute(() -> helper.setBlock(VAT.offset(2, 0, -2), FarmsContent.VAT_CAGE.get()))
                .thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "the full box starts a cycle"))
                .thenSucceed();
    }

    /** A sampled baby zombie needs 1x1x1; an adult's sample needs 1x1x2. */
    private static void babyZombie(GameTestHelper helper) {
        Zombie baby = helper.spawn(EntityType.ZOMBIE, VAT.east(3).above());
        baby.setBaby(true);
        ItemStack babySample = SpecimenItem.of(SamplerItem.specimenOf(baby));
        Zombie adult = helper.spawn(EntityType.ZOMBIE, VAT.east(3).above());
        ItemStack adultSample = SpecimenItem.of(SamplerItem.specimenOf(adult));
        GelVat vat = RollGameTests.cage(helper, VAT, 1, 1, 1, -1);
        vat.setSpecimen(babySample);
        helper.assertTrue(vat.fits(), "a baby zombie fits 1x1x1");
        vat.take();
        vat.setSpecimen(adultSample);
        helper.assertFalse(vat.fits(), "an adult zombie does not");
        helper.assertValueEqual(vat.neededSize().orElseThrow(), new VatSize(1, 2), "an adult's size");
        baby.discard();
        adult.discard();
        helper.succeed();
    }

    /**
     * With {@code vat.maxSize} 1 a creeper (1x1x2) is oversized: it idles with the shrink need line until a shrink card
     * goes in, then runs in 1x1x1.
     */
    private static void oversizedShrinks(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        GelVat vat = RollGameTests.cage(helper, VAT, 1, 1, 1, -1);
        vat.setSpecimen(RollGameTests.specimen("creeper"));
        helper.assertTrue(vat.isOversized(), "oversized without a card");
        helper.assertValueEqual(VatStatus.of(vat), VatStatus.NEEDS_SHRINK, "status");
        assertNeed(helper, vat, GelVat.NEEDS_SHRINK_KEY, "1");
        helper.startSequence().thenIdle(QUIET)
                .thenExecute(() -> helper.assertTrue(vat.nextRoll() < 0, "an oversized mob starts no cycle"))
                .thenExecute(() -> vat.slots().set(GelVat.UPGRADE_FIRST,
                        UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SHRINK, 1)))
                .thenExecute(() -> {
                    helper.assertFalse(vat.isOversized(), "not oversized with a card");
                    helper.assertValueEqual(vat.neededSize().orElseThrow(), new VatSize(1, 1), "the shrunk size");
                }).thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "the shrunk creeper starts a cycle"))
                .thenSucceed();
    }

    /**
     * The test pack takes the cow out of Farms' {@code vat_size/3x3x2} tag ({@code "remove"}) and puts it in
     * {@code vat_size/1x1x1}, so a cow (1x1x2 by its hitbox) is a one-block vat in these tests.
     */
    private static void sizeOverride(GameTestHelper helper) {
        helper.assertValueEqual(VatSizes.override(EntityType.COW).orElseThrow(), new VatSize(1, 1), "the override");
        helper.assertValueEqual(VatSize.of(EntityType.COW.getWidth(), EntityType.COW.getHeight()), new VatSize(1, 2),
                "a cow's hitbox size");
        GelVat vat = RollGameTests.cage(helper, VAT, 1, 2, 1, -1);
        vat.setSpecimen(RollGameTests.specimen("cow"));
        helper.assertFalse(vat.fits(), "the hitbox size does not fit");
        vat.take();
        clear(helper);
        GelVat small = RollGameTests.vatAt(helper, VAT, "cow");
        helper.assertTrue(small.fits(), "the tagged size fits");
        helper.succeed();
    }

    /**
     * Vats are sized by the mob's model where Farms' tags say so: Farms ships the cow in {@code vat_size/3x3x2} (the
     * test pack takes it out again, see {@link #sizeOverride}), and a pig, whose 0.9 wide hitbox is a 1x1x1 box but
     * whose model is 1.5 long, is a 3x3x1 vat: a one-block cage is the wrong size. A spider, which no tag names, gets
     * its hitbox rounded up to an odd width, 1.4 to 3x3x1; a pack tag's even width rounds up the same way.
     */
    private static void modelSize(GameTestHelper helper) {
        helper.assertTrue(shipped(helper, "3x3x2").contains("minecraft:cow"), "Farms ships the cow as 3x3x2");
        helper.assertValueEqual(VatSize.of(EntityType.PIG.getWidth(), EntityType.PIG.getHeight()), new VatSize(1, 1),
                "a pig's hitbox size");
        helper.assertValueEqual(RollGameTests.sizeOf("pig"), new VatSize(3, 1), "a pig's size");
        RollGameTests.lab(helper, 1000, 5000);
        GelVat small = RollGameTests.cage(helper, VAT, 1, 1, 1, -1);
        small.setSpecimen(RollGameTests.specimen("pig"));
        helper.assertValueEqual(VatStatus.of(small), VatStatus.WRONG_SIZE, "a pig in one block");
        assertNeed(helper, small, GelVat.NEEDS_SIZE_KEY, "3x3x1");
        small.take();
        clear(helper);
        helper.assertTrue(VatSizes.override(EntityType.SPIDER).isEmpty(), "no tag names the spider");
        helper.assertValueEqual(RollGameTests.sizeOf("spider"), new VatSize(3, 1), "a spider's size");
        // The test pack tags the rabbit 2x2x1: an even width from a pack rounds up to odd too.
        helper.assertValueEqual(RollGameTests.sizeOf("rabbit"), new VatSize(3, 1), "a pack's 2x2x1 rabbit");
        GelVat pig = RollGameTests.vatAt(helper, VAT, "pig");
        helper.assertTrue(pig.fits(), "a pig fits 3x3x1");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(pig.nextRoll() >= 0, "the pig's cycle started"))
                .thenSucceed();
    }

    /** The mob ids in Farms' own {@code vat_size/<size>} tag file, as the mod ships it (no other pack's file). */
    private static String shipped(GameTestHelper helper, String size) {
        ResourceLocation file = MaxtechFarms.id("tags/entity_type/" + VatSizes.TAG_FOLDER + size + ".json");
        StringBuilder ids = new StringBuilder();
        for (Resource resource : helper.getLevel().getServer().getResourceManager().getResourceStack(file)) {
            if (resource.sourcePackId().contains("gametest_pack")) {
                continue;
            }
            try (Reader reader = resource.openAsReader()) {
                ids.append(JsonParser.parseReader(reader).getAsJsonObject().get("values"));
            } catch (IOException e) {
                throw new GameTestAssertException("cannot read " + file + ": " + e.getMessage());
            }
        }
        return ids.toString();
    }

    /**
     * Breaking the top of an wither skeleton's column mid-cycle keeps specimen and card in the rest, idles it and drops
     * the cycle; the column fits again once rebuilt; breaking every block drops the specimen and the card.
     */
    private static void brokenMidCycle(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        GelVat vat = RollGameTests.vatAt(helper, VAT, "wither_skeleton");
        vat.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1));
        GelVat[] rest = new GelVat[1];
        // Read right after each break: a step whose check fails runs again on the next tick.
        long[] seen = new long[3];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.getLevel().destroyBlock(helper.absolutePos(VAT.above(2)), true);
                    rest[0] = RollGameTests.vat(helper, VAT);
                    seen[0] = rest[0].nextRoll();
                }).thenExecute(() -> {
                    helper.assertTrue(ItemStack.isSameItemSameComponents(rest[0].specimen(),
                            RollGameTests.specimen("wither_skeleton")), "the rest keeps the specimen");
                    helper.assertValueEqual(rest[0].speedPercent(), vat.speedPercent(), "the rest keeps the card");
                    helper.assertFalse(rest[0].fits(), "1x1x2 does not fit");
                    helper.assertValueEqual(seen[0], -1L, "the cycle after the break");
                    helper.assertValueEqual(VatStatus.of(rest[0]), VatStatus.WRONG_SIZE, "status");
                    helper.assertValueEqual(drops(helper, stack -> stack.is(FarmsContent.SPECIMEN.get())), 0,
                            "no specimen dropped yet");
                }).thenExecute(() -> helper.setBlock(VAT.above(2), FarmsContent.VAT_CAGE.get()))
                .thenWaitUntil(() -> helper.assertTrue(RollGameTests.vat(helper, VAT).nextRoll() >= 0,
                        "the rebuilt column starts a cycle"))
                .thenExecute(() -> {
                    int cages = drops(helper, stack -> stack.is(FarmsContent.VAT_CAGE_ITEM.get()));
                    for (int y = 2; y >= 0; y--) {
                        helper.getLevel().destroyBlock(helper.absolutePos(VAT.above(y)), true);
                    }
                    seen[1] = (long) drops(helper, stack -> stack.is(FarmsContent.VAT_CAGE_ITEM.get())) - cages;
                }).thenExecute(() -> {
                    helper.assertValueEqual(drops(helper, stack -> ItemStack.isSameItemSameComponents(stack,
                            RollGameTests.specimen("wither_skeleton"))), 1, "the specimen dropped");
                    helper.assertValueEqual(
                            drops(helper,
                                    stack -> stack.is(FarmsContent.vatUpgrade(VatUpgradeItem.Kind.SPEED, 1).get())),
                            1, "the card dropped");
                    helper.assertValueEqual(seen[1], 3L, "the cage blocks dropped");
                }).thenSucceed();
    }

    /**
     * A 3x3x1 spider vat saved and loaded mid-cycle is the same box with the same specimen, card and next roll on every
     * block.
     */
    private static void saveLoad(GameTestHelper helper) {
        GelVat vat = RollGameTests.vatAt(helper, VAT, "spider");
        vat.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 2));
        long nextRoll = helper.getLevel().getGameTime() + 500;
        vat.setNextRoll(nextRoll);
        GelVat loaded = RollGameTests.reload(helper, vat);
        helper.assertValueEqual(loaded.nextRoll(), nextRoll, "the cycle goes on after the load");
        helper.assertFalse(vat.isAlive(), "the unloaded vat stopped");
        helper.assertTrue(ItemStack.isSameItemSameComponents(loaded.specimen(), RollGameTests.specimen("spider")),
                "the specimen after the load");
        helper.assertValueEqual(loaded.speedPercent(), vat.speedPercent(), "the card after the load");
        helper.assertValueEqual(loaded.sizeX(), 3, "width after the load");
        helper.assertTrue(loaded.fits(), "fits after the load");
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                helper.assertTrue(RollGameTests.vat(helper, VAT.offset(x, 0, -z)) == loaded,
                        "block " + x + "," + z + " is the loaded vat");
            }
        }
        helper.succeed();
    }

    /** A tube touching only the top block of an wither skeleton's column joins the vat to the lab, and it runs. */
    private static void tubeAnyMember(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        BlockPos column = VAT.south();
        GelVat vat = RollGameTests.cage(helper, column, 1, 3, 1, 1);
        vat.setSpecimen(RollGameTests.specimen("wither_skeleton"));
        for (BlockPos tube : new BlockPos[]{VAT.west().above(), VAT.west().above(2), VAT.above(2)}) {
            helper.setBlock(tube, LabTubes.TUBE.block().get());
        }
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.lab().isPresent(), "the vat joined"))
                .thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started")).thenSucceed();
    }

    /** With one vat a lab, a 1x1x3 vat touching three tubes is one vat, not three, and runs. */
    private static void limitCountsVats(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        for (int y = 1; y < 3; y++) {
            helper.setBlock(VAT.west().above(y), LabTubes.TUBE.block().get());
        }
        GelVat vat = RollGameTests.vatAt(helper, VAT, "wither_skeleton");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.lab().isPresent(), "the vat joined"))
                .thenExecute(() -> {
                    LabNetwork lab = vat.lab().orElseThrow();
                    helper.assertValueEqual(lab.vatCount(), 1, "vats in the lab");
                    helper.assertFalse(lab.isOverVatLimit(vat), "the vat is within the limit");
                }).thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> helper.assertValueEqual(VatStatus.of(vat), VatStatus.RUNNING, "status"))
                .thenSucceed();
    }

    private static void assertNeed(GameTestHelper helper, GelVat vat, String key, String size) {
        Need need = vat.need().orElseThrow(() -> new GameTestAssertException("no need line"));
        helper.assertValueEqual(need.key(), key, "need key");
        helper.assertValueEqual(need.args().get(1).getString(), size, "need size");
    }

    /** Item stacks matching {@code test} lying around the vat. */
    private static int drops(GameTestHelper helper, Predicate<ItemStack> test) {
        AABB around = new AABB(helper.absolutePos(VAT)).inflate(4);
        int total = 0;
        for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, around,
                entity -> test.test(entity.getItem()))) {
            total += item.getItem().getCount();
        }
        return total;
    }

    /** Removes every cage block east and north of {@link #VAT} and the items lying around. */
    private static void clear(GameTestHelper helper) {
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 4; y++) {
                for (int z = 0; z < 3; z++) {
                    helper.setBlock(VAT.offset(x, y, -z), Blocks.AIR);
                }
            }
        }
        helper.killAllEntitiesOfClass(ItemEntity.class);
    }

    private record Test(Consumer<GameTestHelper> function, String options, String values) {
    }
}
