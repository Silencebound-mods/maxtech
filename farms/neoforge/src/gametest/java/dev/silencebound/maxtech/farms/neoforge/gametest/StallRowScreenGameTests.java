package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.farms.rack.PlotState;
import dev.silencebound.maxtech.farms.rack.RackEdit;
import dev.silencebound.maxtech.farms.rack.RackScan;
import dev.silencebound.maxtech.farms.rack.RackSync;
import dev.silencebound.maxtech.farms.rack.RackView;
import dev.silencebound.maxtech.farms.rack.RackZones;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.ZoneToolItem;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.stall.StallBlock;
import dev.silencebound.maxtech.farms.stall.StallBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallRowMenu;
import dev.silencebound.maxtech.farms.stall.StallStatus;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/**
 * The stall row's screen (FM6 item 3c): zones and exceptions through the menu's edits, bulk edits and the sync of a
 * full row of 64 stalls, the screen opening from a stall and from the controller, a screen left open on a broken
 * controller handing out nothing, one tool card of a kind through the screen's slots, shift-clicks of empties and
 * cards, the tanks as data slots, and the zone tool painting stalls.
 */
@SuppressWarnings("EnumOrdinal") // rates travel as ordinals in the edits
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class StallRowScreenGameTests {
    private static final ResourceLocation SMALL = MaxtechFarms.id("empty_7x5x4");
    private static final ResourceLocation FULL = MaxtechFarms.id("empty_42x4x27");
    private static final BlockPos CONTROLLER = new BlockPos(3, 1, 1);
    private static final int BOOST = RateMode.BOOST.ordinal();
    private static final int FULL_BUDGET = 1200;
    private static final int SIZE = StallRowControllerBlockEntity.SIZE;

    private record Test(Consumer<GameTestHelper> function, ResourceLocation structure, String options, String values) {
    }

    private static final Map<String, Test> TESTS = Map.ofEntries(
            Map.entry("stall_row_zone_assignment", new Test(StallRowScreenGameTests::assignment, SMALL, "", "")),
            Map.entry("stall_row_zone_exceptions", new Test(StallRowScreenGameTests::exceptions, SMALL, "", "")),
            Map.entry("stall_row_menu_bulk_edit", new Test(StallRowScreenGameTests::bulkEdit, FULL, "", "")),
            Map.entry("stall_row_menu_sync_64", new Test(StallRowScreenGameTests::sync64, FULL, "", "")),
            Map.entry("stall_row_menu_opens", new Test(StallRowScreenGameTests::opens, SMALL, "", "")),
            Map.entry("stall_row_menu_closes_on_break",
                    new Test(StallRowScreenGameTests::closesOnBreak, SMALL, "", "")),
            Map.entry("stall_row_menu_card_per_kind", new Test(StallRowScreenGameTests::cardPerKind, SMALL, "", "")),
            Map.entry("stall_row_menu_shift_click", new Test(StallRowScreenGameTests::shiftClick, SMALL, "", "")),
            Map.entry("stall_row_menu_tank_data",
                    new Test(StallRowScreenGameTests::tankData, SMALL, "animals.rowTankMb", "100000")),
            Map.entry("stall_row_menu_hologram_edit", new Test(StallRowScreenGameTests::hologramEdit, SMALL, "", "")),
            Map.entry("stall_row_tool_paints", new Test(StallRowScreenGameTests::toolPaints, SMALL, "", "")));

    private StallRowScreenGameTests() {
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
                            new TestData<>(environment, test.getValue().structure(), 400, 0, true)));
        }
    }

    /**
     * Zones on a stall row through the screen's edits: a zone made with two stalls holds the animal put into its
     * specimen slot, a stall painted out loses it, a crop specimen is refused, and what the client's view reads back is
     * the server's state with the stall row's statuses.
     */
    private static void assignment(GameTestHelper helper) {
        StallRowControllerBlockEntity row = row(helper, 3);
        ServerPlayer player = RollGameTests.player(helper);
        StallRowMenu menu = open(player, row);
        int revision = row.shapeRevision();
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.CREATE_ZONE, 0, -1, "Cows", range(0, 2)), player),
                "made a zone with two stalls");
        int zone = row.zones().zones().get(0).id();
        helper.assertValueEqual(row.zones().plotCount(zone), 2, "stalls in the zone");

        menu.setCarried(crop());
        helper.assertFalse(menu.edit(edit(menu, revision, RackEdit.Op.ZONE_SPECIMEN, zone, -1, "", new int[0]), player),
                "a crop specimen is refused by a stall zone");
        helper.assertTrue(menu.getCarried().getItem() instanceof SpecimenItem, "and stays on the cursor");
        menu.setCarried(StallRowGameTests.animal(EntityType.COW, null));
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.ZONE_SPECIMEN, zone, -1, "", new int[0]), player),
                "the zone took a cow");
        helper.assertTrue(menu.getCarried().isEmpty(), "from the cursor");
        for (int i = 0; i < 2; i++) {
            helper.assertTrue(EntityType.COW.equals(row.plots().get(i).animalType()),
                    "stall " + i + " keeps the zone's cow");
        }
        helper.assertFalse(row.plots().get(2).hasPlant(), "the third stall is in no zone");

        helper.assertTrue(
                menu.edit(edit(menu, revision, RackEdit.Op.ASSIGN, RackZones.NONE, -1, "", new int[]{1}), player),
                "painted a stall out");
        helper.assertFalse(row.plots().get(1).hasPlant(), "it keeps no animal");
        helper.assertValueEqual(row.zones().plotCount(zone), 1, "one stall left in the zone");

        RackView view = new RackView(StallStatus.values());
        applied(helper, view, menu.collectSync(helper.getLevel().getGameTime()));
        matches(helper, view, row, "after the edits");
        helper.assertValueEqual(view.zones().size(), 1, "the client's zones");
        helper.assertValueEqual(view.plotsIn(zone), 1, "the client's stalls in the zone");
        helper.succeed();
    }

    /**
     * A stall's own animal wins over its zone's and its own rate over the zone's; clearing gives the animal back to the
     * player and the zone's animal returns; the player's animal specimens are all accounted for.
     */
    private static void exceptions(GameTestHelper helper) {
        StallRowControllerBlockEntity row = row(helper, 2);
        ServerPlayer player = RollGameTests.player(helper);
        StallRowMenu menu = open(player, row);
        int revision = row.shapeRevision();
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.CREATE_ZONE, 0, -1, "Cows", range(0, 2)), player),
                "zone made");
        int zone = row.zones().zones().get(0).id();
        menu.setCarried(StallRowGameTests.animal(EntityType.COW, null));
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.ZONE_SPECIMEN, zone, -1, "", new int[0]), player),
                "the zone took a cow");

        menu.setCarried(StallRowGameTests.animal(EntityType.SHEEP, null));
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.PLOT_SPECIMEN, 0, -1, "", new int[]{0}), player),
                "stall 0 took a sheep of its own");
        helper.assertTrue(EntityType.SHEEP.equals(row.plots().get(0).animalType()), "the own animal wins");
        helper.assertTrue(EntityType.COW.equals(row.plots().get(1).animalType()), "the other stall keeps the zone's");
        helper.assertTrue(PlotState.ownSpecimen(stateOf(row, 0)), "it is flagged as an exception");

        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.PLOT_RATE, 0, BOOST, "", new int[]{1}), player),
                "stall 1 took its own rate");
        helper.assertValueEqual(row.plots().get(1).setRate(), RateMode.BOOST, "the own rate wins");
        helper.assertTrue(PlotState.isException(stateOf(row, 1)), "and flags it");

        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.CLEAR, 0, -1, "", range(0, 2)), player),
                "cleared both");
        helper.assertTrue(EntityType.COW.equals(row.plots().get(0).animalType()), "the zone's cow again");
        helper.assertValueEqual(row.plots().get(1).setRate(), RateMode.NORMAL, "the zone's rate again");
        helper.assertValueEqual(countSpecimens(player), 1, "the own sheep went to the player");
        helper.succeed();
    }

    /** 64 stalls: one edit makes a zone with 32, one more paints 32, refused edits change nothing. */
    private static void bulkEdit(GameTestHelper helper) {
        StallRowControllerBlockEntity row = fullRow(helper);
        ServerPlayer player = RollGameTests.player(helper);
        StallRowMenu menu = open(player, row);
        int revision = row.shapeRevision();
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.CREATE_ZONE, 0, -1, "Herd", range(0, 32)), player),
                "a zone with 32 stalls");
        int zone = row.zones().zones().get(0).id();
        helper.assertValueEqual(row.zones().plotCount(zone), 32, "stalls in the new zone");
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.ASSIGN, zone, -1, "", range(32, 64)), player),
                "painted 32 more");
        helper.assertValueEqual(row.zones().plotCount(zone), 64, "stalls after painting");
        menu.setCarried(StallRowGameTests.animal(EntityType.COW, null));
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.ZONE_SPECIMEN, zone, -1, "", new int[0]), player),
                "the zone took a cow");
        for (int i = 0; i < 64; i++) {
            helper.assertTrue(EntityType.COW.equals(row.plots().get(i).animalType()), "stall " + i + " keeps a cow");
        }
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.PLOT_RATE, 0, BOOST, "", range(0, 30)), player),
                "30 stalls got their own rate");
        helper.assertTrue(menu.edit(edit(menu, revision, RackEdit.Op.CLEAR, 0, -1, "", range(0, 30)), player),
                "and lost it");
        helper.assertFalse(
                menu.edit(edit(menu, revision + 1, RackEdit.Op.ASSIGN, RackZones.NONE, -1, "", range(0, 5)), player),
                "an edit for another shape is refused");
        helper.assertFalse(
                menu.edit(edit(menu, revision, RackEdit.Op.ASSIGN, RackZones.NONE, -1, "", new int[]{0, 64}), player),
                "an index out of range is refused");
        helper.assertFalse(menu.edit(edit(menu, revision, RackEdit.Op.ASSIGN, 12, -1, "", range(0, 5)), player),
                "no zone 12");
        helper.assertValueEqual(row.zones().plotCount(zone), 64, "refused edits changed nothing");
        helper.succeed();
    }

    /**
     * The sync of a full row of 64 stalls: the first payload is small and reads back to the server's states and
     * animals, nothing is sent while nothing changes, one changed stall is a few bytes, a zone sends at once.
     */
    private static void sync64(GameTestHelper helper) {
        StallRowControllerBlockEntity row = fullRow(helper);
        for (int i = 0; i < 64; i += 2) {
            row.plots().get(i).setSpecimen(StallRowGameTests.animal(EntityType.SHEEP, null));
        }
        ServerPlayer player = RollGameTests.player(helper);
        StallRowMenu menu = open(player, row);
        RackView view = new RackView(StallStatus.values());
        long now = helper.getLevel().getGameTime();

        RackSync full = menu.collectSync(now);
        int size = applied(helper, view, full);
        helper.assertTrue(full != null && full.shape() != null, "the first sync has the shape");
        helper.assertTrue(size < FULL_BUDGET, "the first sync is " + size + " bytes");
        matches(helper, view, row, "after the first sync");
        helper.assertValueEqual(view.layers(), 1, "layers");
        helper.assertTrue(menu.collectSync(now) == null, "nothing changed in the same tick");
        helper.assertTrue(menu.collectSync(now + StallRowMenu.CHECK_TICKS) == null, "nothing changed");

        row.plots().get(5).setSpecimen(StallRowGameTests.animal(EntityType.COW, null));
        RackSync one = menu.collectSync(now + 2 * StallRowMenu.CHECK_TICKS);
        int oneSize = applied(helper, view, one);
        helper.assertTrue(one != null && one.shape() == null && one.indices().length == 1, "one stall changed");
        helper.assertTrue(oneSize < 16, "one change is " + oneSize + " bytes");
        matches(helper, view, row, "after one change");

        int zone = row.createZone("Herd");
        for (int i = 0; i < 32; i++) {
            row.assignZone(row.plots().get(i).getBlockPos(), zone);
        }
        RackSync painted = menu.collectSync(now + 2 * StallRowMenu.CHECK_TICKS + 1);
        applied(helper, view, painted);
        helper.assertTrue(painted != null && painted.zones() != null && painted.indices().length == 32,
                "a zone change sends at once, with the 32 painted stalls");
        helper.assertValueEqual(view.plotsIn(zone), 32, "the client's stalls in the zone");
        matches(helper, view, row, "after painting");
        helper.succeed();
    }

    /**
     * Using a stall opens the screen on it, from either half; the controller's side opens the stall behind it, its top
     * the overview; a stall in no row shows its status instead.
     */
    private static void opens(GameTestHelper helper) {
        StallRowControllerBlockEntity row = row(helper, 3);
        ServerPlayer player = RollGameTests.player(helper);
        player.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(5, 3, 2))));
        expectOpens(helper, player, row, new BlockPos(5, 1, 1), Direction.UP, 5);
        expectOpens(helper, player, row, new BlockPos(5, 2, 1), Direction.UP, 5);
        expectOpens(helper, player, row, new BlockPos(6, 1, 1), Direction.SOUTH, 6);
        expectOpens(helper, player, row, CONTROLLER, Direction.WEST, 4);
        expectOpens(helper, player, row, CONTROLLER, Direction.UP, -1);
        helper.succeed();
    }

    private static void expectOpens(GameTestHelper helper, ServerPlayer player, StallRowControllerBlockEntity row,
            BlockPos clicked, Direction face, int stallX) {
        player.closeContainer();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        BlockPos absolute = helper.absolutePos(clicked);
        player.gameMode.useItemOn(player, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(absolute), face, absolute, false));
        if (!(player.containerMenu instanceof StallRowMenu menu)) {
            throw new GameTestAssertException("no stall row screen opened from " + clicked + " " + face);
        }
        int expected = stallX < 0
                ? -1
                : row.plots().indexOf(StallRowGameTests.stall(helper, new BlockPos(stallX, 1, 1)));
        helper.assertValueEqual(menu.focus(), expected, "the stall opened from " + clicked + " " + face);
        helper.assertTrue(menu.controller() == row, "the row's controller");
    }

    /**
     * A screen open on a controller that breaks hands out nothing a second time: cards and empties went out with the
     * drop, clicks and shift-clicks on the dead slots move nothing, a shift-clicked card stays with the player, edits
     * are refused, and the dropped controller restores every card and empty exactly once.
     */
    private static void closesOnBreak(GameTestHelper helper) {
        StallRowControllerBlockEntity row = row(helper, 1);
        helper.assertTrue(row.insertToolCard(StallRowGameTests.card(ToolCardItem.Kind.BUCKET)), "a card went in");
        helper.assertValueEqual(row.insertEmpties(new ItemStack(Items.BUCKET, 5)), 5, "buckets went in");
        helper.assertTrue(row.insertCard(UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 1)), "an upgrade went in");
        int zone = row.createZone("Cows");
        ServerPlayer player = RollGameTests.player(helper);
        StallRowMenu menu = open(player, row);
        helper.assertTrue(menu.stillValid(player), "valid while the controller stands");
        helper.setBlock(CONTROLLER.below(), Blocks.STONE);

        helper.getLevel().destroyBlock(row.getBlockPos(), true);
        // Read after the break, so a stale revision alone can't be what refuses the edits below.
        int revision = row.shapeRevision();
        helper.assertFalse(menu.stillValid(player), "invalid once the controller is gone");
        for (int slot : new int[]{0, StallRowControllerBlockEntity.CARD_FIRST,
                StallRowControllerBlockEntity.INPUT_FIRST}) {
            menu.clicked(slot, 0, ClickType.PICKUP, player);
            menu.clicked(slot, 0, ClickType.QUICK_MOVE, player);
        }
        helper.assertTrue(menu.getCarried().isEmpty(), "nothing on the cursor from the removed controller");
        helper.assertTrue(player.getInventory().isEmpty(), "nothing in the inventory from it");

        ItemStack second = StallRowGameTests.card(ToolCardItem.Kind.SHEARS);
        player.getInventory().setItem(0, second.copy());
        menu.clicked(SIZE + 27, 0, ClickType.QUICK_MOVE, player);
        helper.assertTrue(ItemStack.isSameItemSameComponents(player.getInventory().getItem(0), second),
                "a shift-clicked card stays with the player");
        player.getInventory().setItem(0, new ItemStack(Items.BUCKET, 3));
        menu.clicked(SIZE + 27, 0, ClickType.QUICK_MOVE, player);
        helper.assertValueEqual(player.getInventory().getItem(0).getCount(), 3, "shift-clicked empties stay");
        player.getInventory().setItem(0, ItemStack.EMPTY);

        menu.setCarried(StallRowGameTests.animal(EntityType.COW, null));
        helper.assertFalse(menu.edit(edit(menu, revision, RackEdit.Op.ZONE_SPECIMEN, zone, -1, "", new int[0]), player),
                "a zone specimen edit is refused");
        helper.assertTrue(menu.getCarried().getItem() instanceof SpecimenItem, "the cursor is as it was");

        ItemStack drop = ItemStack.EMPTY;
        int dropped = 0;
        for (ItemEntity entity : helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(CONTROLLER)).inflate(3))) {
            if (entity.getItem().is(StallContent.CONTROLLER_ITEM.get())) {
                dropped++;
                drop = entity.getItem().copy();
                entity.discard();
            }
        }
        helper.assertValueEqual(dropped, 1, "the controller dropped once");
        helper.setBlock(CONTROLLER.below(), Blocks.STONE);
        player.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 2))));
        RollGameTests.use(helper, player, drop, CONTROLLER.below());
        StallRowControllerBlockEntity placed = StallRowGameTests.controller(helper, CONTROLLER);
        helper.assertValueEqual(placed.available(Items.BUCKET), 5, "the buckets are back once");
        helper.assertTrue(
                placed.slots().stack(StallRowControllerBlockEntity.CARD_FIRST).getItem() instanceof ToolCardItem,
                "the tool card is back");
        helper.assertTrue(placed.slots().stack(0).getItem() instanceof VatUpgradeItem, "the upgrade is back");
        helper.succeed();
    }

    /**
     * The tool card slots take one card of each kind through the screen: a second card of a kind is refused, another
     * kind goes in, a card swaps with one of its own kind, and the slots refuse other items.
     */
    private static void cardPerKind(GameTestHelper helper) {
        StallRowControllerBlockEntity row = row(helper, 1);
        ServerPlayer player = RollGameTests.player(helper);
        StallRowMenu menu = open(player, row);
        int first = StallRowControllerBlockEntity.CARD_FIRST;
        menu.setCarried(StallRowGameTests.card(ToolCardItem.Kind.BUCKET));
        menu.clicked(first, 0, ClickType.PICKUP, player);
        helper.assertTrue(row.slots().stack(first).getItem() instanceof ToolCardItem, "a bucket card went in");
        helper.assertTrue(menu.getCarried().isEmpty(), "from the cursor");

        menu.setCarried(StallRowGameTests.card(ToolCardItem.Kind.BUCKET));
        menu.clicked(first + 1, 0, ClickType.PICKUP, player);
        helper.assertTrue(row.slots().stack(first + 1).isEmpty(), "a second bucket card is refused");
        helper.assertFalse(menu.getCarried().isEmpty(), "and stays on the cursor");

        menu.setCarried(StallRowGameTests.card(ToolCardItem.Kind.SHEARS));
        menu.clicked(first + 1, 0, ClickType.PICKUP, player);
        helper.assertTrue(row.slots().stack(first + 1).getItem() instanceof ToolCardItem, "a shears card goes in");

        menu.setCarried(StallRowGameTests.card(ToolCardItem.Kind.BUCKET));
        menu.clicked(first, 0, ClickType.PICKUP, player);
        helper.assertTrue(menu.getCarried().getItem() instanceof ToolCardItem, "the swapped card is on the cursor");
        helper.assertTrue(row.slots().stack(first).getItem() instanceof ToolCardItem, "the new card is in the slot");

        menu.setCarried(new ItemStack(Items.BUCKET));
        menu.clicked(first + 2, 0, ClickType.PICKUP, player);
        helper.assertTrue(row.slots().stack(first + 2).isEmpty(), "a bucket is no tool card");
        menu.setCarried(UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1));
        menu.clicked(first + 2, 0, ClickType.PICKUP, player);
        helper.assertTrue(row.slots().stack(first + 2).isEmpty(), "an upgrade is no tool card");
        menu.setCarried(new ItemStack(Items.DIAMOND));
        menu.clicked(StallRowControllerBlockEntity.INPUT_FIRST, 0, ClickType.PICKUP, player);
        helper.assertTrue(row.slots().stack(StallRowControllerBlockEntity.INPUT_FIRST).isEmpty(),
                "a diamond is no empty container");
        helper.succeed();
    }

    /**
     * Shift-clicking empties and cards from the inventory: empties merge into the inputs and fill them in order, the
     * rest stays; a second card of a kind stays; upgrades go to the upgrade slots; taking from the slots gives
     * everything back. Nothing is made or lost.
     */
    private static void shiftClick(GameTestHelper helper) {
        StallRowControllerBlockEntity row = row(helper, 1);
        ServerPlayer player = RollGameTests.player(helper);
        StallRowMenu menu = open(player, row);
        int inputs = StallRowControllerBlockEntity.INPUT_FIRST;
        helper.assertValueEqual(row.insertEmpties(new ItemStack(Items.BUCKET, 10)), 10, "ten buckets in the row");
        player.getInventory().setItem(0, new ItemStack(Items.BUCKET, 10));
        menu.clicked(SIZE + 27, 0, ClickType.QUICK_MOVE, player);
        helper.assertTrue(player.getInventory().getItem(0).isEmpty(), "the buckets left the inventory");
        helper.assertValueEqual(row.slots().stack(inputs).getCount(), 16, "the first stack was topped up");
        helper.assertValueEqual(row.slots().stack(inputs + 1).getCount(), 4, "the rest went to the next slot");
        helper.assertValueEqual(row.available(Items.BUCKET), 20, "buckets in the row");

        player.getInventory().setItem(1, new ItemStack(Items.GLASS_BOTTLE, 64));
        player.getInventory().setItem(2, new ItemStack(Items.BOWL, 64));
        player.getInventory().setItem(3, new ItemStack(Items.BUCKET, 16));
        player.getInventory().setItem(4, new ItemStack(Items.BUCKET, 16));
        for (int i = 1; i <= 4; i++) {
            menu.clicked(SIZE + 27 + i, 0, ClickType.QUICK_MOVE, player);
        }
        int left = 0;
        for (int i = 1; i <= 4; i++) {
            left += player.getInventory().getItem(i).getCount();
        }
        int inRow = row.available(Items.BUCKET) + row.available(Items.GLASS_BOTTLE) + row.available(Items.BOWL);
        helper.assertValueEqual(inRow + left, 20 + 64 + 64 + 32, "empties are all accounted for");
        helper.assertTrue(left > 0, "what did not fit stays with the player");

        player.getInventory().clearContent();
        player.getInventory().setItem(0, StallRowGameTests.card(ToolCardItem.Kind.BUCKET));
        player.getInventory().setItem(1, StallRowGameTests.card(ToolCardItem.Kind.BUCKET));
        player.getInventory().setItem(2, StallRowGameTests.card(ToolCardItem.Kind.SHEARS));
        player.getInventory().setItem(3, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 1));
        for (int i = 0; i <= 3; i++) {
            menu.clicked(SIZE + 27 + i, 0, ClickType.QUICK_MOVE, player);
        }
        helper.assertTrue(player.getInventory().getItem(0).isEmpty(), "the first bucket card went in");
        helper.assertFalse(player.getInventory().getItem(1).isEmpty(), "the second bucket card stayed");
        helper.assertTrue(player.getInventory().getItem(2).isEmpty(), "the shears card went in");
        helper.assertTrue(player.getInventory().getItem(3).isEmpty(), "the upgrade went in");
        helper.assertTrue(row.slots().stack(0).getItem() instanceof VatUpgradeItem, "in the upgrade slot");
        helper.assertTrue(row.slots().stack(StallRowControllerBlockEntity.CARD_FIRST).getItem() instanceof ToolCardItem,
                "and the cards in the card slots");

        player.getInventory().clearContent();
        int before = row.available(Items.BUCKET);
        menu.clicked(inputs, 0, ClickType.QUICK_MOVE, player);
        helper.assertValueEqual(row.available(Items.BUCKET) + countOf(player, Items.BUCKET), before,
                "taking a stack out loses nothing");
        helper.assertTrue(row.slots().stack(inputs).isEmpty(), "the slot is empty");
        menu.clicked(StallRowControllerBlockEntity.CARD_FIRST, 0, ClickType.QUICK_MOVE, player);
        helper.assertTrue(row.slots().stack(StallRowControllerBlockEntity.CARD_FIRST).isEmpty(), "the card came out");
        helper.succeed();
    }

    /** The tanks as data slots: fluid, an amount over 16 bits, the capacity and the overflow read back whole. */
    private static void tankData(GameTestHelper helper) {
        StallRowControllerBlockEntity row = row(helper, 1);
        ServerPlayer player = RollGameTests.player(helper);
        StallRowMenu menu = open(player, row);
        FluidKey milk = FluidKey.of(NeoForgeMod.MILK.get());
        helper.assertValueEqual(row.tank(0).insert(milk, 70_000, false), 70_000L, "70000 mB went in");
        row.fluidOverflow().add(new FluidStack(Fluids.WATER, 123));
        helper.assertValueEqual(menu.tankAmount(0), 70_000L, "the amount over 16 bits");
        helper.assertTrue(menu.tankFluid(0).filter(milk::equals).isPresent(), "the fluid");
        helper.assertTrue(menu.tankFluid(1).isEmpty(), "the other tank is empty");
        helper.assertValueEqual(menu.tankCapacity(), 100_000L, "the capacity");
        helper.assertValueEqual(menu.overflowAmount(), 123L, "the overflow");
        helper.succeed();
    }

    /**
     * The Hologram tab's edit sets the row's settings and shows in the menu's data; a value out of range is refused.
     */
    private static void hologramEdit(GameTestHelper helper) {
        StallRowControllerBlockEntity row = row(helper, 1);
        ServerPlayer player = RollGameTests.player(helper);
        StallRowMenu menu = open(player, row);
        int revision = row.shapeRevision();
        MachineDisplay off = row.display().withHologram(!row.display().hologram()).withSide(PanelSide.values()[1]);
        helper.assertTrue(
                menu.edit(edit(menu, revision, RackEdit.Op.DISPLAY, 0, StallRowMenu.packDisplay(off), "", new int[0]),
                        player),
                "the settings changed");
        helper.assertValueEqual(row.display().hologram(), off.hologram(), "shown or not");
        helper.assertValueEqual(row.display().side(), off.side(), "the side");
        helper.assertValueEqual(menu.display().side(), off.side(), "the menu's data follows");
        helper.assertFalse(menu.edit(edit(menu, revision, RackEdit.Op.DISPLAY, 0, 99, "", new int[0]), player),
                "a value out of range is refused");
        helper.succeed();
    }

    /**
     * The zone tool bound to a stall row paints a stall into the zone and, used again, out of it; either half of a
     * stall is its plot; a stall outside the row is refused.
     */
    private static void toolPaints(GameTestHelper helper) {
        StallRowControllerBlockEntity row = row(helper, 3);
        int zone = row.createZone("Cows");
        ServerPlayer player = RollGameTests.player(helper);
        player.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(5, 3, 2))));
        ItemStack tool = new ItemStack(SoilRackContent.ZONE_TOOL.get());
        ZoneToolItem.bind(player, tool, row);
        helper.assertValueEqual(Objects.requireNonNull(ZoneToolItem.binding(tool)).zone(), zone,
                "bound on the first zone");
        BlockPos stall = helper.absolutePos(new BlockPos(5, 1, 1));
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, stall, new ZoneToolItem.Sweep()),
                ZoneToolItem.Result.PAINTED, "a click paints");
        helper.assertValueEqual(row.zoneAt(stall), zone, "the stall is in the zone");
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, stall, new ZoneToolItem.Sweep()),
                ZoneToolItem.Result.ERASED, "a second click erases");
        helper.assertValueEqual(row.zoneAt(stall), RackZones.NONE, "the stall is out of the zone");

        BlockPos roof = stall.above();
        helper.assertTrue(((StallBlock) StallContent.STALL.get()).plotPosOf(helper.getLevel().getBlockState(roof), roof)
                .equals(stall), "the roof is the stall's plot");
        ZoneToolItem.Sweep sweep = new ZoneToolItem.Sweep();
        ZoneToolItem.touch(player, tool, stall, sweep);
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, helper.absolutePos(new BlockPos(6, 1, 1)), sweep),
                ZoneToolItem.Result.PAINTED, "a sweep paints the next stall as the first decided");
        helper.assertValueEqual(row.zoneAt(helper.absolutePos(new BlockPos(6, 1, 1))), zone, "in the zone");
        helper.assertValueEqual(
                ZoneToolItem.touch(player, tool, helper.absolutePos(new BlockPos(1, 1, 1)), new ZoneToolItem.Sweep()),
                ZoneToolItem.Result.OTHER_RACK, "a block outside the row is refused");
        helper.succeed();
    }

    // ---- helpers

    /** A controller at {@link #CONTROLLER} and {@code stalls} stalls east of it on one layer. */
    private static StallRowControllerBlockEntity row(GameTestHelper helper, int stalls) {
        helper.setBlock(CONTROLLER, StallContent.CONTROLLER.get());
        for (int x = 4; x < 4 + stalls; x++) {
            StallRowGameTests.place(helper, new BlockPos(x, 1, 1));
        }
        StallRowControllerBlockEntity row = StallRowGameTests.controller(helper, CONTROLLER);
        helper.assertValueEqual(row.result(), RackScan.Result.FORMED, "the row formed");
        return row;
    }

    /** 64 stalls in two rows of 32 across an aisle, the controller at the end of the first. */
    private static StallRowControllerBlockEntity fullRow(GameTestHelper helper) {
        BlockPos controller = new BlockPos(2, 1, 0);
        helper.setBlock(controller, StallContent.CONTROLLER.get());
        for (int x = 0; x < 32; x++) {
            StallRowGameTests.place(helper, new BlockPos(3 + x, 1, 0));
            StallRowGameTests.place(helper, new BlockPos(3 + x, 1, 2));
        }
        StallRowControllerBlockEntity row = StallRowGameTests.controller(helper, controller);
        helper.assertValueEqual(row.plots().size(), 64, "stalls");
        return row;
    }

    private static StallRowMenu open(ServerPlayer player, StallRowControllerBlockEntity row) {
        player.setPos(Vec3.atCenterOf(row.getBlockPos()));
        if (!(StallRowMenu.provider(row, null, row.getBlockPos()).createMenu(1, player.getInventory(),
                player) instanceof StallRowMenu menu)) {
            throw new GameTestAssertException("no stall row menu");
        }
        return menu;
    }

    private static RackEdit edit(StallRowMenu menu, int revision, RackEdit.Op op, int zone, int value, String text,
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

    private static ItemStack crop() {
        return SpecimenItem.of(Specimen.fresh(SpecimenKind.CROP, BuiltInRegistries.BLOCK.getKey(Blocks.WHEAT)));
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

    private static int countOf(ServerPlayer player, net.minecraft.world.item.Item item) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(item)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static int stateOf(StallRowControllerBlockEntity row, int index) {
        return PlotState.of(row, row.plots().get(index), StallStatus.of(row.plots().get(index)));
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

    /** The client's view holds every stall's offset, state and animal as the server has them. */
    private static void matches(GameTestHelper helper, RackView view, StallRowControllerBlockEntity row, String when) {
        List<StallBlockEntity> plots = row.plots();
        helper.assertValueEqual(view.size(), plots.size(), "stalls " + when);
        BlockPos base = row.getBlockPos();
        for (int i = 0; i < plots.size(); i++) {
            StallBlockEntity stall = plots.get(i);
            BlockPos at = stall.getBlockPos().subtract(base);
            helper.assertTrue(view.x(i) == at.getX() && view.y(i) == at.getY() && view.z(i) == at.getZ(),
                    "stall " + i + "'s place " + when);
            helper.assertValueEqual(view.state(i), stateOf(row, i), "stall " + i + "'s state " + when);
            EntityType<?> type = stall.hasPlant() ? stall.animalType() : null;
            helper.assertValueEqual(view.plantId(i), type == null ? 0 : BuiltInRegistries.ENTITY_TYPE.getId(type) + 1,
                    "stall " + i + "'s animal " + when);
            helper.assertTrue(view.status(i) == StallStatus.of(stall), "stall " + i + "'s status " + when);
        }
    }
}
