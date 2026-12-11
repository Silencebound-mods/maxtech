package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.booster.Boosters;
import dev.silencebound.maxtech.farms.booster.ClimateCardItem;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.mineral.MineralCluster;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.mineral.MineralVatMenu;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.menu.MenuTesting;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Mineral vat clusters (Farms PRD 10, FM7 item 6): touching vats form one cluster, which splits when a vat between them
 * goes or its chunk unloads; the shared upgrade and booster slots reach every member and drop once; one tube brings the
 * whole cluster into the lab; the yield bonus is 0 alone, +5 % for six and at most +10 %; the cluster comes back as it
 * was after a save and load.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class ClusterGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    /** The tube at {@link RollGameTests#TUBE} touches the first vat of the row only. */
    private static final BlockPos A = RollGameTests.VAT;
    private static final BlockPos B = A.east();
    private static final BlockPos C = B.east();
    private static final ResourceLocation CERTAIN = MaxtechFarms.id("test_certain");
    private static final String SUCCEED = "success.curve;success.maxPercent";
    private static final String SUCCEED_VALUES = "1=100;100";

    private record Test(Consumer<GameTestHelper> function, String options, String values, int ticks) {
    }

    private static final Map<String, Test> TESTS = Map.ofEntries(
            Map.entry("cluster_forms_and_splits",
                    new Test(ClusterGameTests::formsAndSplits, SUCCEED, SUCCEED_VALUES, 200)),
            Map.entry("cluster_unloaded_chunk",
                    new Test(ClusterGameTests::unloadedChunk, SUCCEED, SUCCEED_VALUES, 600)),
            Map.entry("cluster_shared_slots", new Test(ClusterGameTests::sharedSlots, SUCCEED, SUCCEED_VALUES, 200)),
            Map.entry("cluster_brought_cards", new Test(ClusterGameTests::broughtCards, SUCCEED, SUCCEED_VALUES, 200)),
            Map.entry("cluster_drops_once", new Test(ClusterGameTests::dropsOnce, SUCCEED, SUCCEED_VALUES, 200)),
            Map.entry("cluster_screen", new Test(ClusterGameTests::screen, SUCCEED, SUCCEED_VALUES, 200)),
            Map.entry("cluster_screen_holder_changes",
                    new Test(ClusterGameTests::screenHolderChanges, SUCCEED, SUCCEED_VALUES, 200)),
            Map.entry("cluster_one_tube",
                    new Test(ClusterGameTests::oneTube, SUCCEED + ";clusters.bonusPercentPerBlock",
                            SUCCEED_VALUES + ";0", 3 * MineralVatGameTests.cycle() + 200)),
            Map.entry("cluster_bonus_size", new Test(ClusterGameTests::bonusSize, SUCCEED, SUCCEED_VALUES, 200)),
            Map.entry("cluster_bonus_yield",
                    new Test(ClusterGameTests::bonusYield,
                            SUCCEED + ";clusters.bonusPercentPerBlock;clusters.bonusMaxPercent",
                            SUCCEED_VALUES + ";100;100", 3 * MineralVatGameTests.cycle() + 200)),
            Map.entry("cluster_save_load", new Test(ClusterGameTests::saveLoad, SUCCEED, SUCCEED_VALUES, 200)));

    private ClusterGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            Consumer<GameTestHelper> function = test.getValue().function();
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), () -> function);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            String name = test.getKey();
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(name),
                    new FarmsConfigEnvironment(name, test.getValue().options(), test.getValue().values()));
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, test.getValue().ticks(), 0, true)));
        }
    }

    /**
     * Three vats in a row are one cluster; breaking the middle one leaves two vats alone; placing it again joins all
     * three; a vat that touches only on an edge stays out.
     */
    private static void formsAndSplits(GameTestHelper helper) {
        MineralVatBlockEntity a = vat(helper, A);
        MineralVatBlockEntity b = vat(helper, B);
        MineralVatBlockEntity c = vat(helper, C);
        MineralVatBlockEntity diagonal = vat(helper, C.east().south());
        assertCluster(helper, 3, a, b, c);
        assertCluster(helper, 1, diagonal);
        helper.getLevel().destroyBlock(helper.absolutePos(B), false);
        assertCluster(helper, 1, a);
        assertCluster(helper, 1, c);
        MineralVatBlockEntity again = vat(helper, B);
        assertCluster(helper, 3, a, again, c);
        helper.succeed();
    }

    /**
     * A cluster across a chunk border shrinks to its loaded part while the other chunk is away and is whole again once
     * it loads.
     */
    private static void unloadedChunk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // The anchor's ticket keeps two chunks beside it at full status, not the third (as in LabNetworkGameTests).
        int anchorX = 6300;
        int chunkZ = 6300;
        int nearX = anchorX + 2;
        int farX = anchorX + 3;
        int y = helper.absolutePos(BlockPos.ZERO).getY() + 1;
        BlockPos second = new BlockPos(nearX * 16 + 15, y, chunkZ * 16 + 8);
        BlockPos first = second.west();
        BlockPos away = second.east();
        BlockPos[] all = {first, second, away};
        helper.startSequence().thenExecute(() -> {
            level.setChunkForced(anchorX, chunkZ, true);
            level.setChunkForced(farX, chunkZ, true);
            level.getChunk(nearX, chunkZ);
            level.getChunk(farX, chunkZ);
            for (BlockPos pos : all) {
                level.setBlock(pos, MineralVatContent.MINERAL_VAT.get().defaultBlockState(), Block.UPDATE_ALL);
            }
        }).thenWaitUntil(() -> helper.assertValueEqual(at(level, first).cluster().size(), 3, "the whole cluster"))
                .thenExecute(() -> level.setChunkForced(farX, chunkZ, false)).thenWaitUntil(() -> helper
                        .assertTrue(level.getChunkSource().getChunkNow(farX, chunkZ) == null, "the far chunk unloaded"))
                .thenExecute(() -> {
                    assertCluster(helper, 2, at(level, first), at(level, second));
                    level.setChunkForced(farX, chunkZ, true);
                    level.getChunk(farX, chunkZ);
                }).thenWaitUntil(() -> helper.assertValueEqual(at(level, first).cluster().size(), 3,
                        "whole again after the load"))
                .thenExecute(() -> {
                    for (BlockPos pos : all) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                    level.setChunkForced(farX, chunkZ, false);
                    level.setChunkForced(anchorX, chunkZ, false);
                }).thenSucceed();
    }

    /**
     * A card put into the shared slots through any member sits in the holder alone and counts for every member, and so
     * does a climate card; a member's own upgrade and booster slots stay empty.
     */
    private static void sharedSlots(GameTestHelper helper) {
        MineralVatBlockEntity a = vat(helper, A);
        MineralVatBlockEntity b = vat(helper, B);
        MineralVatBlockEntity c = vat(helper, C);
        int alone = c.speedPercent();
        c.sharedSlots().set(MineralVatBlockEntity.UPGRADE_FIRST,
                UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 2));
        MineralVatBlockEntity holder = c.cluster().holder();
        int fast = FarmsServerConfig.upgradesSpeedPercent(2);
        helper.assertTrue(fast != alone, "the card changes the speed");
        for (MineralVatBlockEntity vat : List.of(a, b, c)) {
            helper.assertValueEqual(vat.speedPercent(), fast, "the speed of " + vat.getBlockPos());
            helper.assertValueEqual(ownCards(vat), vat == holder ? 1 : 0, "cards in " + vat.getBlockPos());
        }
        helper.assertTrue(b.climate() == null, "no climate card yet");
        a.sharedSlots().set(MineralVatBlockEntity.CATALYST + Boosters.CLIMATE,
                ClimateCardItem.recorded(Tags.Biomes.IS_DESERT));
        for (MineralVatBlockEntity vat : List.of(a, b, c)) {
            helper.assertValueEqual(vat.climate(), Tags.Biomes.IS_DESERT, "the card's tag at " + vat.getBlockPos());
            helper.assertValueEqual(ownCards(vat), vat == holder ? 2 : 0, "cards in " + vat.getBlockPos());
        }
        helper.succeed();
    }

    /**
     * A vat that brings a card of its own into a cluster whose holder has one hands it to the holder's free slot, and
     * what does not fit drops as an item: nothing is lost or doubled.
     */
    private static void broughtCards(GameTestHelper helper) {
        MineralVatBlockEntity a = vat(helper, A);
        MineralVatBlockEntity b = vat(helper, B);
        a.sharedSlots().set(MineralVatBlockEntity.UPGRADE_FIRST,
                UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1));
        a.sharedSlots().set(MineralVatBlockEntity.UPGRADE_FIRST + 1,
                UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1));
        a.sharedSlots().set(MineralVatBlockEntity.UPGRADE_FIRST + 2,
                UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1));
        MineralVatBlockEntity holder = a.cluster().holder();
        MineralVatBlockEntity other = holder == a ? b : a;
        // Two cards in the member's own slots, as a vat placed from an item that kept them would hold.
        other.slots().set(MineralVatBlockEntity.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 1));
        other.slots().set(MineralVatBlockEntity.UPGRADE_FIRST + 3,
                UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 1));
        helper.assertTrue(other.cluster().holder() == holder, "the holder stays");
        helper.assertValueEqual(ownCards(holder), 4, "the holder's slots are full");
        helper.assertValueEqual(ownCards(other), 0, "the member holds none");
        List<ItemEntity> dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(A)).inflate(4));
        helper.assertValueEqual(dropped.size(), 1, "the card that did not fit dropped");
        helper.assertTrue(dropped.get(0).getItem().getItem() instanceof VatUpgradeItem, "it is the card");
        dropped.get(0).discard();
        helper.succeed();
    }

    /**
     * Breaking a member drops its vat without the shared card; breaking the holder drops the card with it, once, and
     * the rest of the cluster runs without it. Every dropped vat placed again alone holds one card in all.
     */
    private static void dropsOnce(GameTestHelper helper) {
        MineralVatBlockEntity a = vat(helper, A);
        MineralVatBlockEntity b = vat(helper, B);
        MineralVatBlockEntity c = vat(helper, C);
        a.setPlacedAt(1);
        b.setPlacedAt(2);
        c.setPlacedAt(3);
        b.sharedSlots().set(MineralVatBlockEntity.UPGRADE_FIRST,
                UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 2));
        MineralVatBlockEntity holder = b.cluster().holder();
        helper.assertTrue(holder == a, "the first placed vat holds the shared slots");
        int fast = FarmsServerConfig.upgradesSpeedPercent(2);
        ServerLevel level = helper.getLevel();
        level.destroyBlock(helper.absolutePos(C), true);
        helper.assertValueEqual(b.speedPercent(), fast, "the rest keeps the card after a member broke");
        level.destroyBlock(helper.absolutePos(A), true);
        helper.assertValueEqual(b.cluster().size(), 1, "the last vat is alone");
        helper.assertTrue(b.speedPercent() != fast, "without the holder the card is gone from the rest");
        level.destroyBlock(helper.absolutePos(B), true);
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(B)).inflate(4));
        helper.assertValueEqual(drops.size(), 3, "three vats dropped, nothing else");
        ServerPlayer player = RollGameTests.player(helper);
        int cards = 0;
        List<BlockPos> places = List.of(new BlockPos(0, 1, 3), new BlockPos(2, 1, 3), new BlockPos(4, 1, 3));
        for (int i = 0; i < drops.size(); i++) {
            ItemStack stack = drops.get(i).getItem().copy();
            helper.assertTrue(stack.is(MineralVatContent.MINERAL_VAT_ITEM.get()), "a vat dropped");
            drops.get(i).discard();
            BlockPos place = places.get(i);
            helper.setBlock(place.below(), Blocks.STONE);
            RollGameTests.use(helper, player, stack, place.below());
            cards += ownCards(MineralVatGameTests.vat(helper, place));
        }
        helper.assertValueEqual(cards, 1, "the card dropped once");
        helper.succeed();
    }

    /**
     * A member's screen shows the holder's shared slots and puts a card there; once the holder breaks the screen is no
     * longer valid, so it cannot move the dropped card a second time.
     */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static void screen(GameTestHelper helper) {
        MineralVatBlockEntity a = vat(helper, A);
        MineralVatBlockEntity b = vat(helper, B);
        a.setPlacedAt(1);
        b.setPlacedAt(2);
        helper.assertTrue(b.cluster().holder() == a, "the first vat holds the shared slots");
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        BlockPos at = helper.absolutePos(B);
        player.moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
        try (MenuTesting.Session<MineralVatBlockEntity> session = MenuTesting.open(MineralVatMenu.SWITCH.definition,
                player, b)) {
            AbstractContainerMenu menu = session.menu();
            helper.assertTrue(menu.stillValid(player), "the screen is open");
            ItemStack card = UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1);
            menu.getSlot(MineralVatBlockEntity.UPGRADE_FIRST).set(card.copy());
            helper.assertTrue(
                    ItemStack.isSameItemSameComponents(a.slots().stack(MineralVatBlockEntity.UPGRADE_FIRST), card),
                    "the card went into the holder");
            helper.assertValueEqual(ownCards(b), 0, "the member's own slots stay empty");
            session.tick();
            helper.assertValueEqual(session.clientValues().get(MineralVatMenu.SWITCH.clusterSize), 2,
                    "the screen shows the cluster");
            helper.getLevel().destroyBlock(helper.absolutePos(A), true);
            helper.assertFalse(menu.stillValid(player), "the screen over the broken holder's slots closes");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /**
     * A vat placed earlier than the holder joins the cluster and becomes the holder (nothing holds a card, so the first
     * in placement order does): no block broke, yet a screen bound to the old holder's slots closes.
     */
    @SuppressWarnings("removal") // see screen
    private static void screenHolderChanges(GameTestHelper helper) {
        MineralVatBlockEntity a = vat(helper, A);
        MineralVatBlockEntity b = vat(helper, B);
        a.setPlacedAt(2);
        b.setPlacedAt(3);
        helper.assertTrue(b.cluster().holder() == a, "the first placed vat holds the shared slots");
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        BlockPos at = helper.absolutePos(B);
        player.moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
        try (MenuTesting.Session<MineralVatBlockEntity> session = MenuTesting.open(MineralVatMenu.SWITCH.definition,
                player, b)) {
            helper.assertTrue(session.menu().stillValid(player), "the screen is open");
            // Beside B on the far side from A, placed before both.
            MineralVatBlockEntity c = vat(helper, C);
            c.setPlacedAt(1);
            helper.assertTrue(b.cluster().holder() == c, "the earlier vat holds the shared slots now");
            helper.assertValueEqual(b.cluster().size(), 3, "all three in one cluster");
            helper.assertFalse(session.menu().stillValid(player), "the screen over the old holder's slots closes");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /**
     * A tube beside the first vat of a row of three brings all three into the lab, and each rolls; without the middle
     * vat the far one leaves the lab. The bonus is 0 here: at 1 % per vat a roll can come out as an extra one by
     * chance, and the count would flake.
     */
    private static void oneTube(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 2000, 5000);
        MineralVatBlockEntity a = certain(helper, A);
        MineralVatBlockEntity b = certain(helper, B);
        MineralVatBlockEntity c = certain(helper, C);
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertValueEqual(lab(helper).specimenCount(), 3, "vats in the lab");
            for (MineralVatBlockEntity vat : List.of(a, b, c)) {
                helper.assertTrue(vat.lab().isPresent(), "in the lab: " + vat.getBlockPos());
            }
        }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 3L, "each vat rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.count(hub, MaterialContent.PHOSPHORITE.get()), 3,
                            "phosphorite of three vats");
                    helper.getLevel().destroyBlock(helper.absolutePos(B), false);
                }).thenWaitUntil(() -> {
                    helper.assertTrue(c.lab().isEmpty(), "the far vat left the lab");
                    helper.assertTrue(a.lab().isPresent(), "the vat at the tube stays");
                    helper.assertValueEqual(lab(helper).specimenCount(), 1, "vats in the lab");
                }).thenSucceed();
    }

    /** No bonus alone, +5 % for six, +10 % for twelve (the cap at eleven). */
    private static void bonusSize(GameTestHelper helper) {
        MineralVatBlockEntity alone = vat(helper, A);
        helper.assertValueEqual(alone.clusterBonusPercent(), 0, "alone");
        List<MineralVatBlockEntity> six = new ArrayList<>();
        for (int x = 0; x < 6; x++) {
            six.add(vat(helper, new BlockPos(x, 1, 3)));
        }
        assertCluster(helper, 6, six.toArray(MineralVatBlockEntity[]::new));
        for (MineralVatBlockEntity vat : six) {
            helper.assertValueEqual(vat.clusterBonusPercent(), 5, "six vats");
        }
        for (int x = 0; x < 6; x++) {
            vat(helper, new BlockPos(x, 2, 3));
        }
        helper.assertValueEqual(six.get(0).cluster().size(), 12, "twelve vats");
        helper.assertValueEqual(six.get(0).clusterBonusPercent(), 10, "the cap");
        helper.assertValueEqual(MineralCluster.bonusPercent(11, 1, 10), 10, "the cap at eleven");
        helper.succeed();
    }

    /** With the bonus at 100 % per vat, two touching vats each roll twice per cycle. */
    private static void bonusYield(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 2000, 5000);
        MineralVatBlockEntity a = certain(helper, A);
        certain(helper, B);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 2L, "both rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(a.clusterBonusPercent(), 100, "the bonus");
                    helper.assertValueEqual(RollGameTests.count(hub, MaterialContent.PHOSPHORITE.get()), 4,
                            "two rolls of one phosphorite per vat");
                }).thenSucceed();
    }

    /**
     * Saved and loaded again, the cluster has the same holder (though no longer the first placed), which alone keeps
     * the card every member uses.
     */
    private static void saveLoad(GameTestHelper helper) {
        MineralVatBlockEntity a = vat(helper, A);
        MineralVatBlockEntity b = vat(helper, B);
        MineralVatBlockEntity c = vat(helper, C);
        a.setPlacedAt(5);
        b.setPlacedAt(1);
        c.setPlacedAt(3);
        a.sharedSlots().set(MineralVatBlockEntity.UPGRADE_FIRST,
                UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 2));
        helper.assertTrue(a.cluster().holder() == b, "the first placed vat holds the shared slots");
        // Now the last in placement order: the vat that holds the cards stays the holder.
        b.setPlacedAt(9);
        helper.assertTrue(a.cluster().holder() == b, "the holder keeps the slots");
        List<MineralVatBlockEntity> loaded = new ArrayList<>();
        for (MineralVatBlockEntity vat : List.of(a, b, c)) {
            loaded.add(MineralVatGameTests.reload(helper, vat));
        }
        MineralVatBlockEntity[] again = loaded.toArray(MineralVatBlockEntity[]::new);
        assertCluster(helper, 3, again);
        helper.assertTrue(again[0].cluster().holder() == again[1], "the same holder after the load");
        int fast = FarmsServerConfig.upgradesSpeedPercent(2);
        for (MineralVatBlockEntity vat : again) {
            helper.assertValueEqual(vat.speedPercent(), fast, "the speed after the load at " + vat.getBlockPos());
            helper.assertValueEqual(ownCards(vat), vat == again[1] ? 1 : 0, "cards in " + vat.getBlockPos());
        }
        helper.succeed();
    }

    private static void assertCluster(GameTestHelper helper, int size, MineralVatBlockEntity... vats) {
        MineralCluster first = vats[0].cluster();
        for (MineralVatBlockEntity vat : vats) {
            MineralCluster cluster = vat.cluster();
            helper.assertValueEqual(cluster.size(), size, "the cluster of " + vat.getBlockPos());
            helper.assertTrue(cluster == first, "one cluster: " + vat.getBlockPos());
            helper.assertTrue(cluster.members().contains(vat), "a member: " + vat.getBlockPos());
        }
    }

    /** Cards and boosters in the vat's own slots. */
    private static int ownCards(MineralVatBlockEntity vat) {
        int count = 0;
        for (int slot = MineralVatBlockEntity.UPGRADE_FIRST; slot < MineralVatBlockEntity.SIZE; slot++) {
            count += vat.slots().stack(slot).getCount();
        }
        return count;
    }

    private static MineralVatBlockEntity vat(GameTestHelper helper, BlockPos pos) {
        return MineralVatGameTests.mineralVat(helper, pos, MineralBed.PHOSPHORITE);
    }

    /** A vat on the test culture: one phosphorite every roll. */
    private static MineralVatBlockEntity certain(GameTestHelper helper, BlockPos pos) {
        MineralVatBlockEntity vat = vat(helper, pos);
        vat.setSpecimen(SpecimenItem.of(Specimen.fresh(SpecimenKind.MINERAL, CERTAIN)));
        return vat;
    }

    private static MineralVatBlockEntity at(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof MineralVatBlockEntity vat) {
            return vat;
        }
        throw new GameTestAssertException("no mineral vat at " + pos);
    }

    private static LabNetwork lab(GameTestHelper helper) {
        return LabNetwork.at(helper.getLevel(), helper.absolutePos(RollGameTests.TUBE))
                .orElseThrow(() -> new GameTestAssertException("no lab network"));
    }
}
