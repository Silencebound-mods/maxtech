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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The gel vat's cage: touching cage blocks form one vat, which runs only when its box is exactly the size its mob needs
 * (ceil of the hitbox, a pack's {@code vat_size} tag first), idles with a need line otherwise, shrinks an oversized mob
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
            Map.entry("vat_cage_exact_sizes", new Test(VatCageGameTests::exactSizes, "", "")),
            Map.entry("vat_cage_wrong_size_idles", new Test(VatCageGameTests::wrongSizeIdles, "", "")),
            Map.entry("vat_cage_not_a_box_idles", new Test(VatCageGameTests::notABoxIdles, "", "")),
            Map.entry("vat_cage_baby_zombie", new Test(VatCageGameTests::babyZombie, "", "")),
            Map.entry("vat_cage_oversized_shrinks", new Test(VatCageGameTests::oversizedShrinks, ";vat.maxSize", ";1")),
            Map.entry("vat_cage_size_override", new Test(VatCageGameTests::sizeOverride, "", "")),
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
        vat.setSpecimen(RollGameTests.specimen("enderman"));
        helper.assertTrue(vat.fits(), "an enderman fits 1x1x3");
        if (!(helper.getLevel().getBlockEntity(vat.corePos()) instanceof VatCageBlockEntity core)) {
            throw new GameTestAssertException("no core block entity");
        }
        int[] look = core.look();
        helper.assertTrue(look != null && VatLook.box(look[0]) && VatLook.gel(look[0]), "the core shows box and gel");
        helper.succeed();
    }

    /** Bridging two vats makes one; the absorbed vat's specimen drops, so both specimens are still there. */
    private static void mergeDropsAbsorbed(GameTestHelper helper) {
        GelVat first = RollGameTests.cage(helper, VAT, 1, 1, 1, -1);
        first.setSpecimen(RollGameTests.specimen("cow"));
        GelVat second = RollGameTests.cage(helper, VAT.east(2), 1, 1, 1, -1);
        second.setSpecimen(RollGameTests.specimen("chicken"));
        helper.setBlock(VAT.east(), FarmsContent.VAT_CAGE.get());
        GelVat merged = RollGameTests.vat(helper, VAT);
        helper.assertTrue(RollGameTests.vat(helper, VAT.east(2)) == merged, "one vat");
        helper.assertValueEqual(merged.sizeX(), 3, "the merged width");
        helper.assertTrue(first.isAlive() != second.isAlive(), "one vat object lives on");
        int held = merged.specimen().isEmpty() ? 0 : 1;
        int dropped = drops(helper, stack -> stack.is(FarmsContent.SPECIMEN.get()));
        helper.assertValueEqual(held + dropped, 2, "specimens held and dropped");
        helper.assertValueEqual(dropped, 1, "the absorbed specimen dropped");
        helper.succeed();
    }

    /** Chicken 1x1x1, creeper 1x1x2, enderman 1x1x3, spider 2x2x1; one block more does not fit. */
    private static void exactSizes(GameTestHelper helper) {
        exact(helper, "chicken", 1, 1);
        exact(helper, "creeper", 1, 2);
        exact(helper, "enderman", 1, 3);
        exact(helper, "spider", 2, 1);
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

    /** An enderman in a 1x1x2 box idles with "Enderman needs 1x1x3" and runs once the box grows to 1x1x3. */
    private static void wrongSizeIdles(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        GelVat vat = RollGameTests.cage(helper, VAT, 1, 2, 1, -1);
        vat.setSpecimen(RollGameTests.specimen("enderman"));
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
     * Three blocks in an L span 2x2x1, a spider's size, but are no box: the spider idles with its need line until the
     * fourth block goes in.
     */
    private static void notABoxIdles(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        GelVat vat = RollGameTests.cage(helper, VAT, 1, 1, 1, -1);
        helper.setBlock(VAT.east(), FarmsContent.VAT_CAGE.get());
        helper.setBlock(VAT.north(), FarmsContent.VAT_CAGE.get());
        vat.setSpecimen(RollGameTests.specimen("spider"));
        helper.assertFalse(vat.isBox(), "an L is no box");
        helper.assertValueEqual(vat.sizeX() * 10 + vat.sizeZ(), 22, "the L's bounds");
        helper.assertValueEqual(VatStatus.of(vat), VatStatus.WRONG_SIZE, "status");
        assertNeed(helper, vat, GelVat.NEEDS_SIZE_KEY, "2x2x1");
        helper.startSequence().thenIdle(QUIET)
                .thenExecute(() -> helper.assertTrue(vat.nextRoll() < 0, "no box starts no cycle"))
                .thenExecute(() -> helper.setBlock(VAT.east().north(), FarmsContent.VAT_CAGE.get()))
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

    /** The test pack's {@code vat_size/1x1x1} tag makes a cow (1x1x2 by its hitbox) a one-block vat. */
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
     * Breaking the top of an enderman's column mid-cycle keeps specimen and card in the rest, idles it and drops the
     * cycle; the column fits again once rebuilt; breaking every block drops the specimen and the card.
     */
    private static void brokenMidCycle(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        GelVat vat = RollGameTests.vatAt(helper, VAT, "enderman");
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
                    helper.assertTrue(
                            ItemStack.isSameItemSameComponents(rest[0].specimen(), RollGameTests.specimen("enderman")),
                            "the rest keeps the specimen");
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
                    helper.assertValueEqual(drops(helper,
                            stack -> ItemStack.isSameItemSameComponents(stack, RollGameTests.specimen("enderman"))), 1,
                            "the specimen dropped");
                    helper.assertValueEqual(
                            drops(helper,
                                    stack -> stack.is(FarmsContent.vatUpgrade(VatUpgradeItem.Kind.SPEED, 1).get())),
                            1, "the card dropped");
                    helper.assertValueEqual(seen[1], 3L, "the cage blocks dropped");
                }).thenSucceed();
    }

    /** A 2x2x1 spider vat saved and loaded is the same box with the same specimen and card on every block. */
    private static void saveLoad(GameTestHelper helper) {
        GelVat vat = RollGameTests.vatAt(helper, VAT, "spider");
        vat.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 2));
        GelVat loaded = RollGameTests.reload(helper, vat);
        helper.assertFalse(vat.isAlive(), "the unloaded vat stopped");
        helper.assertTrue(ItemStack.isSameItemSameComponents(loaded.specimen(), RollGameTests.specimen("spider")),
                "the specimen after the load");
        helper.assertValueEqual(loaded.speedPercent(), vat.speedPercent(), "the card after the load");
        helper.assertValueEqual(loaded.sizeX(), 2, "width after the load");
        helper.assertTrue(loaded.fits(), "fits after the load");
        for (int x = 0; x < 2; x++) {
            for (int z = 0; z < 2; z++) {
                helper.assertTrue(RollGameTests.vat(helper, VAT.offset(x, 0, -z)) == loaded,
                        "block " + x + "," + z + " is the loaded vat");
            }
        }
        helper.succeed();
    }

    /** A tube touching only the top block of an enderman's column joins the vat to the lab, and it runs. */
    private static void tubeAnyMember(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        BlockPos column = VAT.south();
        GelVat vat = RollGameTests.cage(helper, column, 1, 3, 1, 1);
        vat.setSpecimen(RollGameTests.specimen("enderman"));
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
        GelVat vat = RollGameTests.vatAt(helper, VAT, "enderman");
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
                for (int z = 0; z < 2; z++) {
                    helper.setBlock(VAT.offset(x, y, -z), Blocks.AIR);
                }
            }
        }
        helper.killAllEntitiesOfClass(ItemEntity.class);
    }

    private record Test(Consumer<GameTestHelper> function, String options, String values) {
    }
}
