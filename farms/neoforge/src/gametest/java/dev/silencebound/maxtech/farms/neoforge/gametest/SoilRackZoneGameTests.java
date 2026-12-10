package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.rack.PlotState;
import dev.silencebound.maxtech.farms.rack.PlotStatus;
import dev.silencebound.maxtech.farms.rack.RackEdit;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.rack.RackSync;
import dev.silencebound.maxtech.farms.rack.RackView;
import dev.silencebound.maxtech.farms.rack.RackZones;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilRackControllerBlockEntity;
import dev.silencebound.maxtech.farms.rack.SoilRackMenu;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlockEntity;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/**
 * The soil rack's zones and screen (FM5 item 3c): plots painted into a zone grow its specimen at its rate; a plot's own
 * specimen and rate win over its zone's; clients draw a zone's plant; the screen's edits change many plots at once and
 * refuse stale or bad ones; a 180-plot rack syncs in a small first payload and then only its changes; zones survive a
 * save and a drop; and using a post, a tray or the controller opens the screen on the plot behind it.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class SoilRackZoneGameTests {
    private static final ResourceLocation SMALL = MaxtechFarms.id("empty_7x5x4");
    private static final ResourceLocation LARGE = MaxtechFarms.id("empty_9x7x9");
    private static final BlockPos CONTROLLER = new BlockPos(1, 1, 1);
    /** The first payload of a 180-plot rack stays under this many bytes. */
    private static final int FULL_BUDGET = 2048;
    /** Boost's number on the wire, as the screen sends it. */
    @SuppressWarnings("EnumOrdinal") // the ordinal only travels to a client of the same build
    private static final int BOOST = RateMode.BOOST.ordinal();

    private record Test(Consumer<GameTestHelper> function, ResourceLocation structure, String option, String value) {
        Test(Consumer<GameTestHelper> function, ResourceLocation structure) {
            this(function, structure, "", "");
        }
    }

    private static final Map<String, Test> TESTS = Map.ofEntries(
            Map.entry("soil_rack_zone_assignment", new Test(SoilRackZoneGameTests::assignment, SMALL)),
            Map.entry("soil_rack_zone_exceptions", new Test(SoilRackZoneGameTests::exceptions, SMALL)),
            Map.entry("soil_rack_zone_save_and_drop", new Test(SoilRackZoneGameTests::saveAndDrop, SMALL)),
            Map.entry("soil_rack_menu_bulk_edit", new Test(SoilRackZoneGameTests::bulkEdit, LARGE)),
            Map.entry("soil_rack_menu_sync_180", new Test(SoilRackZoneGameTests::sync180, LARGE)),
            Map.entry("soil_rack_menu_opens_plot", new Test(SoilRackZoneGameTests::opensPlot, SMALL)),
            Map.entry("soil_rack_menu_opens_from_frame", new Test(SoilRackZoneGameTests::opensFromFrame, SMALL)),
            Map.entry("soil_rack_menu_rejects_edits", new Test(SoilRackZoneGameTests::rejectsEdits, SMALL)),
            Map.entry("soil_rack_zone_config_cap",
                    new Test(SoilRackZoneGameTests::configCap, SMALL, "crops.maxZonesPerRack", "2")));

    private SoilRackZoneGameTests() {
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
                    new FarmsConfigEnvironment(name, test.getValue().option(), test.getValue().value()));
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, test.getValue().structure(), 100, 0, true)));
        }
    }

    /**
     * Two of three plots painted into a wheat zone grow wheat at the zone's rate, the third nothing; a new zone
     * specimen changes both, a plot taken out grows nothing again, and a position that is no plot is refused.
     */
    private static void assignment(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, 3);
        int zone = rack.createZone("Wheat field");
        helper.assertTrue(zone != RackZones.NONE, "a zone was made");
        rack.zones().swapSpecimen(zone, specimen(Blocks.WHEAT, SpecimenKind.CROP));
        rack.zones().setRate(zone, RateMode.BOOST);
        SoilTrayBlockEntity first = trayAt(helper, 2);
        SoilTrayBlockEntity second = trayAt(helper, 3);
        SoilTrayBlockEntity third = trayAt(helper, 4);
        helper.assertTrue(rack.assignZone(first.getBlockPos(), zone), "the first plot joined");
        helper.assertTrue(rack.assignZone(second.getBlockPos(), zone), "the second plot joined");
        helper.assertFalse(rack.assignZone(second.getBlockPos(), zone), "joining again changes nothing");
        helper.assertFalse(rack.assignZone(helper.absolutePos(new BlockPos(5, 3, 1)), zone), "no plot there");
        helper.assertFalse(rack.assignZone(third.getBlockPos(), 9), "no zone 9");
        helper.assertValueEqual(rack.zoneAt(first.getBlockPos()), zone, "the first plot's zone");
        helper.assertValueEqual(first.plant(), Blocks.WHEAT, "the first plot grows the zone's wheat");
        helper.assertValueEqual(second.plant(), Blocks.WHEAT, "the second plot grows the zone's wheat");
        helper.assertTrue(first.specimen().isEmpty(), "the tray holds no specimen of its own");
        helper.assertTrue(ResourceLocation.withDefaultNamespace("wheat").equals(first.shownPlant()),
                "clients draw the zone's wheat");
        helper.assertFalse(third.hasPlant(), "the plot in no zone grows nothing");
        helper.assertValueEqual(first.setRate(), RateMode.BOOST, "the zone's rate");
        helper.assertValueEqual(third.setRate(), RateMode.NORMAL, "the rack's rate");
        helper.assertValueEqual(rack.zones().plotCount(zone), 2, "plots in the zone");
        rack.zones().swapSpecimen(zone, specimen(Blocks.CARROTS, SpecimenKind.CROP));
        helper.assertValueEqual(second.plant(), Blocks.CARROTS, "a new zone specimen reaches every plot");
        helper.assertTrue(ResourceLocation.withDefaultNamespace("carrots").equals(second.shownPlant()),
                "and clients draw it");
        helper.assertTrue(rack.unassignZone(second.getBlockPos()), "the second plot left");
        helper.assertFalse(second.hasPlant(), "out of the zone it grows nothing");
        helper.assertTrue(second.shownPlant() == null, "and clients draw nothing");
        helper.assertValueEqual(second.setRate(), RateMode.NORMAL, "and runs at the rack's rate");
        rack.zones().remove(zone);
        helper.assertFalse(first.hasPlant(), "a removed zone's plots grow nothing");
        helper.succeed();
    }

    /**
     * In a wheat zone at Boost, a plot with its own carrot specimen grows carrots and one with its own Auto rate runs
     * Auto; the others follow the zone, and clearing the exceptions brings both back to it.
     */
    private static void exceptions(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, 3);
        int zone = rack.createZone("");
        RackZones.Zone made = rack.zones().zone(zone);
        helper.assertValueEqual(made == null ? "" : made.name(), "Zone " + zone, "the default name");
        rack.zones().swapSpecimen(zone, specimen(Blocks.WHEAT, SpecimenKind.CROP));
        rack.zones().setRate(zone, RateMode.BOOST);
        for (int x = 2; x <= 4; x++) {
            rack.assignZone(trayAt(helper, x).getBlockPos(), zone);
        }
        SoilTrayBlockEntity own = trayAt(helper, 2);
        SoilTrayBlockEntity rated = trayAt(helper, 3);
        SoilTrayBlockEntity plain = trayAt(helper, 4);
        own.setSpecimen(specimen(Blocks.CARROTS, SpecimenKind.CROP));
        rack.zones().setRateOverride(rack.offsetOf(rated.getBlockPos()), RateMode.AUTO);
        helper.assertValueEqual(own.plant(), Blocks.CARROTS, "the plot's own specimen wins");
        helper.assertValueEqual(own.setRate(), RateMode.BOOST, "its rate is still the zone's");
        helper.assertValueEqual(rated.plant(), Blocks.WHEAT, "the rated plot grows the zone's wheat");
        helper.assertValueEqual(rated.setRate(), RateMode.AUTO, "the plot's own rate wins");
        helper.assertValueEqual(plain.plant(), Blocks.WHEAT, "the plain plot follows the zone");
        helper.assertValueEqual(plain.setRate(), RateMode.BOOST, "at the zone's rate");
        int state = stateOf(rack, own);
        helper.assertTrue(PlotState.isException(state) && PlotState.ownSpecimen(state), "the own specimen is marked");
        helper.assertValueEqual(PlotState.ownRate(stateOf(rack, rated)), RateMode.AUTO, "the own rate is marked");
        helper.assertFalse(PlotState.isException(stateOf(rack, plain)), "the plain plot is no exception");
        ItemStack taken = own.take();
        rack.zones().setRateOverride(rack.offsetOf(rated.getBlockPos()), null);
        helper.assertTrue(SpecimenItem.data(taken) != null, "the own specimen came out");
        helper.assertValueEqual(own.plant(), Blocks.WHEAT, "back to the zone's plant");
        helper.assertValueEqual(rated.setRate(), RateMode.BOOST, "back to the zone's rate");
        helper.succeed();
    }

    /**
     * The zones, their specimens, rates and plots and a plot's own rate come back after the controller is saved and
     * loaded, and after it is broken and placed again; a zoned plot keeps its cycle through a load of its tray.
     */
    private static void saveAndDrop(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, 2);
        int zone = rack.createZone("Orchard");
        ItemStack sapling = specimen(Blocks.OAK_SAPLING, SpecimenKind.SAPLING);
        rack.zones().swapSpecimen(zone, sapling);
        rack.zones().setRate(zone, RateMode.AUTO);
        SoilTrayBlockEntity zoned = trayAt(helper, 2);
        SoilTrayBlockEntity rated = trayAt(helper, 3);
        rack.assignZone(zoned.getBlockPos(), zone);
        rack.zones().setRateOverride(rack.offsetOf(rated.getBlockPos()), RateMode.BOOST);
        zoned.setNextRoll(helper.getLevel().getGameTime() + 500);
        long due = zoned.nextRoll();

        SoilRackControllerBlockEntity loaded = reload(helper, rack);
        expectZones(helper, loaded, zone, sapling, "after a load");
        SoilTrayBlockEntity reloadedTray = reloadTray(helper, zoned);
        loaded.rescanNow();
        helper.assertValueEqual(reloadedTray.plant(), Blocks.OAK_SAPLING, "the reloaded tray grows the zone's plant");
        helper.assertValueEqual(reloadedTray.nextRoll(), due, "and keeps its cycle");

        ServerPlayer player = RollGameTests.player(helper);
        helper.setBlock(CONTROLLER.below(), Blocks.STONE);
        helper.getLevel().destroyBlock(helper.absolutePos(CONTROLLER), true);
        AABB around = new AABB(helper.absolutePos(CONTROLLER)).inflate(1.5);
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around);
        helper.assertValueEqual(drops.size(), 1, "one dropped item");
        ItemStack dropped = drops.get(0).getItem().copy();
        drops.get(0).discard();
        helper.assertTrue(trayAt(helper, 2).rack() == null, "no rack without the controller");
        RollGameTests.use(helper, player, dropped, CONTROLLER.below());
        SoilRackControllerBlockEntity placed = SoilRackGameTests.controller(helper, CONTROLLER);
        helper.assertTrue(placed.isFormed(), "the placed controller formed the rack");
        expectZones(helper, placed, zone, sapling, "after a drop");
        helper.succeed();
    }

    /**
     * Edits a client could send that no screen does change nothing: a zone id past the largest, a zone that was never
     * made (assign, rename, rate, removal), a rate number out of range, a plot outside the rack, more indices than the
     * rack has plots, and an edit from a player out of reach. The same plot twice counts once.
     */
    private static void rejectsEdits(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, 3);
        ServerPlayer player = RollGameTests.player(helper);
        SoilRackMenu menu = open(player, rack);
        int revision = rack.shapeRevision();
        int zone = rack.createZone("Field");
        int[] one = {0};
        for (int bad : new int[]{RackZones.MAX_ZONES + 1, 99, -1, zone + 1}) {
            helper.assertFalse(menu.edit(edit(menu, revision, RackEdit.Op.ASSIGN, bad, -1, "", one), player),
                    "assign to zone " + bad);
            helper.assertFalse(menu.edit(edit(menu, revision, RackEdit.Op.RENAME_ZONE, bad, -1, "X", one), player),
                    "rename zone " + bad);
            helper.assertFalse(menu.edit(edit(menu, revision, RackEdit.Op.ZONE_RATE, bad, BOOST, "", one), player),
                    "rate of zone " + bad);
            helper.assertFalse(menu.edit(edit(menu, revision, RackEdit.Op.REMOVE_ZONE, bad, -1, "", one), player),
                    "remove zone " + bad);
        }
        helper.assertValueEqual(rack.zones().plotCount(zone), 0, "no plot joined");
        helper.assertTrue(rack.zones().zone(zone) != null, "the zone is still there");
        helper.assertFalse(menu.edit(edit(menu, revision, RackEdit.Op.PLOT_RATE, 0, 9, "", one), player),
                "rate number 9");
        helper.assertFalse(menu.edit(edit(menu, revision, RackEdit.Op.ASSIGN, zone, -1, "", new int[]{3}), player),
                "plot 3 of 3");
        helper.assertFalse(menu.edit(edit(menu, revision, RackEdit.Op.ASSIGN, zone, -1, "", new int[]{-1}), player),
                "plot -1");
        helper.assertFalse(
                menu.edit(edit(menu, revision, RackEdit.Op.ASSIGN, zone, -1, "", new int[]{0, 1, 2, 0}), player),
                "more indices than plots");
        helper.assertValueEqual(rack.zones().plotCount(zone), 0, "still no plot in the zone");
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.ASSIGN, zone, -1, "", new int[]{0, 0}), player),
                "the same plot twice counts once");
        helper.assertValueEqual(rack.zones().plotCount(zone), 1, "one plot in the zone");
        player.setPos(Vec3.atCenterOf(rack.getBlockPos()).add(40, 0, 0));
        helper.assertFalse(menu.edit(edit(menu, revision, RackEdit.Op.ASSIGN, zone, -1, "", new int[]{1}), player),
                "out of reach");
        helper.assertValueEqual(rack.zones().plotCount(zone), 1, "the far edit changed nothing");
        helper.succeed();
    }

    /**
     * With {@code crops.maxZonesPerRack} at 2 the third zone is refused, from the controller and from the screen's
     * edit; removing one makes room again.
     */
    private static void configCap(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, 3);
        ServerPlayer player = RollGameTests.player(helper);
        SoilRackMenu menu = open(player, rack);
        int revision = rack.shapeRevision();
        int first = rack.createZone("A");
        helper.assertTrue(first != RackZones.NONE && rack.createZone("B") != RackZones.NONE, "two zones fit");
        helper.assertValueEqual(rack.createZone("C"), RackZones.NONE, "a third zone is refused");
        helper.assertFalse(menu.edit(edit(menu, revision, RackEdit.Op.CREATE_ZONE, 0, -1, "D", new int[]{0}), player),
                "the screen cannot make a third zone");
        helper.assertValueEqual(rack.zones().zones().size(), 2, "still two zones");
        helper.assertValueEqual(rack.zones().plotCount(first), 0, "no plot went anywhere");
        rack.zones().remove(first);
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.CREATE_ZONE, 0, -1, "E", new int[]{0}), player),
                "a zone fits after one was removed");
        helper.succeed();
    }

    private static void expectZones(GameTestHelper helper, SoilRackControllerBlockEntity rack, int zone,
            ItemStack sapling, String when) {
        rack.rescanNow();
        RackZones.Zone saved = rack.zones().zone(zone);
        if (saved == null) {
            throw new GameTestAssertException("zone " + zone + " is gone " + when);
        }
        helper.assertValueEqual(saved.name(), "Orchard", "the name " + when);
        helper.assertValueEqual(saved.rate(), RateMode.AUTO, "the rate " + when);
        helper.assertTrue(ItemStack.isSameItemSameComponents(saved.specimen(), sapling), "the specimen " + when);
        SoilTrayBlockEntity zoned = trayAt(helper, 2);
        SoilTrayBlockEntity rated = trayAt(helper, 3);
        helper.assertValueEqual(rack.zoneAt(zoned.getBlockPos()), zone, "the plot's zone " + when);
        helper.assertValueEqual(zoned.plant(), Blocks.OAK_SAPLING, "the zoned plot's plant " + when);
        helper.assertValueEqual(rated.setRate(), RateMode.BOOST, "the plot's own rate " + when);
    }

    /**
     * Through the screen's edits on a 180-plot rack: a new zone with 60 plots, 60 more painted into it, 30 given their
     * own rate, the 30 cleared again with their own specimens going to the player; a zone specimen and a plot's
     * specimen swapped with the cursor without losing or making items; and stale, out-of-range and unresearched edits
     * changing nothing.
     */
    private static void bulkEdit(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = rack180(helper);
        ServerPlayer player = RollGameTests.player(helper);
        SoilRackMenu menu = open(player, rack);
        int revision = rack.shapeRevision();
        helper.assertTrue(
                menu.edit(edit(menu, revision, RackEdit.Op.CREATE_ZONE, 0, -1, "Wheat", range(0, 60)), player),
                "made a zone with 60 plots");
        int zone = rack.zones().zones().get(0).id();
        helper.assertValueEqual(rack.zones().plotCount(zone), 60, "plots in the new zone");
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.ASSIGN, zone, -1, "", range(60, 120)), player),
                "painted 60 more");
        helper.assertValueEqual(rack.zones().plotCount(zone), 120, "plots after painting");
        menu.setCarried(specimen(Blocks.WHEAT, SpecimenKind.CROP).copyWithCount(2));
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.ZONE_SPECIMEN, zone, -1, "", new int[0]), player),
                "the zone took a specimen from the cursor");
        helper.assertValueEqual(menu.getCarried().getCount(), 1, "one specimen left on the cursor");
        List<SoilTrayBlockEntity> plots = rack.plots();
        for (int i = 0; i < 120; i++) {
            helper.assertValueEqual(plots.get(i).plant(), Blocks.WHEAT, "plot " + i + " grows the zone's wheat");
        }
        helper.assertFalse(plots.get(120).hasPlant(), "plot 120 is in no zone");
        int[] rated = range(30, 60);
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.PLOT_RATE, 0, BOOST, "", rated), player),
                "30 plots got their own rate");
        helper.assertValueEqual(plots.get(45).setRate(), RateMode.BOOST, "an own rate");
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.PLOT_SPECIMEN, 0, -1, "", new int[]{40}), player),
                "plot 40 took the cursor's specimen as its own");
        helper.assertTrue(menu.getCarried().isEmpty(), "the cursor is empty");
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.CLEAR, 0, -1, "", rated), player),
                "cleared the 30");
        helper.assertValueEqual(plots.get(45).setRate(), RateMode.NORMAL, "the zone's rate again");
        helper.assertTrue(plots.get(40).specimen().isEmpty(), "plot 40's own specimen came out");
        helper.assertValueEqual(countSpecimens(player), 1, "and went to the player");

        helper.assertFalse(
                menu.edit(edit(menu, revision + 1, RackEdit.Op.ASSIGN, RackZones.NONE, -1, "", range(0, 10)), player),
                "an edit for another shape is refused");
        helper.assertFalse(
                menu.edit(edit(menu, revision, RackEdit.Op.ASSIGN, RackZones.NONE, -1, "", new int[]{0, 999}), player),
                "an index out of range is refused");
        helper.assertValueEqual(rack.zones().plotCount(zone), 120, "refused edits changed nothing");
        helper.assertFalse(menu.edit(edit(menu, revision, RackEdit.Op.ASSIGN, 12, -1, "", range(0, 10)), player),
                "no zone 12");
        helper.assertTrue(
                menu.edit(edit(menu, revision, RackEdit.Op.ASSIGN, RackZones.NONE, -1, "", range(0, 120)), player),
                "erased the zone's plots");
        helper.assertValueEqual(rack.zones().plotCount(zone), 0, "no plots left in the zone");
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.REMOVE_ZONE, zone, -1, "", new int[0]), player),
                "removed the zone");
        helper.assertValueEqual(countSpecimens(player), 2, "its specimen went to the player");
        helper.succeed();
    }

    /**
     * A 180-plot rack: the first sync carries every plot in under {@link #FULL_BUDGET} bytes and reads back to the
     * server's states and plants; with nothing changed nothing is sent; one changed plot sends one entry; a zone
     * painted over 60 plots sends the zone list and those 60; and the shape again only once the rack's plots change.
     */
    private static void sync180(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = rack180(helper);
        helper.assertValueEqual(rack.plots().size(), 180, "plots");
        for (int i = 0; i < 180; i += 3) {
            rack.plots().get(i).setSpecimen(specimen(Blocks.WHEAT, SpecimenKind.CROP));
        }
        ServerPlayer player = RollGameTests.player(helper);
        SoilRackMenu menu = open(player, rack);
        RackView view = new RackView();
        long now = helper.getLevel().getGameTime();

        RackSync full = menu.collectSync(now);
        int size = applied(helper, view, full);
        helper.assertTrue(full != null && full.shape() != null, "the first sync has the shape");
        helper.assertTrue(size < FULL_BUDGET, "the first sync is " + size + " bytes");
        matches(helper, view, rack, "after the first sync");
        helper.assertValueEqual(view.layers(), 3, "layers");
        helper.assertTrue(menu.collectSync(now) == null, "nothing changed in the same tick");
        helper.assertTrue(menu.collectSync(now + SoilRackMenu.CHECK_TICKS) == null, "nothing changed");

        rack.plots().get(100).setSpecimen(specimen(Blocks.CARROTS, SpecimenKind.CROP));
        helper.assertTrue(menu.collectSync(now + SoilRackMenu.CHECK_TICKS + 1) == null, "not before the next check");
        RackSync one = menu.collectSync(now + 2 * SoilRackMenu.CHECK_TICKS);
        int oneSize = applied(helper, view, one);
        helper.assertTrue(one != null && one.shape() == null && one.indices().length == 1, "one plot changed");
        helper.assertTrue(oneSize < 16, "one change is " + oneSize + " bytes");
        matches(helper, view, rack, "after one change");

        int zone = rack.createZone("Field");
        for (int i = 0; i < 60; i++) {
            rack.assignZone(rack.plots().get(i).getBlockPos(), zone);
        }
        RackSync painted = menu.collectSync(now + 2 * SoilRackMenu.CHECK_TICKS + 1);
        int paintedSize = applied(helper, view, painted);
        helper.assertTrue(painted != null && painted.zones() != null && painted.indices().length == 60,
                "a zone change sends at once, with the 60 painted plots");
        helper.assertTrue(paintedSize < 60 * 6 + 64, "60 changes are " + paintedSize + " bytes");
        helper.assertValueEqual(view.zones().size(), 1, "the client's zones");
        helper.assertValueEqual(view.plotsIn(zone), 60, "the client's plots in the zone");
        matches(helper, view, rack, "after painting");

        helper.getLevel().destroyBlock(rack.plots().get(179).getBlockPos(), false);
        RackSync reshaped = menu.collectSync(now + 2 * SoilRackMenu.CHECK_TICKS + 2);
        applied(helper, view, reshaped);
        helper.assertTrue(reshaped != null && reshaped.shape() != null, "a broken tray sends the shape again");
        helper.assertValueEqual(view.size(), 179, "the client's plots");
        helper.assertValueEqual(view.focus(), -1, "the focus only comes with the first shape");
        matches(helper, view, rack, "after a tray broke");
        helper.succeed();
    }

    /**
     * Using a rack block with an empty hand opens the screen on the plot behind it: a tray on itself, from any side;
     * the controller's side on the tray behind it; and the controller's top, with nothing behind it, on the overview.
     */
    private static void opensPlot(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, 3);
        ServerPlayer player = RollGameTests.player(helper);
        player.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 2, 2))));
        expectOpens(helper, player, rack, new BlockPos(4, 1, 1), Direction.UP, 4);
        expectOpens(helper, player, rack, new BlockPos(2, 1, 1), Direction.SOUTH, 2);
        expectOpens(helper, player, rack, new BlockPos(3, 1, 1), Direction.WEST, 3);
        expectOpens(helper, player, rack, CONTROLLER, Direction.WEST, 2);
        expectOpens(helper, player, rack, CONTROLLER, Direction.UP, -1);
        helper.succeed();
    }

    /** A4 on a unit's upper half: using its frame, from the side or the top, opens the plot of its own tray. */
    private static void opensFromFrame(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, 3);
        ServerPlayer player = RollGameTests.player(helper);
        player.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 2, 2))));
        expectOpens(helper, player, rack, new BlockPos(3, 2, 1), Direction.SOUTH, 3);
        expectOpens(helper, player, rack, new BlockPos(4, 2, 1), Direction.UP, 4);
        expectOpens(helper, player, rack, new BlockPos(2, 2, 1), Direction.WEST, 2);
        helper.succeed();
    }

    private static void expectOpens(GameTestHelper helper, ServerPlayer player, SoilRackControllerBlockEntity rack,
            BlockPos clicked, Direction face, int trayX) {
        player.closeContainer();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        BlockPos absolute = helper.absolutePos(clicked);
        player.gameMode.useItemOn(player, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(absolute), face, absolute, false));
        if (!(player.containerMenu instanceof SoilRackMenu menu)) {
            throw new GameTestAssertException("no rack screen opened from " + clicked + " " + face);
        }
        int expected = trayX < 0 ? -1 : rack.plots().indexOf(trayAt(helper, trayX));
        helper.assertValueEqual(menu.focus(), expected, "the plot opened from " + clicked + " " + face);
        helper.assertTrue(menu.controller() == rack, "the rack's controller");
    }

    // ---- helpers

    /** A controller at {@link #CONTROLLER} and {@code trays} trays east of it on one layer. */
    private static SoilRackControllerBlockEntity row(GameTestHelper helper, int trays) {
        helper.setBlock(CONTROLLER, SoilRackContent.CONTROLLER.get());
        for (int x = 2; x < 2 + trays; x++) {
            RackUnits.place(helper, new BlockPos(x, 1, 1));
        }
        SoilRackControllerBlockEntity rack = SoilRackGameTests.controller(helper, CONTROLLER);
        helper.assertTrue(rack.isFormed(), "the row formed");
        return rack;
    }

    private static SoilTrayBlockEntity trayAt(GameTestHelper helper, int x) {
        return SoilRackGameTests.tray(helper, new BlockPos(x, 1, 1));
    }

    /**
     * 180 plots: three layers of 60 trays (x 1 to 8, z 0 to 7, less four in a corner) two blocks apart, and the
     * controller at (0, 1, 0).
     */
    private static SoilRackControllerBlockEntity rack180(GameTestHelper helper) {
        BlockPos controller = new BlockPos(0, 1, 0);
        helper.setBlock(controller, SoilRackContent.CONTROLLER.get());
        for (int layer = 0; layer < 3; layer++) {
            int y = 1 + layer * 2;
            for (int x = 1; x <= 8; x++) {
                for (int z = 0; z <= 7; z++) {
                    if (x == 8 && z >= 4) {
                        continue;
                    }
                    RackUnits.place(helper, new BlockPos(x, y, z));
                }
            }
        }
        SoilRackControllerBlockEntity rack = SoilRackGameTests.controller(helper, controller);
        helper.assertValueEqual(rack.result(), RackScan.Result.FORMED, "formed");
        return rack;
    }

    private static SoilRackMenu open(ServerPlayer player, SoilRackControllerBlockEntity rack) {
        player.setPos(Vec3.atCenterOf(rack.getBlockPos()));
        if (!(SoilRackMenu.provider(rack, null, rack.getBlockPos()).createMenu(1, player.getInventory(),
                player) instanceof SoilRackMenu menu)) {
            throw new GameTestAssertException("no rack menu");
        }
        return menu;
    }

    private static RackEdit edit(SoilRackMenu menu, int revision, RackEdit.Op op, int zone, int value, String text,
            int[] plots) {
        return new RackEdit(menu.containerId, revision, op, zone, value, text, plots);
    }

    private static int[] range(int from, int to) {
        IntArrayList out = new IntArrayList();
        for (int i = from; i < to; i++) {
            out.add(i);
        }
        return out.toIntArray();
    }

    private static int countSpecimens(ServerPlayer player) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.getItem() instanceof SpecimenItem) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static ItemStack specimen(Block plant, SpecimenKind kind) {
        return SpecimenItem.of(Specimen.fresh(kind, BuiltInRegistries.BLOCK.getKey(plant)));
    }

    private static int stateOf(SoilRackControllerBlockEntity rack, SoilTrayBlockEntity tray) {
        long offset = rack.offsetOf(tray.getBlockPos());
        return PlotState.pack(PlotStatus.of(tray), rack.zones().zoneOf(offset), !tray.specimen().isEmpty(),
                rack.zones().rateOverride(offset), tray.isBoosting());
    }

    /** Sends {@code sync} through its codec into {@code view}; returns its size in bytes. */
    private static int applied(GameTestHelper helper, RackView view, @Nullable RackSync sync) {
        if (sync == null) {
            throw new GameTestAssertException("nothing was sent");
        }
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                helper.getLevel().registryAccess());
        RackSync.STREAM_CODEC.encode(buf, sync);
        int size = buf.readableBytes();
        view.apply(RackSync.STREAM_CODEC.decode(buf));
        return size;
    }

    /** The client's view holds every plot's offset, state and plant as the server has them. */
    private static void matches(GameTestHelper helper, RackView view, SoilRackControllerBlockEntity rack, String when) {
        List<SoilTrayBlockEntity> plots = rack.plots();
        helper.assertValueEqual(view.size(), plots.size(), "plots " + when);
        BlockPos base = rack.getBlockPos();
        for (int i = 0; i < plots.size(); i++) {
            SoilTrayBlockEntity tray = plots.get(i);
            BlockPos at = tray.getBlockPos().subtract(base);
            helper.assertTrue(view.x(i) == at.getX() && view.y(i) == at.getY() && view.z(i) == at.getZ(),
                    "plot " + i + "'s place " + when);
            helper.assertValueEqual(view.state(i), stateOf(rack, tray), "plot " + i + "'s state " + when);
            helper.assertValueEqual(view.plant(i), tray.hasPlant() ? tray.plant().asItem() : Items.AIR,
                    "plot " + i + "'s plant " + when);
        }
    }

    private static SoilRackControllerBlockEntity reload(GameTestHelper helper, SoilRackControllerBlockEntity rack) {
        ServerLevel level = helper.getLevel();
        CompoundTag saved = rack.saveWithFullMetadata(level.registryAccess());
        rack.onChunkUnloaded();
        BlockEntity loaded = BlockEntity.loadStatic(rack.getBlockPos(), rack.getBlockState(), saved,
                level.registryAccess());
        if (!(loaded instanceof SoilRackControllerBlockEntity again)) {
            throw new GameTestAssertException("the controller did not load");
        }
        level.setBlockEntity(again);
        again.onLoad();
        return again;
    }

    private static SoilTrayBlockEntity reloadTray(GameTestHelper helper, SoilTrayBlockEntity tray) {
        ServerLevel level = helper.getLevel();
        CompoundTag saved = tray.saveWithFullMetadata(level.registryAccess());
        tray.onChunkUnloaded();
        BlockEntity loaded = BlockEntity.loadStatic(tray.getBlockPos(), tray.getBlockState(), saved,
                level.registryAccess());
        if (!(loaded instanceof SoilTrayBlockEntity again)) {
            throw new GameTestAssertException("the tray did not load");
        }
        level.setBlockEntity(again);
        again.onLoad();
        return again;
    }
}
