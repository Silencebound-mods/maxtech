package dev.silencebound.maxtech.storage.showcase;

import dev.silencebound.maxtech.lib.api.showcase.PadZone;
import dev.silencebound.maxtech.lib.api.showcase.StationPad;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.storage.api.StorageNetwork;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.cable.CableLook;
import dev.silencebound.maxtech.storage.cell.CellCasing;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.creative.CreativeEnergyContent;
import dev.silencebound.maxtech.storage.energy.EnergyContent;
import dev.silencebound.maxtech.storage.energy.ItemEnergy;
import dev.silencebound.maxtech.storage.hub.HubContent;
import dev.silencebound.maxtech.storage.machine.MachineContent;
import dev.silencebound.maxtech.storage.machine.StorageMachineBlockEntity;
import dev.silencebound.maxtech.storage.network.ChannelShortage;
import dev.silencebound.maxtech.storage.network.NetworkContent;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.p2p.P2PBlockEntity;
import dev.silencebound.maxtech.storage.p2p.P2PContent;
import dev.silencebound.maxtech.storage.p2p.P2PKind;
import dev.silencebound.maxtech.storage.p2p.P2PRole;
import dev.silencebound.maxtech.storage.p2p.P2PSettings;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.signal.AntennaLinking;
import dev.silencebound.maxtech.storage.signal.SignalContent;
import dev.silencebound.maxtech.storage.signal.WirelessTerminalItem;
import dev.silencebound.maxtech.storage.subnet.SubnetBlockEntity;
import dev.silencebound.maxtech.storage.subnet.SubnetContent;
import dev.silencebound.maxtech.storage.subnet.SubnetMode;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.tool.probe.ProbeContent;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The stations about building networks: cables, channels, hubs, controllers, subnets, antennas, P2P and energy. Server
 * thread for the builds and checks.
 */
final class NetworkStations {
    private NetworkStations() {
    }

    static void register() {
        cables();
        channels();
        hubs();
        controllers();
        subnet();
        antennas();
        p2p();
        energy();
    }

    // Cables: one column per look, tiers 1 to 4 from the front, on a spine along the back of the platform.

    /** Machinery dx of the columns: plain, covered, smart, fiber. */
    private static final int[] LOOK_DX = {1, 3, 5, 7};
    private static final int RED_DX = 9;
    private static final int FACADE_DX = 10;
    private static final int SPINE_DZ = 4;
    /** The spine block east of the controller the checklist breaks. */
    private static final int BREAK_DX = 2;
    private static final Checks.At CABLE_HUB = new Checks.At(PadZone.MACHINERY, 0, 0, SPINE_DZ);
    private static final Checks.At FIBER = new Checks.At(PadZone.MACHINERY, LOOK_DX[3], 0, 0);

    private static void cables() {
        Def def = Def.of("cables", StorageShowcase.NETWORKS, "Cables", "Looks and tiers");
        Def.Reason stillOnline = def.reason("still_online",
                "Expected the columns east of the break to leave the controller's network");
        Def.Reason notBack = def.reason("not_back", "Expected the columns back online with the cable put back");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online(CABLE_HUB))
                .step("Columns west to east", "plain, covered, smart, fiber; tiers 1 to 4 from the front")
                .step("Look along a column", "the lane gets brighter with the tier; covered joints show 1 to 4 pips")
                .step("The red cable and the stone brick facade", "dyed red; the facade hides its cable")
                .step("Break the cable east of the controller", "the columns east of it go offline", Checks.act(
                        pad -> pad.level().removeBlock(pad.pos(PadZone.MACHINERY, BREAK_DX, 0, SPINE_DZ), false),
                        Checks.when(pad -> Checks.network(pad, FIBER) != Checks.network(pad, CABLE_HUB),
                                pad -> stillOnline.of())))
                .step("Put it back", "the columns come back online",
                        Checks.act(
                                pad -> ConduitBlock.placeConduit(pad.level(),
                                        pad.pos(PadZone.MACHINERY, BREAK_DX, 0, SPINE_DZ), Kit.type(4), null),
                                Checks.when(pad -> {
                                    NetworkState network = Checks.network(pad, FIBER);
                                    return network != null && network == Checks.network(pad, CABLE_HUB)
                                            && network.status() == StorageNetwork.Status.ONLINE;
                                }, pad -> notBack.of())))
                .items(() -> {
                    List<ItemStack> out = new ArrayList<>();
                    for (CableLook look : CableLook.values()) {
                        if (look.listed()) {
                            for (int tier = 1; tier <= 4; tier++) {
                                out.add(new ItemStack(CableContent.cable(look, tier).item().get(), 16));
                            }
                        }
                    }
                    return out;
                }).build(pad -> {
                    Kit kit = new Kit(pad);
                    kit.place(PadZone.MACHINERY, 0, 0, SPINE_DZ, ControllerContent.CONTROLLER.get(), null);
                    kit.place(PadZone.MACHINERY, 0, 1, SPINE_DZ, CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(),
                            null);
                    for (int dx = 1; dx <= 10; dx++) {
                        kit.cable(PadZone.MACHINERY, dx, 0, SPINE_DZ, 4);
                    }
                    int column = 0;
                    for (CableLook look : CableLook.values()) {
                        if (!look.listed() || column == LOOK_DX.length) {
                            continue;
                        }
                        for (int tier = 1; tier <= 4; tier++) {
                            kit.cable(PadZone.MACHINERY, LOOK_DX[column], 0, tier - 1,
                                    CableContent.cable(look, tier).type().get(), null);
                        }
                        column++;
                    }
                    kit.cable(PadZone.MACHINERY, RED_DX, 0, SPINE_DZ - 1, Kit.type(1), DyeColor.RED);
                    BlockPos facade = kit.cable(PadZone.MACHINERY, FACADE_DX, 0, SPINE_DZ - 1, Kit.type(1), null);
                    BlockPos local = facade.subtract(pad.origin());
                    kit.site.facade(local.getX(), local.getY(), local.getZ(), Blocks.STONE_BRICKS.defaultBlockState());
                    kit.marker(2, PadZone.MACHINERY, 0, 0);
                    kit.marker(4, PadZone.MACHINERY, RED_DX, 1);
                    kit.marker(5, PadZone.MACHINERY, BREAK_DX, SPINE_DZ - 1);
                });
    }

    // Channels: a tier-1 cross bar in the floor with ten terminals on it, fed from its middle.

    /** Pad x of the ten terminals over the tier-1 cable. */
    private static final int[] CHANNEL_X = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10};

    private static BlockPos rowPos(StationPad pad, int x) {
        return pad.at(x, 0, Kit.ROW_Z);
    }

    private static void channels() {
        Def def = Def.of("channels", StorageShowcase.NETWORKS, "Channels", "Tier 1 holds 8");
        Def.Reason notFull = def.reason("not_full",
                "Expected two terminals offline on a full tier-1 cable (8 of 8), found %s offline");
        Def.Reason notBack = def.reason("not_back", "Expected an offline terminal to come online, %s still offline");
        int[] offline = {0};
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Point Jade at the east terminals", "offline: the tier-1 cable is full, 8 of 8",
                        Checks.when(pad -> {
                            NetworkState network = Checks.network(pad, Checks.HUB);
                            if (network == null || network.offlineDevices().size() != 2) {
                                return false;
                            }
                            for (NetworkDevice device : network.offlineDevices()) {
                                ChannelShortage shortage = device.deviceLink().channelShortage().orElse(null);
                                if (shortage == null || shortage.kind() != ChannelShortage.Kind.CABLE
                                        || shortage.capacity() != 8) {
                                    return false;
                                }
                            }
                            return true;
                        }, pad -> {
                            NetworkState network = Checks.network(pad, Checks.HUB);
                            return notFull.of(network == null ? 0 : network.offlineDevices().size());
                        }))
                .step("Break a terminal on the cable", "an offline one comes online", Checks
                        .act(pad -> pad.level().removeBlock(rowPos(pad, CHANNEL_X[0]), false), Checks.when(pad -> {
                            NetworkState network = Checks.network(pad, Checks.HUB);
                            offline[0] = network == null ? -1 : network.offlineDevices().size();
                            return offline[0] == 1;
                        }, pad -> notBack.of(offline[0]))))
                .items(() -> List.of(new ItemStack(TerminalContent.TERMINAL.get(), 4),
                        new ItemStack(CableContent.STORAGE_CABLE_TIER_1.item().get(), 16)))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.place(PadZone.MACHINERY, Kit.HUB_DX, 0, Kit.MACHINE_DZ,
                            ControllerContent.CONTROLLER.get(), null);
                    kit.place(PadZone.MACHINERY, Kit.HUB_DX, 0, Kit.MACHINE_DZ + 1,
                            CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(), null);
                    kit.cable(PadZone.PLATFORM, Kit.HUB_DX, 0, Kit.MACHINE_DZ, 4);
                    for (int dz = Kit.ROW_Z; dz <= 10; dz++) {
                        kit.cable(PadZone.FLOOR, 6, 0, dz, 4);
                    }
                    for (int dx = 0; dx <= 12; dx++) {
                        kit.cable(PadZone.FLOOR, dx, 0, Kit.ROW_Z - 1, 1);
                    }
                    for (int x : CHANNEL_X) {
                        PadZone zone = x <= 4 ? PadZone.OUTPUTS : x <= 9 ? PadZone.CONTROLS : PadZone.INPUTS;
                        kit.place(zone, x - zone.x(), 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    }
                    kit.stock(controller, StorageStations.COBBLE, 64);
                    kit.marker(1, PadZone.MACHINERY, Kit.HUB_DX, 1);
                    kit.marker(2, PadZone.CONTROLS, 4, 0);
                    kit.marker(3, PadZone.OUTPUTS, 0, 0);
                });
    }

    // Hubs: tiers 3, 2 and 1 in a row, each with three terminals.

    /** Pad x of the hubs of tiers 3, 2 and 1, in the row at pad z {@link Kit#ROW_Z}. */
    private static final int[] HUB_X = {3, 7, 11};
    private static final Checks.At HUBS_HUB = Kit.hubAt(0);

    private static PadZone zoneAt(int x) {
        return x <= 4 ? PadZone.OUTPUTS : x <= 9 ? PadZone.CONTROLS : PadZone.INPUTS;
    }

    private static void hubs() {
        Def def = Def.of("hubs", StorageShowcase.NETWORKS, "Hubs", "64, 32, 16");
        Def.Reason budgets = def.reason("budgets", "Expected hub budgets 64, 32 and 16, found %s");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online(HUBS_HUB))
                .step("Point Jade at each hub", "64, 32 and 16 channels; the terminals on it count there",
                        Checks.when(pad -> found(pad).equals("64, 32, 16"), pad -> budgets.of(found(pad))))
                .items(() -> List.of(new ItemStack(HubContent.TIER_1.get()), new ItemStack(HubContent.TIER_2.get()),
                        new ItemStack(HubContent.TIER_3.get())))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    kit.place(PadZone.MACHINERY, 0, 0, Kit.MACHINE_DZ, ControllerContent.CONTROLLER.get(), null);
                    kit.place(PadZone.MACHINERY, 0, 0, Kit.MACHINE_DZ + 1,
                            CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(), null);
                    kit.cable(PadZone.PLATFORM, 0, 0, Kit.MACHINE_DZ, 4);
                    // Up the west side in the floor, into the row at pad x 2.
                    for (int dz = Kit.ROW_Z - 1; dz <= 10; dz++) {
                        kit.cable(PadZone.FLOOR, 1, 0, dz, 4);
                    }
                    Block[] tiers = {HubContent.TIER_3.get(), HubContent.TIER_2.get(), HubContent.TIER_1.get()};
                    int hub = 0;
                    for (int x = 2; x <= HUB_X[2]; x++) {
                        PadZone zone = zoneAt(x);
                        if (hub < 3 && x == HUB_X[hub]) {
                            kit.place(zone, x - zone.x(), 0, Kit.ROW, tiers[hub], null);
                            kit.place(zone, x - zone.x(), 0, Kit.ROW - 1, TerminalContent.TERMINAL.get(),
                                    Direction.NORTH);
                            if (zone != PadZone.CONTROLS) {
                                // The controls zone is two deep: its hub has no terminal behind it.
                                kit.place(zone, x - zone.x(), 0, Kit.ROW + 1, TerminalContent.TERMINAL.get(),
                                        Direction.SOUTH);
                            }
                            kit.place(zone, x - zone.x(), 1, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                            hub++;
                        } else {
                            kit.cable(zone, x - zone.x(), 0, Kit.ROW, 4);
                        }
                    }
                    kit.marker(1, PadZone.MACHINERY, 0, 1);
                    kit.marker(2, PadZone.OUTPUTS, HUB_X[0] - 1 - PadZone.OUTPUTS.x(), Kit.ROW - 1);
                });
    }

    private static String found(StationPad pad) {
        NetworkState network = Checks.network(pad, HUBS_HUB);
        if (network == null) {
            return "no network";
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < HUB_X.length; i++) {
            if (i > 0) {
                out.append(", ");
            }
            out.append(network.hubCapacity(rowPos(pad, HUB_X[i]).asLong()));
        }
        return out.toString();
    }

    // Controllers: a front network with a second controller on standby; a back row without a controller.

    private static final Checks.At FIRST = new Checks.At(PadZone.OUTPUTS, 0, 0, Kit.ROW);
    private static final Checks.At STANDBY = new Checks.At(PadZone.INPUTS, 3, 0, Kit.ROW);
    private static final Checks.At FRONT_TERMINAL = new Checks.At(PadZone.CONTROLS, 2, 0, Kit.ROW);
    private static final Checks.At BACK_ROW = new Checks.At(PadZone.MACHINERY, 1, 0, Kit.MACHINE_DZ);

    private static void controllers() {
        Def def = Def.of("controllers", StorageShowcase.NETWORKS, "Controllers", "Standby, none");
        Def.Reason noStandby = def.reason("no_standby", "Expected the east controller on standby");
        Def.Reason noTakeover = def.reason("no_takeover", "Expected the standby controller to take over");
        Def.Reason adHoc = def.reason("ad_hoc",
                "Expected the back row without a controller to hold 8 channels with 2 terminals offline");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online(FIRST))
                .step("Point Jade at the east controller", "on standby; the one placed first is in charge",
                        Checks.when(pad -> {
                            NetworkState network = Checks.network(pad, FIRST);
                            return network != null && pad.blockEntity(STANDBY.apply(pad), ControllerBlockEntity.class)
                                    .map(network::isStandby).orElse(false);
                        }, pad -> noStandby.of()))
                .step("Point Jade at the back row", "no controller: 8 channels in all, two terminals offline",
                        Checks.when(pad -> {
                            NetworkState network = Checks.network(pad, BACK_ROW);
                            return network != null && network.isAdHoc() && network.channelsHeld() == 8
                                    && network.offlineDevices().size() == 2;
                        }, pad -> adHoc.of()))
                .step("Break the west controller", "the standby one takes over",
                        Checks.act(pad -> pad.level().removeBlock(FIRST.apply(pad), false), Checks.when(pad -> {
                            NetworkState network = Checks.network(pad, FRONT_TERMINAL);
                            return network != null && !network.isAdHoc()
                                    && network.status() == StorageNetwork.Status.ONLINE;
                        }, pad -> noTakeover.of())))
                .items(() -> List.of(new ItemStack(ControllerContent.CONTROLLER.get(), 2))).build(pad -> {
                    Kit kit = new Kit(pad);
                    for (int dx = 0; dx <= 12; dx++) {
                        kit.cable(PadZone.FLOOR, dx, 0, Kit.ROW_Z - 1, 4);
                    }
                    BlockPos controller = kit.place(PadZone.OUTPUTS, 0, 0, Kit.ROW, ControllerContent.CONTROLLER.get(),
                            null);
                    kit.place(PadZone.OUTPUTS, 1, 0, Kit.ROW, CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(), null);
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    // Controllers placed in the same tick tie on their placing time; a tick later this one is newer.
                    BlockPos standby = kit.pos(PadZone.INPUTS, 3, 0, Kit.ROW);
                    ServerLevel level = kit.level;
                    Later.task(level, standby, () -> {
                        if (level.getBlockState(controller).is(ControllerContent.CONTROLLER.get())) {
                            level.setBlockAndUpdate(standby, ControllerContent.CONTROLLER.get().defaultBlockState());
                        }
                        return true;
                    });
                    // No controller: a creative source (no channel) and tier-2 cable with ten terminals for 8 channels.
                    kit.place(PadZone.MACHINERY, 0, 0, Kit.MACHINE_DZ,
                            CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(), null);
                    for (int dx = 0; dx <= 10; dx++) {
                        kit.cable(PadZone.PLATFORM, dx, 0, Kit.MACHINE_DZ, 2);
                    }
                    for (int dx = 1; dx <= 10; dx++) {
                        kit.place(PadZone.MACHINERY, dx, 0, Kit.MACHINE_DZ, TerminalContent.TERMINAL.get(),
                                Direction.NORTH);
                    }
                    kit.marker(1, PadZone.OUTPUTS, 0, 0);
                    kit.marker(2, PadZone.INPUTS, 3, 0);
                    kit.marker(3, PadZone.MACHINERY, 1, 1);
                });
    }

    // Subnet: a merged subnet controller between the main network (west) and its own cable (east).

    private static final Checks.At SUBNET = new Checks.At(PadZone.CONTROLS, 3, 0, Kit.ROW);

    private static void subnet() {
        Def def = Def.of("subnet", StorageShowcase.NETWORKS, "Subnet", "Its own network");
        Def.Reason noSubnet = def.reason("no_subnet",
                "Expected the subnet controller powered on a network of its own beside its parent");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Point Jade at the subnet controller", "its own network, merged with the main one",
                        Checks.when(pad -> pad.blockEntity(SUBNET.apply(pad), SubnetBlockEntity.class).map(subnet -> {
                            NetworkState parent = subnet.parent();
                            NetworkState own = subnet.network();
                            return parent != null && own != null && parent != own && own.isPowered();
                        }).orElse(false), pad -> noSubnet.of()))
                .step("Open the subnet terminal (right)", "the merged subnet lists the main network's items")
                .items(() -> List.of(new ItemStack(SubnetContent.SUBNET.get()))).build(pad -> {
                    Kit kit = new Kit(pad);
                    for (int dz = Kit.ROW_Z - 1; dz <= 10; dz++) {
                        kit.cable(PadZone.FLOOR, 6, 0, dz, 4);
                    }
                    for (int dx = 0; dx <= 5; dx++) {
                        kit.cable(PadZone.FLOOR, dx, 0, Kit.ROW_Z - 1, 4);
                    }
                    kit.platformRow(0, 10);
                    BlockPos controller = kit.place(PadZone.MACHINERY, Kit.HUB_DX, 0, Kit.MACHINE_DZ,
                            ControllerContent.CONTROLLER.get(), null);
                    kit.place(PadZone.MACHINERY, Kit.HUB_DX, 0, Kit.MACHINE_DZ + 1,
                            CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(), null);
                    kit.drive(PadZone.MACHINERY, 3, Site.cell(CellCasing.MEDIUM, CellContent.ITEM_TYPE.id()));
                    kit.stock(controller, StorageStations.COBBLE, 300);
                    // The main side: a cable over the floor's junction, west of the subnet controller.
                    kit.cable(PadZone.CONTROLS, 2, 0, Kit.ROW, 4);
                    SubnetBlockEntity subnet = kit.entity(
                            kit.place(PadZone.CONTROLS, 3, 0, Kit.ROW, SubnetContent.SUBNET.get(), Direction.WEST),
                            SubnetBlockEntity.class);
                    if (subnet != null) {
                        subnet.setMode(SubnetMode.MERGED);
                    }
                    kit.cable(PadZone.CONTROLS, 4, 0, Kit.ROW, 1);
                    for (int dx = 0; dx <= 3; dx++) {
                        kit.cable(PadZone.INPUTS, dx, 0, Kit.ROW, 1);
                    }
                    kit.drive(PadZone.INPUTS, 1, 0, Kit.ROW - 1, Direction.NORTH,
                            Site.cell(CellCasing.SMALL, CellContent.ITEM_TYPE.id()));
                    kit.place(PadZone.INPUTS, 3, 0, Kit.ROW - 1, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.marker(2, PadZone.CONTROLS, 3, 0);
                    kit.marker(3, PadZone.INPUTS, 3, 0);
                });
    }

    // Antennas: mounts, a paired antenna with a terminal on the far end, and a bound wireless terminal.

    private static final Checks.At WIRELESS_CHEST = new Checks.At(PadZone.INPUTS, 3, 0, Kit.ROW - 1);

    private static void antennas() {
        Def def = Def.of("antennas", StorageShowcase.NETWORKS, "Antennas", "Wireless, pairs");
        Def.Reason far = def.reason("far", "Expected the far terminal on the network over the antenna pair");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Open the terminal by the far antenna", "it reaches the main network over the pair",
                        Checks.when(pad -> {
                            NetworkState near = Checks.network(pad, Checks.HUB);
                            return near != null
                                    && near == Checks.network(pad, new Checks.At(PadZone.MACHINERY, 10, 0, 4));
                        }, pad -> far.of()))
                .step("Take the wireless terminal from the chest", "the chest is empty", Checks.act(pad -> {
                    if (pad.level().getBlockEntity(WIRELESS_CHEST.apply(pad)) instanceof Container chest) {
                        chest.clearContent();
                    }
                }, Checks.emptied(WIRELESS_CHEST))).step("Use it off the pad", "it opens the main network in range")
                .step("Point Jade at an antenna", "its pair and range")
                .items(() -> List.of(new ItemStack(SignalContent.ANTENNA_TIER_1.get(), 2),
                        new ItemStack(ExpansionContent.ANTENNA_MOUNT.get()),
                        new ItemStack(ExpansionContent.WIRELESS_ACCESS_MOUNT.get())))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 3, Site.cell(CellCasing.MEDIUM, CellContent.ITEM_TYPE.id()));
                    kit.stock(controller, StorageStations.COBBLE, 300);
                    kit.place(PadZone.OUTPUTS, 1, 0, Kit.ROW, ExpansionContent.WIRELESS_ACCESS_MOUNT.get(),
                            Direction.NORTH);
                    kit.place(PadZone.OUTPUTS, 3, 0, Kit.ROW, ExpansionContent.ANTENNA_MOUNT.get(), Direction.NORTH);
                    BlockPos near = kit.place(PadZone.INPUTS, 1, 0, Kit.ROW, SignalContent.ANTENNA_TIER_1.get(), null);
                    // Away from every cable and device of the network: the back corner of the platform.
                    BlockPos farAntenna = kit.place(PadZone.MACHINERY, 9, 0, 4, SignalContent.ANTENNA_TIER_1.get(),
                            null);
                    kit.place(PadZone.MACHINERY, 10, 0, 4, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    String refused = AntennaLinking.pair(kit.level, near, farAntenna);
                    if (refused != null) {
                        kit.warn("antennas not paired: " + refused);
                    }
                    ItemStack terminal = new ItemStack(SignalContent.WIRELESS_TERMINAL.get());
                    terminal.set(ModDataComponents.WIRELESS_LINK.get(),
                            GlobalPos.of(kit.level.dimension(), controller));
                    ItemEnergy.setInt(terminal, ModDataComponents.WIRELESS_ENERGY.get(),
                            WirelessTerminalItem.capacity());
                    kit.chest(PadZone.INPUTS, 3, 0, Kit.ROW - 1, terminal);
                    kit.frameOn(PadZone.INPUTS, 3, 0, Kit.ROW - 1,
                            new ItemStack(SignalContent.WIRELESS_TERMINAL.get()));
                    kit.marker(2, PadZone.MACHINERY, 10, 3);
                    kit.marker(3, PadZone.INPUTS, 2, Kit.ROW - 1);
                    kit.marker(5, PadZone.INPUTS, 1, Kit.ROW - 1);
                });
    }

    // P2P: a hopper feeds the item P2P's input (left); logs come out at the output (right).

    private static final Checks.At P2P_OUT_CHEST = new Checks.At(PadZone.OUTPUTS, 2, 0, Kit.ROW - 1);

    private static void p2p() {
        Def.of("p2p", StorageShowcase.NETWORKS, "P2P", "Logs over a pair")
                .step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Watch the hopper feeding the P2P input (left)", "logs arrive in the output's chest (right)",
                        Checks.holds(P2P_OUT_CHEST, () -> Items.OAK_LOG))
                .step("Point Jade at a P2P", "its role and frequency")
                .items(() -> List.of(new ItemStack(P2PContent.block(P2PKind.ITEM).get(), 2))).build(pad -> {
                    Kit kit = new Kit(pad);
                    kit.network();
                    P2PBlockEntity in = kit.entity(kit.place(PadZone.INPUTS, 1, 0, Kit.ROW,
                            P2PContent.block(P2PKind.ITEM).get(), Direction.NORTH), P2PBlockEntity.class);
                    P2PBlockEntity out = kit.entity(kit.place(PadZone.OUTPUTS, 2, 0, Kit.ROW,
                            P2PContent.block(P2PKind.ITEM).get(), Direction.NORTH), P2PBlockEntity.class);
                    if (in != null && out != null) {
                        in.endpoint().link(new P2PSettings(P2PRole.INPUT, 4242));
                        out.endpoint().link(new P2PSettings(P2PRole.OUTPUT, 4242));
                    }
                    kit.set(PadZone.INPUTS, 1, 0, Kit.ROW - 1, Blocks.HOPPER.defaultBlockState()
                            .setValue(BlockStateProperties.FACING_HOPPER, Direction.SOUTH));
                    kit.chest(PadZone.INPUTS, 1, 1, Kit.ROW - 1, new ItemStack(Items.OAK_LOG, 64));
                    kit.frameOn(PadZone.INPUTS, 1, 1, Kit.ROW - 1, new ItemStack(Items.OAK_LOG));
                    kit.chest(PadZone.OUTPUTS, 2, 0, Kit.ROW - 1);
                    kit.marker(2, PadZone.INPUTS, 0, Kit.ROW - 1);
                    kit.marker(3, PadZone.OUTPUTS, 1, Kit.ROW - 1);
                });
    }

    // Energy: a fuel generator on the network instead of a creative source, and energy cells for the rest.

    private static final int GENERATOR_DX = 2;
    private static final int[] ENERGY_CELL_DX = {7, 8, 9};

    private static void energy() {
        Def def = Def.of("energy", StorageShowcase.NETWORKS, "Energy", "Generator, cells");
        Def.Reason idle = def.reason("idle", "Expected the fuel generator to burn coal");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Watch the fuel generator", "it burns coal and fills the controller's buffer", Checks.when(
                        pad -> pad.blockEntity(
                                pad.pos(PadZone.MACHINERY, GENERATOR_DX, 0, Kit.MACHINE_DZ),
                                StorageMachineBlockEntity.class)
                                .map(generator -> generator.duration() > 0
                                        || generator.inputs().stack(0).getCount() < 64)
                                .orElse(false),
                        pad -> idle.of()))
                .step("Watch the energy cells", "they charge once the controller's buffer is full")
                .step("Point Jade at the generator", "MU/t it makes; the network's supply and demand")
                .step("Use the signal probe on a cable", "supply, demand and delivered MU/t")
                .step("Use the network analyzer on the controller", "energy lines: supply, demand, full in")
                .step("Take the coal out", "the controller and cells keep the network running")
                .items(() -> List.of(new ItemStack(ProbeContent.SIGNAL_PROBE.get()),
                        new ItemStack(NetworkContent.NETWORK_ANALYZER.get()), new ItemStack(Items.COAL, 64)))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    kit.network(false);
                    kit.machine(PadZone.MACHINERY, GENERATOR_DX, 0, Kit.MACHINE_DZ, Direction.NORTH,
                            MachineContent.FUEL_GENERATOR.get(), new ItemStack(Items.COAL, 64));
                    kit.frameOn(PadZone.MACHINERY, GENERATOR_DX, 0, Kit.MACHINE_DZ, new ItemStack(Items.COAL));
                    kit.place(PadZone.MACHINERY, ENERGY_CELL_DX[0], 0, Kit.MACHINE_DZ, EnergyContent.TIER_1.get(),
                            null);
                    kit.place(PadZone.MACHINERY, ENERGY_CELL_DX[1], 0, Kit.MACHINE_DZ, EnergyContent.TIER_2.get(),
                            null);
                    kit.place(PadZone.MACHINERY, ENERGY_CELL_DX[2], 0, Kit.MACHINE_DZ, EnergyContent.TIER_3.get(),
                            null);
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.marker(2, PadZone.MACHINERY, GENERATOR_DX, 1);
                    kit.marker(3, PadZone.MACHINERY, ENERGY_CELL_DX[1], 1);
                    kit.marker(1, PadZone.MACHINERY, Kit.HUB_DX, 1);
                });
    }
}
