package dev.silencebound.maxtech.storage.showcase;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.showcase.PadZone;
import dev.silencebound.maxtech.lib.api.showcase.StationPad;
import dev.silencebound.maxtech.lib.api.showcase.StepCheck;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.ResourceLookup;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.lib.tool.layer.ConduitLayerContent;
import dev.silencebound.maxtech.lib.tool.layer.ConduitLayerItem;
import dev.silencebound.maxtech.storage.bulk.BulkContent;
import dev.silencebound.maxtech.storage.bulk.BulkDriveBlockEntity;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.cell.CellCasing;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.controller.ClusterStats;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.card.CardContent;
import dev.silencebound.maxtech.storage.controller.card.CardKind;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.drive.DriveContent;
import dev.silencebound.maxtech.storage.energy.ItemEnergy;
import dev.silencebound.maxtech.storage.machine.ModuleContent;
import dev.silencebound.maxtech.storage.material.VoidCrystalContent;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.NetworkContent;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.network.StorageNetworks;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.signal.SignalContent;
import dev.silencebound.maxtech.storage.signal.WirelessTerminalItem;
import dev.silencebound.maxtech.storage.storagechest.StorageChestContent;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.crafting.CraftingTerminalContent;
import dev.silencebound.maxtech.storage.tool.belt.BeltContent;
import dev.silencebound.maxtech.storage.tool.settings.SettingsCardContent;
import dev.silencebound.maxtech.storage.tool.cartridge.CartridgeContent;
import dev.silencebound.maxtech.storage.tool.goggles.GogglesContent;
import dev.silencebound.maxtech.storage.tool.goggles.NetworkGogglesItem;
import dev.silencebound.maxtech.storage.tool.layer.EnergyLayerCost;
import dev.silencebound.maxtech.storage.tool.layer.LayerContent;
import dev.silencebound.maxtech.storage.tool.probe.ProbeContent;
import dev.silencebound.maxtech.storage.tool.quarantine.QuarantineContent;
import dev.silencebound.maxtech.storage.tool.tablet.CraftingTabletContent;
import dev.silencebound.maxtech.storage.tool.tablet.CraftingTabletItem;
import dev.silencebound.maxtech.storage.tool.tracepen.TracePenContent;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkContent;
import dev.silencebound.maxtech.storage.tool.usage.UsageContent;
import dev.silencebound.maxtech.storage.tool.wrench.WrenchContent;
import dev.silencebound.maxtech.storage.tool.zone.ZonePainterContent;
import dev.silencebound.maxtech.storage.world.WorldContent;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

/**
 * The storage-and-access stations: the core network, terminals, chests, priority and the tools. Server thread for the
 * builds and checks.
 */
final class StorageStations {
    static final StoredKey<?> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    /** The cards the core station's controller gets: two amplifiers, an efficiency core, a regulator. */
    static final List<CardKind> CORE_CARDS = List.of(CardKind.BATCH_AMPLIFIER, CardKind.BATCH_AMPLIFIER,
            CardKind.EFFICIENCY_CORE, CardKind.SURGE_REGULATOR);

    private StorageStations() {
    }

    static void register() {
        core();
        access();
        chests();
        priority();
        tools();
    }

    static ItemStack itemCell(CellCasing casing) {
        return Site.cell(casing, CellContent.ITEM_TYPE.id());
    }

    static ItemStack fluidCell(CellCasing casing) {
        return Site.cell(casing, CellContent.FLUID_TYPE.id());
    }

    static StoredKey<?> item(Item item) {
        return StorageKeys.of(ItemKey.of(item));
    }

    /** The drive at the zone row position, or null. */
    static @Nullable DriveBlockEntity driveAt(StationPad pad, PadZone zone, int dx) {
        int dz = zone == PadZone.MACHINERY ? Kit.MACHINE_DZ : Kit.ROW;
        return pad.blockEntity(pad.pos(zone, dx, 0, dz), DriveBlockEntity.class).orElse(null);
    }

    /** Inserts {@code amount} of {@code key} into the block at {@code pos} from {@code side}; returns what moved. */
    @SuppressWarnings("unchecked") // the key is of the type its storage is looked up for
    static <K> long insert(ServerLevel level, BlockPos pos, Direction side, StoredKey<?> key, long amount) {
        Optional<ResourceLookup<K>> lookup = Platform.get().transfer().kind((ResourceType<K>) key.type());
        if (lookup.isEmpty()) {
            return 0;
        }
        ResourceStorage<K> storage = lookup.get().cache(level, pos, side, () -> true, () -> {
        }).find();
        if (storage == null) {
            return 0;
        }
        try (Transaction transaction = Transaction.openRoot()) {
            long moved = storage.insert((K) key.key(), amount, transaction);
            transaction.commit();
            return moved;
        }
    }

    /** Takes {@code amount} of {@code key} out of the network at {@code node}; returns what moved. */
    static long take(StationPad pad, BlockPos node, StoredKey<?> key, long amount) {
        NetworkState network = StorageNetworks.network(pad.level(), StorageNetworks.ID, node);
        if (network == null) {
            return 0;
        }
        try (Transaction transaction = Transaction.openRoot()) {
            long moved = network.extract(key, amount, transaction);
            transaction.commit();
            return moved;
        }
    }

    /**
     * Waits for {@code key}'s stock to reach {@code from}, takes {@code amount} out as a player would in the terminal,
     * and passes once the count is under {@code from}.
     */
    static StepCheck takeOut(StoredKey<?> key, long from, long amount) {
        boolean[] taken = {false};
        return (pad, ticks) -> {
            if (ticks == 0) {
                taken[0] = false;
            }
            long count = Checks.count(pad, Checks.HUB, key);
            if (!taken[0]) {
                if (count >= from) {
                    take(pad, Kit.hub(pad), key, amount);
                    taken[0] = true;
                }
                return Checks.until(ticks, false,
                        () -> Component.translatable(Checks.AT_LEAST, from, Checks.name(key), count));
            }
            return Checks.until(ticks, count < from,
                    () -> Component.translatable(Checks.BELOW, from, Checks.name(key), count));
        };
    }

    // Core network.

    /** Machinery dx of the core's drives. */
    private static final int CORE_DRIVE_WEST = 2;
    private static final int CORE_DRIVE_EAST = 8;

    private static void core() {
        Def def = Def.of("core", StorageShowcase.STORAGE, "Core network", "Drives and cells");
        Def.Reason reasonCell = def.reason("cell", "Expected a cell less in the west drive");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Open the terminal, take out cobblestone", "the count drops below 2,000",
                        takeOut(COBBLE, 2_000, 64))
                .step("Pull a cell from the west drive", "its items leave the terminal", Checks.act(pad -> {
                    DriveBlockEntity drive = driveAt(pad, PadZone.MACHINERY, CORE_DRIVE_WEST);
                    if (drive != null) {
                        drive.removeCell();
                    }
                }, Checks.when(pad -> {
                    DriveBlockEntity drive = driveAt(pad, PadZone.MACHINERY, CORE_DRIVE_WEST);
                    return drive != null && drive.cellCount() < 4;
                }, pad -> reasonCell.of())))
                .step("Look at the drives", "cells light by fill; the fluid cell is in the east drive")
                .step("Switch the terminal to fluids", "water and lava listed",
                        Checks.atLeast(StorageKeys.of(FluidKey.of(Fluids.WATER)), 16_000))
                .step("Point Jade at the controller", "two blocks, root links, cards and recorders")
                .step("Open the controller's Cards tab", "two batch amplifiers, an efficiency core, a surge regulator")
                .items(() -> List.of(new ItemStack(TerminalContent.TERMINAL.get()),
                        new ItemStack(DriveContent.DRIVE.get()), itemCell(CellCasing.SMALL),
                        fluidCell(CellCasing.SMALL), new ItemStack(CableContent.STORAGE_CABLE_TIER_1.item().get(), 16)))
                .build(StorageStations::buildCore);
    }

    private static void buildCore(StationPad pad) {
        Kit kit = new Kit(pad);
        BlockPos controller = kit.network();
        // The multiblock controller: a second block on top, and upgrade cards once its fill opened the slots.
        kit.place(PadZone.MACHINERY, Kit.HUB_DX, 1, Kit.MACHINE_DZ, ControllerContent.CONTROLLER.get(), null);
        installCards(kit.level, controller);
        kit.drive(PadZone.MACHINERY, CORE_DRIVE_WEST, itemCell(CellCasing.SMALL), itemCell(CellCasing.MEDIUM),
                itemCell(CellCasing.LARGE), itemCell(CellCasing.BULK));
        kit.drive(PadZone.MACHINERY, CORE_DRIVE_EAST, fluidCell(CellCasing.MEDIUM), itemCell(CellCasing.LARGE));
        kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
        kit.place(PadZone.INPUTS, 1, 0, Kit.ROW, ExpansionContent.SECURITY_MODULE.get(), Direction.NORTH);
        kit.stock(controller, COBBLE, 2_000);
        kit.stock(controller, item(Items.IRON_INGOT), 256);
        kit.stock(controller, item(Items.OAK_PLANKS), 512);
        kit.stock(controller, item(Items.REDSTONE), 300);
        kit.stock(controller, item(Items.DIAMOND), 40);
        kit.stock(controller, StorageKeys.of(FluidKey.of(Fluids.WATER)), 16_000);
        kit.stock(controller, StorageKeys.of(FluidKey.of(Fluids.LAVA)), 8_000);
        kit.marker(1, PadZone.MACHINERY, Kit.HUB_DX, 1);
        kit.marker(2, PadZone.CONTROLS, 2, 0);
        kit.marker(3, PadZone.MACHINERY, CORE_DRIVE_WEST, 1);
        kit.marker(4, PadZone.MACHINERY, CORE_DRIVE_EAST, 1);
        kit.marker(6, PadZone.MACHINERY, Kit.HUB_DX + 1, 1);
    }

    /** Puts {@link #CORE_CARDS} into the controller's slots once its fill opened them (a block tick after placing). */
    private static void installCards(ServerLevel level, BlockPos controller) {
        Later.task(level, controller, () -> {
            if (!(level.getBlockEntity(controller) instanceof ControllerBlockEntity block)) {
                // Cleared or rebuilt meanwhile.
                return true;
            }
            ControllerBlockEntity primary = block.primary();
            if (primary == null || primary.blockCount() < 2 || primary.cards().usable() < CORE_CARDS.size()) {
                return false;
            }
            ClusterStats.Cards limits = ClusterStats.Cards.fromConfig();
            for (CardKind kind : CORE_CARDS) {
                primary.cards().insert(new ItemStack(CardContent.item(kind)), limits);
            }
            return true;
        });
    }

    // Terminals.

    private static void access() {
        Def.of("access", StorageShowcase.STORAGE, "Terminals", "Browse and craft")
                .step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Open the terminal", "every item and fluid of the network", Checks.atLeast(COBBLE, 500))
                .step("Open the crafting terminal", "a crafting grid fed from the network")
                .step("Craft planks into sticks in its grid", "the planks come out of the network")
                .items(() -> List.of(new ItemStack(TerminalContent.TERMINAL.get()),
                        new ItemStack(CraftingTerminalContent.TERMINAL.get())))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 3, itemCell(CellCasing.LARGE));
                    kit.place(PadZone.CONTROLS, 1, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.place(PadZone.CONTROLS, 3, 0, Kit.ROW, CraftingTerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.stock(controller, COBBLE, 500);
                    kit.stock(controller, item(Items.OAK_PLANKS), 128);
                    kit.marker(2, PadZone.CONTROLS, 1, 0);
                    kit.marker(3, PadZone.CONTROLS, 3, 0);
                });
    }

    // Chests.

    private static void chests() {
        Def.of("chests", StorageShowcase.STORAGE, "Chests", "Net or own items")
                .step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Put dirt into the network chest (left)", "dirt shows up in the terminal",
                        Checks.act(pad -> insert(pad.level(), networkChest(pad), Direction.NORTH, item(Items.DIRT), 16),
                                Checks.atLeast(item(Items.DIRT), 1)))
                .step("Put dirt into the storage chest (right)", "it stays in the chest; the terminal does not list it")
                .items(() -> List.of(new ItemStack(Items.DIRT, 64), new ItemStack(WorldContent.NETWORK_CHEST.get()),
                        new ItemStack(StorageChestContent.STORAGE_CHEST.get())))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 3, itemCell(CellCasing.LARGE));
                    kit.place(PadZone.INPUTS, 1, 0, Kit.ROW, WorldContent.NETWORK_CHEST.get(), Direction.NORTH);
                    kit.place(PadZone.OUTPUTS, 2, 0, Kit.ROW, StorageChestContent.STORAGE_CHEST.get(), Direction.NORTH);
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.stock(controller, COBBLE, 500);
                    kit.frameOn(PadZone.INPUTS, 1, 0, Kit.ROW, new ItemStack(Items.DIRT));
                    kit.marker(2, PadZone.INPUTS, 1, 0);
                    kit.marker(3, PadZone.OUTPUTS, 2, 0);
                });
    }

    private static BlockPos networkChest(StationPad pad) {
        return pad.pos(PadZone.INPUTS, 1, 0, Kit.ROW);
    }

    // Priority.

    private static final int PRIORITY_MAX = 2;
    private static final int PRIORITY_BULK = 4;
    private static final int PRIORITY_LOW = 7;

    private static void priority() {
        Def def = Def.of("priority", StorageShowcase.STORAGE, "Priority", "Highest with room");
        Def.Reason reasonMax = def.reason("max", "Expected the chest emptied into the drive at max only");
        Def.Reason reasonBulk = def.reason("bulk", "Expected the bulk drive to take the cobblestone");
        Def.Reason reasonLow = def.reason("low", "Expected the dirt in the drive at -100");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Watch the import port", "the chest's items all go to the west drive (max)", Checks.when(pad -> {
                    DriveBlockEntity first = driveAt(pad, PadZone.MACHINERY, PRIORITY_MAX);
                    DriveBlockEntity last = driveAt(pad, PadZone.MACHINERY, PRIORITY_LOW);
                    return pad.level().getBlockEntity(priorityChest(pad)) instanceof Container chest && chest.isEmpty()
                            && first != null && Checks.stores(first) && last != null && !Checks.stores(last);
                }, pad -> reasonMax.of())).step("Open a drive's priority tab", "type any whole number, negative too")
                .step("Pull the max drive's cell, drop cobblestone in the hopper",
                        "the bulk drive (0) takes it, not the drive at -100", Checks.act(pad -> {
                            DriveBlockEntity first = driveAt(pad, PadZone.MACHINERY, PRIORITY_MAX);
                            if (first != null) {
                                first.removeCell();
                            }
                            fillChest(pad, new ItemStack(Items.COBBLESTONE, 16));
                        }, Checks
                                .when(pad -> pad
                                        .blockEntity(pad.pos(PadZone.MACHINERY, PRIORITY_BULK, 0, Kit.MACHINE_DZ),
                                                BulkDriveBlockEntity.class)
                                        .map(bulk -> bulk.contents() != null).orElse(false), pad -> reasonBulk.of())))
                .step("Then drop dirt in the hopper", "the bulk drive keeps one type: dirt goes to the drive at -100",
                        Checks.act(pad -> fillChest(pad, new ItemStack(Items.DIRT, 8)), Checks.when(pad -> {
                            DriveBlockEntity last = driveAt(pad, PadZone.MACHINERY, PRIORITY_LOW);
                            return last != null && Checks.stores(last);
                        }, pad -> reasonLow.of())))
                .items(() -> List.of(new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.DIRT, 64)))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    kit.network();
                    DriveBlockEntity first = kit.drive(PadZone.MACHINERY, PRIORITY_MAX, itemCell(CellCasing.LARGE));
                    if (first != null) {
                        first.setPriority(Integer.MAX_VALUE);
                        first.setLabel(DeviceLabel.of("priority max", DyeColor.LIME));
                    }
                    BulkDriveBlockEntity bulk = kit.entity(kit.place(PadZone.MACHINERY, PRIORITY_BULK, 0,
                            Kit.MACHINE_DZ, BulkContent.BULK_DRIVE.get(), Direction.NORTH), BulkDriveBlockEntity.class);
                    if (bulk != null) {
                        bulk.setPriority(0);
                        bulk.setLabel(DeviceLabel.of("priority 0", DyeColor.YELLOW));
                    }
                    DriveBlockEntity last = kit.drive(PadZone.MACHINERY, PRIORITY_LOW, itemCell(CellCasing.LARGE));
                    if (last != null) {
                        last.setPriority(-100);
                        last.setLabel(DeviceLabel.of("priority -100", DyeColor.RED));
                    }
                    PortBlockEntity port = kit.entity(kit.port(PadZone.INPUTS, 1), PortBlockEntity.class);
                    if (port != null) {
                        port.setMode(PortMode.IMPORT);
                    }
                    kit.chest(PadZone.INPUTS, 1, 0, Kit.ROW - 1, new ItemStack(Items.COBBLESTONE, 16),
                            new ItemStack(Items.ANDESITE, 16));
                    kit.set(PadZone.INPUTS, 1, 1, Kit.ROW - 1, Blocks.HOPPER.defaultBlockState()
                            .setValue(BlockStateProperties.FACING_HOPPER, Direction.DOWN));
                    kit.marker(2, PadZone.INPUTS, 0, Kit.ROW - 1);
                    kit.marker(3, PadZone.MACHINERY, PRIORITY_MAX, 1);
                    kit.marker(4, PadZone.MACHINERY, PRIORITY_BULK, 1);
                    kit.marker(5, PadZone.MACHINERY, PRIORITY_LOW, 1);
                });
    }

    private static BlockPos priorityChest(StationPad pad) {
        return pad.pos(PadZone.INPUTS, 1, 0, Kit.ROW - 1);
    }

    private static void fillChest(StationPad pad, ItemStack stack) {
        if (pad.level().getBlockEntity(priorityChest(pad)) instanceof Container chest) {
            chest.setItem(0, stack);
            chest.setChanged();
        }
    }

    // Tools.

    private static void tools() {
        Def def = Def.of("tools", StorageShowcase.STORAGE, "Tools", "Bound tools");
        Def.Reason reasonWrench = def.reason("wrench", "Expected the wrench gone from the chest");
        Def.Reason reasonBulk = def.reason("bulk", "Expected the bulk drive to hold the stack");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Take the wrench from the left chest", "it is in your hand", Checks.act(pad -> {
                    if (pad.level().getBlockEntity(toolChest(pad)) instanceof Container chest) {
                        chest.setItem(0, ItemStack.EMPTY);
                        chest.setChanged();
                    }
                }, Checks.when(pad -> pad.level().getBlockEntity(toolChest(pad)) instanceof Container chest
                        && chest.countItem(WrenchContent.WRENCH.get()) == 0, pad -> reasonWrench.of())))
                .step("Wear the goggles", "cables and devices show the network")
                .step("Use the cable layer on two blocks", "it shows the run, then lays it")
                .step("Open the uplink, tablet and wireless terminal", "each opens this network")
                .step("Try the trace pen and zone painter", "a traced path, a painted zone")
                .step("Put a stack into the bulk drive", "it holds the stack",
                        Checks.act(
                                pad -> pad.blockEntity(bulkDrive(pad), BulkDriveBlockEntity.class)
                                        .ifPresent(bulk -> bulk.insert(new ItemStack(Items.ANDESITE, 64))),
                                Checks.when(
                                        pad -> pad.blockEntity(bulkDrive(pad), BulkDriveBlockEntity.class)
                                                .map(bulk -> bulk.contents() != null).orElse(false),
                                        pad -> reasonBulk.of())))
                .items(StorageStations::toolItems).build(StorageStations::buildTools);
    }

    private static BlockPos toolChest(StationPad pad) {
        return pad.pos(PadZone.INPUTS, 1, 0, Kit.ROW - 1);
    }

    private static BlockPos bulkDrive(StationPad pad) {
        return pad.pos(PadZone.MACHINERY, 3, 0, Kit.MACHINE_DZ);
    }

    /** The tools, unbound; bind them on the station's controller. */
    private static List<ItemStack> toolItems() {
        return List.of(new ItemStack(WrenchContent.WRENCH.get()), new ItemStack(GogglesContent.NETWORK_GOGGLES.get()),
                new ItemStack(ConduitLayerContent.CONDUIT_LAYER.get()), new ItemStack(TracePenContent.TRACE_PEN.get()),
                new ItemStack(ZonePainterContent.ZONE_PAINTER.get()), new ItemStack(UplinkContent.POCKET_UPLINK.get()),
                new ItemStack(ProbeContent.SIGNAL_PROBE.get()), new ItemStack(NetworkContent.NETWORK_ANALYZER.get()),
                new ItemStack(CableContent.STORAGE_CABLE_TIER_1.item().get(), 64));
    }

    private static void buildTools(StationPad pad) {
        Kit kit = new Kit(pad);
        BlockPos controller = kit.network();
        kit.drive(PadZone.MACHINERY, 1, itemCell(CellCasing.LARGE));
        kit.place(PadZone.MACHINERY, 3, 0, Kit.MACHINE_DZ, BulkContent.BULK_DRIVE.get(), Direction.NORTH);
        kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
        kit.place(PadZone.MACHINERY, 7, 0, Kit.MACHINE_DZ, ExpansionContent.WIRELESS_ACCESS_MOUNT.get(),
                Direction.NORTH);
        kit.stock(controller, COBBLE, 1_000);
        GlobalPos link = GlobalPos.of(kit.level.dimension(), controller);
        ItemStack uplink = Site.bound(UplinkContent.POCKET_UPLINK.get(), link);
        ItemStack belt = Site.bound(BeltContent.RESTOCK_BELT.get(), link);
        ItemStack layer = Site.bound(ConduitLayerContent.CONDUIT_LAYER.get(), link);
        ItemEnergy.setInt(layer, LayerContent.ENERGY.get(), EnergyLayerCost.capacity());
        ConduitLayerItem.pick(layer, CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        ItemStack tablet = Site.bound(CraftingTabletContent.TABLET.get(), link);
        ItemEnergy.setInt(tablet, ModDataComponents.WIRELESS_ENERGY.get(), CraftingTabletItem.capacity());
        ItemStack terminal = Site.bound(SignalContent.WIRELESS_TERMINAL.get(), link);
        ItemEnergy.setInt(terminal, ModDataComponents.WIRELESS_ENERGY.get(), WirelessTerminalItem.capacity());
        ItemStack goggles = new ItemStack(GogglesContent.NETWORK_GOGGLES.get());
        ItemEnergy.setInt(goggles, ModDataComponents.GOGGLES_ENERGY.get(), NetworkGogglesItem.capacity());
        kit.chest(PadZone.INPUTS, 1, 0, Kit.ROW - 1, new ItemStack(WrenchContent.WRENCH.get()),
                new ItemStack(SettingsCardContent.CARD.get()), goggles, new ItemStack(TracePenContent.TRACE_PEN.get()),
                new ItemStack(ZonePainterContent.ZONE_PAINTER.get()), uplink, belt,
                new ItemStack(ProbeContent.SIGNAL_PROBE.get()), new ItemStack(CartridgeContent.PUZZLE_CARTRIDGE.get()),
                new ItemStack(UsageContent.USAGE_REPORT_BOOK.get()),
                new ItemStack(QuarantineContent.QUARANTINE_TAG.get(), 8), layer,
                new ItemStack(CableContent.STORAGE_CABLE_TIER_1.item().get(), 64), tablet, terminal,
                new ItemStack(NetworkContent.NETWORK_ANALYZER.get()));
        kit.frameOn(PadZone.INPUTS, 1, 0, Kit.ROW - 1, new ItemStack(WrenchContent.WRENCH.get()));
        kit.chest(PadZone.OUTPUTS, 2, 0, Kit.ROW - 1, new ItemStack(BulkContent.BULK_DRIVE.get(), 2),
                Site.cell(CellCasing.BULK, CellContent.ITEM_TYPE.id()),
                new ItemStack(VoidCrystalContent.VOID_CRYSTAL.get(), 32),
                new ItemStack(VoidCrystalContent.VOID_LATTICE.get(), 16),
                new ItemStack(ModuleContent.VOID_MODULE.get()),
                new ItemStack(CellContent.VOID_OVERFLOW_ADDON.get(), 2));
        kit.frameOn(PadZone.OUTPUTS, 2, 0, Kit.ROW - 1, new ItemStack(VoidCrystalContent.VOID_CRYSTAL.get()));
        kit.marker(2, PadZone.INPUTS, 0, Kit.ROW - 1);
        kit.marker(7, PadZone.MACHINERY, 3, 1);
    }
}
