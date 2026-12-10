package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.machine.HologramMode;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.farms.rack.RackEdit;
import dev.silencebound.maxtech.farms.rack.RackLook;
import dev.silencebound.maxtech.farms.rack.RackSync;
import dev.silencebound.maxtech.farms.rack.RackZones;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilRackControllerBlockEntity;
import dev.silencebound.maxtech.farms.rack.SoilRackMenu;
import dev.silencebound.maxtech.farms.rack.ZoneToolBinding;
import dev.silencebound.maxtech.farms.rack.ZoneToolItem;
import dev.silencebound.maxtech.farms.rack.ZoneToolItem.Result;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The soil rack's zone tool and its screen's loose ends (FM5 item 3d): painting plots through the tool, with the sweep,
 * the eraser and the refusals; the Hologram tab's edit; a menu that sends nothing before the client asks, sends only
 * the plot delta for an assignment and closes safely when its controller breaks.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class SoilRackToolGameTests {
    private static final ResourceLocation SMALL = MaxtechFarms.id("empty_7x5x4");
    private static final ResourceLocation LARGE = MaxtechFarms.id("empty_9x7x9");
    private static final BlockPos CONTROLLER = new BlockPos(1, 1, 1);
    private static final BlockPos OTHER_CONTROLLER = new BlockPos(1, 1, 7);

    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.of("soil_rack_tool_paints",
            SoilRackToolGameTests::paints, "soil_rack_tool_refuses", SoilRackToolGameTests::refuses,
            "soil_rack_tool_in_hand", SoilRackToolGameTests::inHand, "soil_rack_menu_hologram_edit",
            SoilRackToolGameTests::hologramEdit, "soil_rack_menu_closes_on_break", SoilRackToolGameTests::closesOnBreak,
            "soil_rack_menu_silent_before_request", SoilRackToolGameTests::silentBeforeRequest,
            "soil_rack_menu_plot_delta", SoilRackToolGameTests::plotDelta, "soil_rack_tool_forgets_sweep",
            SoilRackToolGameTests::forgetsSweep, "soil_rack_tool_sweeps_frame", SoilRackToolGameTests::sweepsFrame);

    private SoilRackToolGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            Consumer<GameTestHelper> function = test.getValue();
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), () -> function);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        for (String name : TESTS.keySet()) {
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(name),
                    new FarmsConfigEnvironment(name, "", ""));
            ResourceLocation structure = name.equals("soil_rack_tool_refuses") ? LARGE : SMALL;
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, structure, 100, 0, true)));
        }
    }

    /**
     * A tool bound to a rack paints a tray into the zone and, used again, out of it; a sweep paints or erases as its
     * first tray decided and touches each tray once; the eraser takes plots out; the rack's plots are the only ones
     * that change.
     */
    private static void paints(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, CONTROLLER, 4);
        int wheat = rack.createZone("Wheat");
        int carrots = rack.createZone("Carrots");
        ServerPlayer player = near(helper, new BlockPos(3, 1, 1));
        ItemStack tool = new ItemStack(SoilRackContent.ZONE_TOOL.get());
        ZoneToolItem.bind(player, tool, rack);
        helper.assertValueEqual(zoneOf(tool), wheat, "bound on the first zone");
        BlockPos[] tray = new BlockPos[4];
        for (int i = 0; i < 4; i++) {
            tray[i] = helper.absolutePos(new BlockPos(2 + i, 1, 1));
        }

        helper.assertValueEqual(ZoneToolItem.touch(player, tool, tray[0], new ZoneToolItem.Sweep()), Result.PAINTED,
                "a click paints");
        helper.assertValueEqual(rack.zoneAt(tray[0]), wheat, "the plot is in the zone");
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, tray[0], new ZoneToolItem.Sweep()), Result.ERASED,
                "a second click takes it out");
        helper.assertValueEqual(rack.zoneAt(tray[0]), RackZones.NONE, "the plot is in no zone");

        rack.assignZone(tray[2], wheat);
        ZoneToolItem.Sweep paint = new ZoneToolItem.Sweep();
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, tray[0], paint), Result.PAINTED, "the sweep starts");
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, tray[0], paint), Result.UNCHANGED, "each plot once");
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, tray[1], paint), Result.PAINTED, "and goes on");
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, tray[2], paint), Result.UNCHANGED,
                "a plot in the zone stays in it");
        helper.assertValueEqual(rack.zones().plotCount(wheat), 3, "three plots in the zone");

        ZoneToolItem.Sweep erase = new ZoneToolItem.Sweep();
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, tray[2], erase), Result.ERASED,
                "a sweep that starts on a plot in the zone erases");
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, tray[3], erase), Result.UNCHANGED,
                "and does not paint the next");
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, tray[1], erase), Result.ERASED, "but erases the next");
        helper.assertValueEqual(rack.zoneAt(tray[3]), RackZones.NONE, "the fourth plot stayed out");
        helper.assertValueEqual(rack.zones().plotCount(wheat), 1, "one plot left in the zone");

        ZoneToolItem.cycle(player, tool);
        helper.assertValueEqual(zoneOf(tool), carrots, "the next zone");
        ZoneToolItem.cycle(player, tool);
        helper.assertValueEqual(zoneOf(tool), RackZones.NONE, "the eraser after the last");
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, tray[0], new ZoneToolItem.Sweep()), Result.ERASED,
                "the eraser takes a plot out");
        ZoneToolItem.cycle(player, tool);
        helper.assertValueEqual(zoneOf(tool), wheat, "and round to the first zone again");
        helper.succeed();
    }

    /**
     * A plot of another rack, a tool of another dimension, a zone that was removed, a plot out of reach and an unbound
     * tool all change nothing.
     */
    private static void refuses(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, CONTROLLER, 2);
        SoilRackControllerBlockEntity other = row(helper, OTHER_CONTROLLER, 2);
        int zone = rack.createZone("Wheat");
        int otherZone = other.createZone("Elsewhere");
        ServerPlayer player = near(helper, new BlockPos(3, 1, 4));
        ItemStack tool = new ItemStack(SoilRackContent.ZONE_TOOL.get());
        BlockPos mine = helper.absolutePos(new BlockPos(2, 1, 1));
        BlockPos theirs = helper.absolutePos(new BlockPos(2, 1, 7));

        helper.assertValueEqual(ZoneToolItem.touch(player, tool, mine, new ZoneToolItem.Sweep()), Result.UNBOUND,
                "an unbound tool");
        ZoneToolItem.bind(player, tool, rack);
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, theirs, new ZoneToolItem.Sweep()), Result.OTHER_RACK,
                "a plot of another rack");
        helper.assertValueEqual(other.zoneAt(theirs), RackZones.NONE, "the other rack's plot is in no zone");
        helper.assertValueEqual(rack.zoneAt(theirs), RackZones.NONE, "nor does this rack know it");
        helper.assertValueEqual(other.zones().plotCount(otherZone), 0, "the other rack's zone is empty");
        helper.assertValueEqual(rack.zones().plotCount(zone), 0, "this rack's zone is empty");
        helper.assertValueEqual(
                ZoneToolItem.touch(player, tool, helper.absolutePos(new BlockPos(5, 1, 3)), new ZoneToolItem.Sweep()),
                Result.OTHER_RACK, "a position that is no plot");

        player.setPos(Vec3.atCenterOf(mine).add(40, 0, 0));
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, mine, new ZoneToolItem.Sweep()), Result.TOO_FAR,
                "a plot out of reach");
        helper.assertValueEqual(rack.zones().plotCount(zone), 0, "nothing changed out of reach");
        player.setPos(Vec3.atCenterOf(mine).add(0, 2, 0));

        ItemStack nether = new ItemStack(SoilRackContent.ZONE_TOOL.get());
        nether.set(SoilRackContent.ZONE_TOOL_BINDING.get(),
                new ZoneToolBinding(Level.NETHER, rack.getBlockPos(), zone, "Wheat"));
        helper.assertValueEqual(ZoneToolItem.touch(player, nether, mine, new ZoneToolItem.Sweep()), Result.LOST,
                "a rack in another dimension");

        helper.assertValueEqual(ZoneToolItem.touch(player, tool, mine, new ZoneToolItem.Sweep()), Result.PAINTED,
                "the bound rack's own plot");
        rack.zones().remove(zone);
        helper.assertValueEqual(ZoneToolItem.touch(player, tool, mine, new ZoneToolItem.Sweep()), Result.NO_ZONE,
                "a zone that was removed");
        helper.succeed();
    }

    /**
     * Through the item itself: use on the crosshair's tray paints it, a held use that moves on to the next tray sweeps
     * it in, and sneak-use steps the zone.
     */
    private static void inHand(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, CONTROLLER, 3);
        int zone = rack.createZone("Wheat");
        ServerPlayer player = RollGameTests.player(helper);
        ItemStack tool = new ItemStack(SoilRackContent.ZONE_TOOL.get());
        ZoneToolItem.bind(player, tool, rack);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        BlockPos first = helper.absolutePos(new BlockPos(2, 1, 1));
        BlockPos second = helper.absolutePos(new BlockPos(3, 1, 1));
        lookDownAt(player, first);
        tool.getItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertValueEqual(rack.zoneAt(first), zone, "use on the tray the crosshair is on paints it");
        helper.assertTrue(player.isUsingItem(), "the use is held");
        lookDownAt(player, second);
        tool.getItem().onUseTick(helper.getLevel(), player, tool, 100);
        helper.assertValueEqual(rack.zoneAt(second), zone, "holding on to the next tray sweeps it in");
        tool.getItem().releaseUsing(tool, helper.getLevel(), player, 100);
        player.stopUsingItem();

        player.setShiftKeyDown(true);
        tool.getItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertValueEqual(zoneOf(tool), RackZones.NONE, "sneak-use steps to the eraser");
        helper.succeed();
    }

    private static void hologramEdit(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, CONTROLLER, 1);
        ServerPlayer player = RollGameTests.player(helper);
        SoilRackMenu menu = open(player, rack);
        helper.assertValueEqual(rack.display(), RackLook.DEFAULT_DISPLAY, "a new rack's settings");
        MachineDisplay wanted = new MachineDisplay(true, HologramMode.LOOKED_AT, PanelSide.BACK, true);
        helper.assertTrue(menu.edit(display(menu, rack, SoilRackMenu.packDisplay(wanted)), player),
                "the edit was applied");
        helper.assertValueEqual(rack.display(), wanted, "the rack's settings");
        helper.assertValueEqual(menu.display(), wanted, "the menu's data slot");
        helper.assertFalse(menu.edit(display(menu, rack, SoilRackMenu.packDisplay(wanted)), player),
                "the same settings change nothing");
        helper.assertFalse(menu.edit(display(menu, rack, 99), player), "a number out of range is refused");
        helper.assertFalse(menu.edit(display(menu, rack, -1), player), "a negative number is refused");
        helper.assertValueEqual(rack.display(), wanted, "refused edits changed nothing");
        player.setPos(Vec3.atCenterOf(rack.getBlockPos()).add(40, 0, 0));
        helper.assertFalse(menu.edit(display(menu, rack, 0), player), "out of reach is refused");
        helper.succeed();
    }

    /**
     * Breaking the controller while its screen is open: the menu is no longer valid, and the card in its slot is not
     * there for the player to take as well as in the dropped controller; shift-clicking a card in, and the zone and
     * plot specimen edits, are refused too. Placing the drop again shows the card exactly once.
     */
    private static void closesOnBreak(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, CONTROLLER, 1);
        int zone = rack.createZone("Wheat");
        ItemStack card = UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 1);
        helper.assertTrue(rack.insertCard(card), "the card went in");
        ServerPlayer player = RollGameTests.player(helper);
        SoilRackMenu menu = open(player, rack);
        helper.assertTrue(menu.stillValid(player), "valid while the controller stands");
        helper.setBlock(CONTROLLER.below(), Blocks.STONE);

        helper.getLevel().destroyBlock(rack.getBlockPos(), true);
        // Read after the break, so a stale revision alone can't be what refuses the edits below.
        int revision = rack.shapeRevision();
        helper.assertFalse(menu.stillValid(player), "invalid once the controller is gone");
        menu.clicked(0, 0, ClickType.PICKUP, player);
        menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
        helper.assertTrue(menu.getCarried().isEmpty(), "nothing on the cursor from the removed controller");
        helper.assertTrue(player.getInventory().isEmpty(), "nothing in the inventory from it");

        ItemStack second = UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 1);
        player.getInventory().setItem(0, second.copy());
        menu.clicked(SoilRackControllerBlockEntity.UPGRADES + 27, 0, ClickType.QUICK_MOVE, player);
        helper.assertTrue(ItemStack.isSameItemSameComponents(player.getInventory().getItem(0), second),
                "a shift-clicked card stays with the player");

        ItemStack specimen = SpecimenItem
                .of(Specimen.fresh(SpecimenKind.CROP, BuiltInRegistries.BLOCK.getKey(Blocks.WHEAT)));
        menu.setCarried(specimen.copy());
        helper.assertFalse(
                menu.edit(new RackEdit(menu.containerId, revision, RackEdit.Op.ZONE_SPECIMEN, zone, 0, "", new int[0]),
                        player),
                "a zone specimen edit is refused");
        helper.assertFalse(menu.edit(new RackEdit(menu.containerId, revision, RackEdit.Op.PLOT_SPECIMEN, RackZones.NONE,
                0, "", new int[]{0}), player), "a plot specimen edit is refused");
        helper.assertTrue(ItemStack.isSameItemSameComponents(menu.getCarried(), specimen), "the cursor is as it was");
        RackZones.Zone shown = rack.zones().zone(zone);
        helper.assertTrue(shown != null && shown.specimen().isEmpty(), "the zone took nothing");
        helper.assertTrue(SoilRackGameTests.tray(helper, CONTROLLER.east()).specimen().isEmpty(),
                "the plot took nothing");

        ItemStack drop = ItemStack.EMPTY;
        int dropped = 0;
        for (ItemEntity entity : helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(CONTROLLER)).inflate(3))) {
            if (entity.getItem().is(SoilRackContent.CONTROLLER_ITEM.get())) {
                dropped++;
                drop = entity.getItem().copy();
                entity.discard();
            }
        }
        helper.assertValueEqual(dropped, 1, "the controller dropped once");
        player.setPos(Vec3.atCenterOf(helper.absolutePos(CONTROLLER)).add(0, 0, 4));
        ServerPlayer placer = RollGameTests.player(helper);
        placer.setPos(Vec3.atCenterOf(helper.absolutePos(CONTROLLER)).add(0, 0, 4));
        RollGameTests.use(helper, placer, drop, CONTROLLER.below());
        SoilRackControllerBlockEntity placed = SoilRackGameTests.controller(helper, CONTROLLER);
        int cards = 0;
        for (int i = 0; i < placed.slots().size(); i++) {
            if (!placed.slots().stack(i).isEmpty()) {
                cards++;
            }
        }
        helper.assertValueEqual(cards, 1, "one card in the placed controller");
        helper.assertTrue(ItemStack.isSameItemSameComponents(placed.slots().stack(0), card),
                "the card came with the drop");
        helper.succeed();
    }

    /** A sweep that looks at a unit's frame paints the unit's plot. */
    private static void sweepsFrame(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, CONTROLLER, 2);
        int zone = rack.createZone("Wheat");
        ServerPlayer player = RollGameTests.player(helper);
        ItemStack tool = new ItemStack(SoilRackContent.ZONE_TOOL.get());
        ZoneToolItem.bind(player, tool, rack);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        BlockPos tray = helper.absolutePos(new BlockPos(3, 1, 1));
        lookDownAt(player, tray.above());
        tool.getItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertValueEqual(rack.zoneAt(tray), zone, "the plot under the frame is in the zone");
        helper.succeed();
    }

    /** The zone tool's sweep is dropped when its player logs out or changes dimension. */
    private static void forgetsSweep(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, CONTROLLER, 1);
        rack.createZone("Wheat");
        ServerPlayer player = RollGameTests.player(helper);
        ItemStack tool = new ItemStack(SoilRackContent.ZONE_TOOL.get());
        ZoneToolItem.bind(player, tool, rack);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        lookDownAt(player, helper.absolutePos(new BlockPos(2, 1, 1)));
        tool.getItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertTrue(ZoneToolItem.sweeping(player), "a held use has a sweep");
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(player));
        helper.assertFalse(ZoneToolItem.sweeping(player), "logging out drops it");
        tool.getItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertTrue(ZoneToolItem.sweeping(player), "a new use has one again");
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        helper.assertTrue(nether != null, "the nether exists");
        player.teleportTo(nether, 0.5, 64, 0.5, 0F, 0F);
        helper.assertValueEqual(player.level().dimension(), Level.NETHER, "the player changed dimension");
        helper.assertFalse(ZoneToolItem.sweeping(player), "a dimension change drops it");
        player.discard();
        helper.succeed();
    }

    private static void silentBeforeRequest(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, CONTROLLER, 2);
        ServerPlayer player = RollGameTests.player(helper);
        SoilRackMenu menu = open(player, rack);
        long now = helper.getLevel().getGameTime();
        helper.assertTrue(menu.pendingSync(now) == null, "nothing before the client asks");
        rack.createZone("Wheat");
        helper.assertTrue(menu.pendingSync(now + 100) == null, "nothing for a change before the client asks");
        helper.assertTrue(menu.clickMenuButton(player, SoilRackMenu.REQUEST), "the request is taken");
        RackSync first = menu.pendingSync(now + 101);
        helper.assertTrue(first != null && first.shape() != null && first.zones() != null,
                "the first sync comes with the shape and the zones once asked");
        helper.succeed();
    }

    /**
     * Assigning plots to a zone sends the plots' new states and not the zone list with its specimen stacks; only a
     * change to a zone itself does.
     */
    private static void plotDelta(GameTestHelper helper) {
        SoilRackControllerBlockEntity rack = row(helper, CONTROLLER, 3);
        int zone = rack.createZone("Wheat");
        ServerPlayer player = RollGameTests.player(helper);
        SoilRackMenu menu = open(player, rack);
        menu.clickMenuButton(player, SoilRackMenu.REQUEST);
        long now = helper.getLevel().getGameTime();
        helper.assertTrue(menu.collectSync(now) != null, "the first sync");

        BlockPos tray = helper.absolutePos(new BlockPos(2, 1, 1));
        rack.assignZone(tray, zone);
        RackSync assigned = menu.collectSync(now + 1);
        helper.assertTrue(assigned != null && assigned.zones() == null && assigned.indices().length == 1,
                "an assignment sends the one plot and no zone list");
        rack.unassignZone(tray);
        RackSync erased = menu.collectSync(now + 2);
        helper.assertTrue(erased != null && erased.zones() == null && erased.indices().length == 1,
                "taking it out sends the one plot and no zone list");
        rack.zones().rename(zone, "Barley");
        RackSync renamed = menu.collectSync(now + 3);
        helper.assertTrue(renamed != null && renamed.zones() != null && renamed.indices().length == 0,
                "a rename sends the zone list");
        helper.succeed();
    }

    // ---- helpers

    private static int zoneOf(ItemStack tool) {
        ZoneToolBinding binding = ZoneToolItem.binding(tool);
        if (binding == null) {
            throw new GameTestAssertException("the tool is bound to no rack");
        }
        return binding.zone();
    }

    private static SoilRackControllerBlockEntity row(GameTestHelper helper, BlockPos controller, int trays) {
        helper.setBlock(controller, SoilRackContent.CONTROLLER.get());
        for (int x = 0; x < trays; x++) {
            RackUnits.place(helper, controller.offset(1 + x, 0, 0));
        }
        SoilRackControllerBlockEntity rack = SoilRackGameTests.controller(helper, controller);
        helper.assertTrue(rack.isFormed(), "the row formed");
        return rack;
    }

    /** A player standing at {@code pos}, within reach of the plots near it. */
    private static ServerPlayer near(GameTestHelper helper, BlockPos pos) {
        ServerPlayer player = RollGameTests.player(helper);
        player.setPos(Vec3.atCenterOf(helper.absolutePos(pos)).add(0, 1, 0));
        return player;
    }

    /** Stands the player above {@code tray} looking straight down at it. */
    private static void lookDownAt(ServerPlayer player, BlockPos tray) {
        player.setPos(tray.getX() + 0.5, tray.getY() + 0.3, tray.getZ() + 0.5);
        player.setXRot(90F);
    }

    private static SoilRackMenu open(ServerPlayer player, SoilRackControllerBlockEntity rack) {
        player.setPos(Vec3.atCenterOf(rack.getBlockPos()));
        if (!(SoilRackMenu.provider(rack, null, rack.getBlockPos()).createMenu(1, player.getInventory(),
                player) instanceof SoilRackMenu menu)) {
            throw new GameTestAssertException("no rack menu");
        }
        return menu;
    }

    private static RackEdit display(SoilRackMenu menu, SoilRackControllerBlockEntity rack, int value) {
        return new RackEdit(menu.containerId, rack.shapeRevision(), RackEdit.Op.DISPLAY, RackZones.NONE, value, "",
                new int[0]);
    }
}
