package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.machine.HologramMode;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.mineral.MineralCultures;
import dev.silencebound.maxtech.farms.mineral.MineralPanel;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.mineral.MineralVatStatus;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * The mineral vat (FM4 item 8): a full cycle per bed's culture puts its outputs into the hub at its price; a full
 * output pauses it; a medium below the culture's tier idles it with a status line and pays nothing; a save mid-cycle
 * keeps the cycle; the block drops with its specimen, cards and settings and gives them back when placed; and the
 * vanilla material mode gives the stand-ins of turned-off outputs (from the test pack's culture
 * {@code maxtech_farms:test_certain}, whose every output always drops).
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class MineralVatGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final BlockPos VAT = RollGameTests.VAT;
    private static final BlockPos VAT_2 = RollGameTests.VAT_2;
    /** The test pack's culture: one phosphorite, two raw zinc, one nitrate dust and one biomass every roll. */
    private static final ResourceLocation CERTAIN = MaxtechFarms.id("test_certain");
    private static final int QUIET = 60;
    private static final String SUCCEED = "success.curve;success.maxPercent";
    private static final String SUCCEED_VALUES = "1=100;100";

    private record Test(Consumer<GameTestHelper> function, String options, String values) {
    }

    private static final Map<String, Test> TESTS = Map.ofEntries(
            Map.entry("mineral_vat_cycle_phosphorite",
                    new Test(helper -> fullCycle(helper, MineralBed.PHOSPHORITE), SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_cycle_cinderite",
                    new Test(helper -> fullCycle(helper, MineralBed.CINDERITE), SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_cycle_void_salt",
                    new Test(helper -> fullCycle(helper, MineralBed.VOID_SALT), SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_full_output_pauses",
                    new Test(MineralVatGameTests::fullOutputPauses, SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_medium_too_low",
                    new Test(MineralVatGameTests::mediumTooLow, SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_save_mid_cycle",
                    new Test(MineralVatGameTests::saveMidCycle, SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_shows_mineral",
                    new Test(MineralVatGameTests::showsMineral, SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_display_sync", new Test(MineralVatGameTests::displaySync, SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_panel_sent_on_change",
                    new Test(MineralVatGameTests::panelSentOnChange, SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_drop_keeps_contents",
                    new Test(MineralVatGameTests::dropKeepsContents, SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_certain_full", new Test(MineralVatGameTests::certainFull, SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_filter_discards",
                    new Test(MineralVatGameTests::filterDiscards, SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_creative_break",
                    new Test(MineralVatGameTests::creativeBreak, SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_batch_card", new Test(MineralVatGameTests::batchCard, SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_speed_card", new Test(MineralVatGameTests::speedCard, SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_boost", new Test(MineralVatGameTests::boost, SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_reload_wakes_lab",
                    new Test(MineralVatGameTests::reloadWakesLab, SUCCEED, SUCCEED_VALUES)),
            Map.entry("mineral_vat_vanilla_stand_ins", new Test(MineralVatGameTests::vanillaStandIns,
                    SUCCEED + ";materials.mode", SUCCEED_VALUES + ";vanilla")));

    private MineralVatGameTests() {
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
                            new TestData<>(environment, STRUCTURE, 3 * cycle() + 200, 0, true)));
        }
    }

    /**
     * One cycle of {@code bed}'s culture in its medium: after one cycle, not before, the hub holds 1 or 2 of the main
     * output, at most one of the rare one and nothing else, and the cycle cost exactly the configured nutrient and MU.
     */
    private static void fullCycle(GameTestHelper helper, MineralBed bed) {
        LabHubBlockEntity hub = lab(helper, mediumOf(bed), 1000, 5000);
        mineralVat(helper, VAT, bed);
        Item main = switch (bed) {
            case PHOSPHORITE -> MaterialContent.PHOSPHORITE.get();
            case CINDERITE -> MaterialContent.RAW_CINDERITE.get();
            case VOID_SALT -> MaterialContent.VOID_SALT.get();
        };
        Item rare = switch (bed) {
            case PHOSPHORITE -> MaterialContent.RAW_ZINC.get();
            case CINDERITE -> BioForgeContent.NITRATE_DUST.get();
            case VOID_SALT -> MaterialContent.RAW_VITRIUM.get();
        };
        long[] first = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> first[0] = hub.nextRoll()).thenExecuteAfter(cycle() / 2, () -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "rolls before the cycle ends");
                    helper.assertValueEqual(RollGameTests.count(hub, main), 0, "output before the cycle ends");
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    int mains = RollGameTests.count(hub, main);
                    int rares = RollGameTests.count(hub, rare);
                    helper.assertTrue(mains >= 1 && mains <= 2, "1 or 2 of the main output, got " + mains);
                    helper.assertTrue(rares <= 1, "at most one rare output, got " + rares);
                    helper.assertValueEqual(outputTotal(hub), mains + rares, "nothing else in the output");
                    helper.assertTrue(helper.getLevel().getGameTime() >= first[0], "rolled at the cycle's end");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - FarmsServerConfig.mineralsNutrientPerCycle(), "nutrient left");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - FarmsServerConfig.mineralsMuPerCycle(),
                            "MU left");
                    helper.assertValueEqual(MineralVatStatus.of(vat(helper, VAT)), MineralVatStatus.RUNNING,
                            "the status");
                }).thenSucceed();
    }

    /**
     * A full output pauses the lab: no cycle is paid and the lab does not run; taking stone out wakes it and the vat
     * rolls at once.
     */
    private static void fullOutputPauses(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, MediumTier.BASIC, 1000, 5000);
        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
            hub.storage().slots().set(slot, new ItemStack(Items.STONE, 64));
        }
        MineralVatBlockEntity vat = mineralVat(helper, VAT, MineralBed.PHOSPHORITE);
        long[] runs = new long[1];
        helper.startSequence()
                .thenWaitUntil(
                        () -> helper.assertTrue(RollGameTests.rolls(helper).isPaused(), "a full output pauses the lab"))
                .thenExecute(() -> runs[0] = RollGameTests.rolls(helper).runs()).thenIdle(QUIET).thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).runs(), runs[0], "runs while paused");
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "cycles while paused");
                    helper.assertValueEqual(hub.storage().tank().amount(), 1000L, "nutrient while paused");
                    helper.assertValueEqual(hub.energy().stored(), 5000L, "MU while paused");
                    helper.assertValueEqual(MineralVatStatus.of(vat), MineralVatStatus.PAUSED, "the status");
                    try (Transaction transaction = Transaction.openRoot()) {
                        // Phosphorite and zinc: two stacks need two free slots.
                        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.OUTPUT_FIRST + 2; slot++) {
                            hub.storage().itemHandler().extract(slot, ItemResource.of(Items.STONE), 64, transaction);
                        }
                        transaction.commit();
                    }
                }).thenExecuteAfter(2, () -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "rolled once room opened");
                    helper.assertTrue(RollGameTests.count(hub, MaterialContent.PHOSPHORITE.get()) >= 1,
                            "phosphorite in the freed slot");
                }).thenSucceed();
    }

    /**
     * A cinderite culture in basic medium and a void salt culture in enriched medium idle: they say which medium they
     * need, pay nothing and roll nothing over two cycles; once the hub holds enriched medium the cinderite culture
     * rolls, the void salt one still waits.
     */
    private static void mediumTooLow(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, MediumTier.BASIC, 1000, 5000);
        MineralVatBlockEntity cinderite = mineralVat(helper, VAT, MineralBed.CINDERITE);
        MineralVatBlockEntity voidSalt = mineralVat(helper, VAT_2, MineralBed.VOID_SALT);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "cycles started"))
                .thenIdle(2 * cycle() + 5).thenExecute(() -> {
                    helper.assertValueEqual(MineralVatStatus.of(cinderite), MineralVatStatus.NEEDS_ENRICHED,
                            "cinderite in basic medium");
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "cycles paid");
                    helper.assertValueEqual(hub.storage().tank().amount(), 1000L, "nutrient");
                    helper.assertValueEqual(hub.energy().stored(), 5000L, "MU");
                    helper.assertValueEqual(outputTotal(hub), 0, "output");
                    fill(hub, MediumTier.ENRICHED, 1000);
                    helper.assertValueEqual(MineralVatStatus.of(voidSalt), MineralVatStatus.NEEDS_ADVANCED,
                            "void salt in enriched medium");
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L,
                        "the cinderite culture rolled in enriched medium"))
                .thenExecute(() -> {
                    helper.assertTrue(RollGameTests.count(hub, MaterialContent.RAW_CINDERITE.get()) >= 1,
                            "raw cinderite");
                    helper.assertValueEqual(RollGameTests.count(hub, MaterialContent.VOID_SALT.get()), 0,
                            "void salt in enriched medium");
                }).thenSucceed();
    }

    /** A vat saved mid-cycle and loaded again rolls at the saved time, not a full cycle after the load. */
    private static void saveMidCycle(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, MediumTier.BASIC, 1000, 5000);
        mineralVat(helper, VAT, MineralBed.PHOSPHORITE);
        long[] due = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "a cycle started"))
                .thenExecuteAfter(cycle() / 2, () -> {
                    MineralVatBlockEntity vat = vat(helper, VAT);
                    due[0] = vat.nextRoll();
                    helper.assertTrue(due[0] > helper.getLevel().getGameTime(), "mid-cycle");
                    MineralVatBlockEntity loaded = reload(helper, vat);
                    helper.assertValueEqual(loaded.nextRoll(), due[0], "next roll after the load");
                    helper.assertValueEqual(loaded.placedAt(), vat.placedAt(), "place in the lab's order");
                    helper.assertFalse(loaded.specimen().isEmpty(), "the specimen after the load");
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L,
                        "rolled after the load"))
                .thenExecute(() -> {
                    long now = helper.getLevel().getGameTime();
                    helper.assertTrue(now >= due[0] && now <= due[0] + 5,
                            "rolled at the saved time " + due[0] + ", now " + now);
                    int phosphorite = RollGameTests.count(hub, MaterialContent.PHOSPHORITE.get());
                    helper.assertTrue(phosphorite >= 1 && phosphorite <= 2,
                            "one roll's phosphorite, got " + phosphorite);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "exactly one roll");
                    LabNetwork network = LabNetwork.at(helper.getLevel(), helper.absolutePos(RollGameTests.TUBE))
                            .orElseThrow();
                    helper.assertValueEqual(network.specimenCount(), 1, "one specimen block in the lab");
                }).thenSucceed();
    }

    /** Clients are told the specimen's mineral (the renderer draws it), and nothing of the vat's state. */
    private static void showsMineral(GameTestHelper helper) {
        MineralVatBlockEntity vat = mineralVat(helper, VAT, MineralBed.CINDERITE);
        CompoundTag tag = vat.getUpdateTag(helper.getLevel().registryAccess());
        helper.assertValueEqual(tag.getString("shown"), BedContent.specimen(MineralBed.CINDERITE).id().toString(),
                "the mineral sent");
        helper.assertValueEqual(tag.size(), 2, "keys sent: the mineral and the panel");
        MineralVatBlockEntity client = mineralVat(helper, VAT_2, MineralBed.PHOSPHORITE);
        client.handleUpdateTag(tag, helper.getLevel().registryAccess());
        helper.assertValueEqual(client.shownMineral().orElse(null), BedContent.specimen(MineralBed.CINDERITE).id(),
                "the mineral a client draws");
        vat.setSpecimen(ItemStack.EMPTY);
        helper.assertTrue(vat.getUpdateTag(helper.getLevel().registryAccess()).isEmpty(), "nothing for an empty vat");
        helper.succeed();
    }

    /** The packet a server sends for a display change, applied the way a client does, shows the new display. */
    private static void displaySync(GameTestHelper helper) {
        MineralVatBlockEntity vat = mineralVat(helper, VAT, MineralBed.CINDERITE);
        MineralVatBlockEntity client = mineralVat(helper, VAT_2, MineralBed.PHOSPHORITE);
        MachineDisplay shown = new MachineDisplay(true, HologramMode.ALWAYS, PanelSide.LEFT, false);
        vat.setDisplay(shown);
        applyPacket(helper, vat, client);
        helper.assertValueEqual(client.display(), shown, "the display a client holds");
        vat.setDisplay(MachineDisplay.DEFAULT);
        vat.setSpecimen(ItemStack.EMPTY);
        applyPacket(helper, vat, client);
        helper.assertValueEqual(client.display(), MachineDisplay.DEFAULT, "an empty update resets the display");
        helper.succeed();
    }

    private static void applyPacket(GameTestHelper helper, MineralVatBlockEntity from, MineralVatBlockEntity to) {
        ClientboundBlockEntityDataPacket packet = (ClientboundBlockEntityDataPacket) from.getUpdatePacket();
        helper.assertTrue(packet != null, "the vat sends a packet");
        to.onDataPacket(new Connection(PacketFlow.CLIENTBOUND), java.util.Objects.requireNonNull(packet),
                helper.getLevel().registryAccess());
    }

    /**
     * A culturing vat sends its hologram panel in the update tag, and a client block entity holds it: the mineral, the
     * status, the cycle, the rolls an hour and the phase of the next roll. Two rolls later nothing more was sent; a
     * speed card sends the shorter cycle.
     */
    private static void panelSentOnChange(GameTestHelper helper) {
        lab(helper, MediumTier.BASIC, 100_000, 100_000);
        MineralVatBlockEntity vat = mineralVat(helper, VAT, MineralBed.PHOSPHORITE);
        int[] sent = new int[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    MineralPanel panel = clientPanel(helper, vat);
                    helper.assertValueEqual(panel.mineral(), BedContent.specimen(MineralBed.PHOSPHORITE).id(),
                            "the mineral");
                    helper.assertValueEqual(panel.status(), MineralVatStatus.RUNNING, "running");
                    helper.assertValueEqual(panel.cycleTicks(), cycle(), "the cycle");
                    helper.assertValueEqual(panel.chancePercent(), 100, "the chance");
                    helper.assertTrue(panel.rollsPerHour() > 0, "rolls an hour");
                    helper.assertValueEqual(panel.phase(), Math.floorMod(vat.nextRoll(), (long) cycle()), "the phase");
                    sent[0] = vat.updatesSent();
                }).thenWaitUntil(() -> helper.assertTrue(RollGameTests.rolls(helper).rolled() >= 2, "two rolls"))
                .thenExecute(() -> {
                    helper.assertValueEqual(vat.updatesSent(), sent[0], "nothing sent from cycle to cycle");
                    vat.slots().set(MineralVatBlockEntity.UPGRADE_FIRST,
                            UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 2));
                }).thenWaitUntil(() -> helper.assertTrue(vat.updatesSent() > sent[0], "the change was sent"))
                .thenExecute(() -> helper.assertValueEqual(clientPanel(helper, vat).cycleTicks(),
                        cycle() * 100 / FarmsServerConfig.upgradesSpeedPercent(2), "the shorter cycle"))
                .thenSucceed();
    }

    /** The panel a client holds after reading {@code vat}'s update tag. */
    private static MineralPanel clientPanel(GameTestHelper helper, MineralVatBlockEntity vat) {
        CompoundTag tag = vat.getUpdateTag(helper.getLevel().registryAccess());
        helper.assertTrue(tag.contains("panel"), "the update tag carries the panel");
        MineralVatBlockEntity client = new MineralVatBlockEntity(BlockPos.ZERO,
                MineralVatContent.MINERAL_VAT.get().defaultBlockState());
        client.handleUpdateTag(tag, helper.getLevel().registryAccess());
        MineralPanel panel = client.shownPanel();
        helper.assertTrue(panel != null, "the client holds the panel");
        return java.util.Objects.requireNonNull(panel);
    }

    /**
     * A broken vat drops one item and nothing loose; placed again by a player it has the same specimen, card, filter
     * and rate, a fresh cycle and the new placer as owner.
     */
    private static void dropKeepsContents(GameTestHelper helper) {
        MineralVatBlockEntity vat = mineralVat(helper, VAT, MineralBed.CINDERITE);
        ItemStack specimen = vat.specimen().copy();
        ItemStack card = UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1);
        vat.slots().set(MineralVatBlockEntity.UPGRADE_FIRST, card.copy());
        SlotFilter<ItemKey> filter = GelVat.NO_FILTER.withKey(0, ItemKey.of(Items.DIAMOND));
        vat.setFilter(filter);
        vat.setChosenRate(RateMode.BOOST);
        vat.setNextRoll(helper.getLevel().getGameTime() + 100);
        helper.getLevel().destroyBlock(helper.absolutePos(VAT), true);
        AABB around = new AABB(helper.absolutePos(VAT)).inflate(3);
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around);
        helper.assertValueEqual(drops.size(), 1, "dropped item entities");
        ItemStack dropped = drops.get(0).getItem().copy();
        helper.assertTrue(dropped.is(MineralVatContent.MINERAL_VAT_ITEM.get()), "the vat dropped itself");
        drops.get(0).discard();
        ServerPlayer player = RollGameTests.player(helper);
        // Placed on a block below its old place.
        helper.setBlock(VAT.below(), Blocks.STONE);
        RollGameTests.use(helper, player, dropped, VAT.below());
        MineralVatBlockEntity placed = vat(helper, VAT);
        helper.assertTrue(ItemStack.isSameItemSameComponents(placed.specimen(), specimen), "the specimen");
        helper.assertTrue(
                ItemStack.isSameItemSameComponents(placed.slots().stack(MineralVatBlockEntity.UPGRADE_FIRST), card),
                "the card");
        helper.assertValueEqual(placed.filter(), filter, "the filter");
        helper.assertValueEqual(placed.chosenRate(), RateMode.BOOST, "the rate");
        helper.assertValueEqual(placed.nextRoll(), -1L, "a fresh cycle");
        helper.assertValueEqual(placed.ownerRecord().owner(), player.getUUID(), "the placer owns it");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "the item was used up");
        helper.assertValueEqual(helper.getLevel().getEntitiesOfClass(ItemEntity.class, around).size(), 0,
                "loose items");
        helper.succeed();
    }

    /**
     * In vanilla mode the test culture gives bone meal for phosphorite, copper ingots for raw zinc and gunpowder for
     * nitrate dust (their materials' stand-ins) and biomass as it is (not turned off).
     */
    private static void vanillaStandIns(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, MediumTier.BASIC, 1000, 5000);
        MineralVatBlockEntity vat = mineralVat(helper, VAT, MineralBed.PHOSPHORITE);
        vat.setSpecimen(SpecimenItem.of(Specimen.fresh(SpecimenKind.MINERAL, CERTAIN)));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.count(hub, Items.BONE_MEAL), 1, "bone meal for phosphorite");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.COPPER_INGOT), 2, "copper for raw zinc");
                    helper.assertValueEqual(RollGameTests.count(hub, BioForgeContent.BIOMASS.get()), 1, "biomass");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.GUNPOWDER), 1, "gunpowder for nitrate");
                    helper.assertValueEqual(outputTotal(hub), 5, "nothing else, no nitrate");
                }).thenSucceed();
    }

    /** A mineral vat on the test culture in full mode: every output arrives, the rare one too. */
    private static void certainFull(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, MediumTier.BASIC, 1000, 5000);
        certainVat(helper, VAT);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.count(hub, MaterialContent.PHOSPHORITE.get()), 1,
                            "phosphorite");
                    helper.assertValueEqual(RollGameTests.count(hub, MaterialContent.RAW_ZINC.get()), 2, "raw zinc");
                    helper.assertValueEqual(RollGameTests.count(hub, BioForgeContent.NITRATE_DUST.get()), 1,
                            "nitrate dust");
                    helper.assertValueEqual(RollGameTests.count(hub, BioForgeContent.BIOMASS.get()), 1, "biomass");
                    helper.assertValueEqual(outputTotal(hub), 5, "nothing else");
                }).thenSucceed();
    }

    /** A deny filter on phosphorite: the lab gets the other outputs and counts the phosphorite as discarded. */
    private static void filterDiscards(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, MediumTier.BASIC, 1000, 5000);
        MineralVatBlockEntity vat = certainVat(helper, VAT);
        vat.setFilter(GelVat.NO_FILTER.withKey(0, ItemKey.of(MaterialContent.PHOSPHORITE.get())));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.count(hub, MaterialContent.PHOSPHORITE.get()), 0,
                            "filtered phosphorite");
                    helper.assertValueEqual(RollGameTests.count(hub, MaterialContent.RAW_ZINC.get()), 2, "raw zinc");
                    helper.assertValueEqual(outputTotal(hub), 4, "the other outputs");
                    helper.assertValueEqual(RollGameTests.rolls(helper).discarded(), 1L, "discarded");
                }).thenSucceed();
    }

    /** A creative player breaking a vat that holds something gets one dropped vat with its contents (no loot table). */
    private static void creativeBreak(GameTestHelper helper) {
        MineralVatBlockEntity vat = mineralVat(helper, VAT, MineralBed.CINDERITE);
        ItemStack specimen = vat.specimen().copy();
        ServerPlayer player = RollGameTests.player(helper);
        player.setGameMode(GameType.CREATIVE);
        player.gameMode.destroyBlock(helper.absolutePos(VAT));
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.assertBlockNotPresent(MineralVatContent.MINERAL_VAT.get(), VAT);
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(VAT)).inflate(3));
        helper.assertValueEqual(drops.size(), 1, "dropped item entities");
        ItemStack dropped = drops.get(0).getItem().copy();
        helper.assertTrue(dropped.is(MineralVatContent.MINERAL_VAT_ITEM.get()), "the vat dropped itself");
        helper.assertTrue(dropped.has(DataComponents.BLOCK_ENTITY_DATA), "with its contents");
        drops.get(0).discard();
        ServerPlayer survival = RollGameTests.player(helper);
        helper.setBlock(VAT.below(), Blocks.STONE);
        RollGameTests.use(helper, survival, dropped, VAT.below());
        helper.assertTrue(ItemStack.isSameItemSameComponents(vat(helper, VAT).specimen(), specimen), "the specimen");
        helper.succeed();
    }

    /** Batch card III rolls the table eight times and pays eight times the nutrient and MU. */
    private static void batchCard(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, MediumTier.BASIC, 2000, 5000);
        MineralVatBlockEntity vat = mineralVat(helper, VAT, MineralBed.PHOSPHORITE);
        vat.slots().set(MineralVatBlockEntity.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 3));
        int kills = FarmsServerConfig.upgradesBatchKills(3);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(kills, 8, "kills of batch III");
                    int phosphorite = RollGameTests.count(hub, MaterialContent.PHOSPHORITE.get());
                    helper.assertTrue(phosphorite >= kills && phosphorite <= 2 * kills,
                            "eight rolls of 1 or 2, got " + phosphorite);
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            2000 - kills * FarmsServerConfig.mineralsNutrientPerCycle(), "nutrient for eight rolls");
                    helper.assertValueEqual(hub.energy().stored(),
                            5000 - kills * FarmsServerConfig.mineralsMuPerCycle(), "MU for eight rolls");
                }).thenSucceed();
    }

    /** Speed card II cycles at 250 % of the normal rate for the price of one normal cycle. */
    private static void speedCard(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, MediumTier.BASIC, 1000, 5000);
        MineralVatBlockEntity vat = mineralVat(helper, VAT, MineralBed.PHOSPHORITE);
        vat.slots().set(MineralVatBlockEntity.UPGRADE_FIRST + 2,
                UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 2));
        int fast = cycle() * 100 / FarmsServerConfig.upgradesSpeedPercent(2);
        long[] start = new long[2];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    start[0] = helper.getLevel().getGameTime();
                    start[1] = vat.nextRoll();
                    helper.assertTrue(fast < cycle(), "a shorter cycle");
                    helper.assertTrue(start[1] - start[0] <= fast, "a fast cycle: " + (start[1] - start[0]));
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(vat.nextRoll(), start[1] + fast, "the next fast cycle");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - FarmsServerConfig.mineralsNutrientPerCycle(), "nutrient of one cycle");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - FarmsServerConfig.mineralsMuPerCycle(),
                            "MU of one cycle");
                }).thenSucceed();
    }

    /** Boost shortens the cycle and costs more nutrient, the normal MU. */
    private static void boost(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, MediumTier.BASIC, 1000, 5000);
        MineralVatBlockEntity vat = mineralVat(helper, VAT, MineralBed.PHOSPHORITE);
        vat.setChosenRate(RateMode.BOOST);
        int boosted = cycle() * 100 / FarmsServerConfig.ratesBoostSpeedPercent();
        long nutrient = FarmsServerConfig.mineralsNutrientPerCycle() * FarmsServerConfig.ratesBoostNutrientPercent()
                / 100;
        long[] start = new long[2];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    start[0] = helper.getLevel().getGameTime();
                    start[1] = vat.nextRoll();
                    helper.assertTrue(vat.isBoosting(), "boosting");
                    helper.assertTrue(boosted < cycle(), "a shorter cycle");
                    helper.assertTrue(start[1] - start[0] <= boosted, "a boosted cycle: " + (start[1] - start[0]));
                }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(vat.nextRoll(), start[1] + boosted, "the next boosted cycle");
                    helper.assertValueEqual(hub.storage().tank().amount(), 1000 - nutrient, "boosted nutrient");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - FarmsServerConfig.mineralsMuPerCycle(),
                            "MU as for a normal cycle");
                }).thenSucceed();
    }

    /**
     * A vat whose specimen has no culture sleeps; a datapack load that adds the culture wakes the lab and the vat
     * rolls. The loaded cultures are put back after.
     */
    private static void reloadWakesLab(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, MediumTier.BASIC, 1000, 5000);
        ResourceLocation specimen = MaxtechFarms.id("wake_test");
        MineralVatBlockEntity vat = mineralVat(helper, VAT, MineralBed.PHOSPHORITE);
        vat.setSpecimen(SpecimenItem.of(Specimen.fresh(SpecimenKind.MINERAL, specimen)));
        Map<ResourceLocation, JsonElement> original = loadedFiles(helper);
        Map<ResourceLocation, JsonElement> with = new HashMap<>(original);
        with.put(MaxtechFarms.id("wake_test"), JsonParser.parseString("{\"specimen\": \"" + specimen
                + "\", \"medium\": \"basic\", \"outputs\": [{\"item\": \"maxtech_farms:phosphorite\"}]}"));
        helper.startSequence().thenIdle(QUIET).thenExecute(() -> {
            helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "no culture, no cycle");
            helper.assertValueEqual(vat.nextRoll(), -1L, "no cycle started");
            MineralCultures.load(with);
        }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "rolled after load"))
                .thenExecute(() -> {
                    MineralCultures.load(original);
                    helper.assertTrue(RollGameTests.count(hub, MaterialContent.PHOSPHORITE.get()) >= 1, "phosphorite");
                }).thenSucceed();
    }

    /** The culture files of the server's datapacks, by id as the loader sees them. */
    private static Map<ResourceLocation, JsonElement> loadedFiles(GameTestHelper helper) {
        Map<ResourceLocation, JsonElement> files = new HashMap<>();
        String prefix = MineralCultures.DIRECTORY + "/";
        helper.getLevel().getServer().getResourceManager()
                .listResources(MineralCultures.DIRECTORY, id -> id.getPath().endsWith(".json"))
                .forEach((id, resource) -> {
                    String path = id.getPath();
                    ResourceLocation key = id
                            .withPath(path.substring(prefix.length(), path.length() - ".json".length()));
                    try (BufferedReader reader = resource.openAsReader()) {
                        files.put(key, JsonParser.parseReader(reader));
                    } catch (IOException e) {
                        throw new GameTestAssertException("cannot read " + id);
                    }
                });
        return files;
    }

    /** A mineral vat at {@code pos} on the test culture. */
    private static MineralVatBlockEntity certainVat(GameTestHelper helper, BlockPos pos) {
        MineralVatBlockEntity vat = mineralVat(helper, pos, MineralBed.PHOSPHORITE);
        vat.setSpecimen(SpecimenItem.of(Specimen.fresh(SpecimenKind.MINERAL, CERTAIN)));
        return vat;
    }

    static int cycle() {
        return FarmsServerConfig.mineralsCycleTicks();
    }

    /** A lab ({@link RollGameTests#lab}) whose hub holds {@code nutrient} mB of {@code tier} medium. */
    static LabHubBlockEntity lab(GameTestHelper helper, MediumTier tier, long nutrient, long mu) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, nutrient, mu);
        fill(hub, tier, nutrient);
        return hub;
    }

    private static void fill(LabHubBlockEntity hub, MediumTier tier, long nutrient) {
        hub.storage().tank().set(FluidKey.of(NutrientFluids.of(tier).source().get()), nutrient);
    }

    private static MediumTier mediumOf(MineralBed bed) {
        return switch (bed) {
            case PHOSPHORITE -> MediumTier.BASIC;
            case CINDERITE -> MediumTier.ENRICHED;
            case VOID_SALT -> MediumTier.ADVANCED;
        };
    }

    /** A mineral vat at {@code pos} holding a fresh specimen of {@code bed}'s living specimen. */
    static MineralVatBlockEntity mineralVat(GameTestHelper helper, BlockPos pos, MineralBed bed) {
        helper.setBlock(pos, MineralVatContent.MINERAL_VAT.get());
        MineralVatBlockEntity vat = vat(helper, pos);
        vat.setSpecimen(SpecimenItem.of(Specimen.fresh(SpecimenKind.MINERAL, BedContent.specimen(bed).id())));
        return vat;
    }

    static MineralVatBlockEntity vat(GameTestHelper helper, BlockPos pos) {
        return GameTestHelpers.getBlockEntity(helper, pos, MineralVatBlockEntity.class);
    }

    /** Saves the vat and loads it again as its chunk would; returns the new block entity. */
    static MineralVatBlockEntity reload(GameTestHelper helper, MineralVatBlockEntity vat) {
        ServerLevel level = helper.getLevel();
        CompoundTag saved = vat.saveWithFullMetadata(level.registryAccess());
        vat.onChunkUnloaded();
        BlockEntity loaded = BlockEntity.loadStatic(vat.getBlockPos(), vat.getBlockState(), saved,
                level.registryAccess());
        if (!(loaded instanceof MineralVatBlockEntity again)) {
            throw new GameTestAssertException("the vat did not load");
        }
        level.setBlockEntity(again);
        again.onLoad();
        return again;
    }

    /** Items in the hub's output slots and roll overflow. */
    static int outputTotal(LabHubBlockEntity hub) {
        int total = 0;
        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
            total += hub.storage().slots().stack(slot).getCount();
        }
        for (ItemStack stack : hub.storage().rollOverflow()) {
            total += stack.getCount();
        }
        return total;
    }
}
