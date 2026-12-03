package dev.silencebound.maxtech.storage.showcase;

import dev.silencebound.maxtech.lib.api.showcase.PadZone;
import dev.silencebound.maxtech.storage.cell.CellCasing;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.world.WorldContent;
import dev.silencebound.maxtech.storage.world.WorldDeviceBlockEntity;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** The stations of ports and world devices. Server thread for the builds and checks. */
final class DeviceStations {
    private DeviceStations() {
    }

    static void register() {
        ports();
        world();
    }

    // Ports: a block port and a port part importing from chests, an interface stocking cobblestone.

    private static final Checks.At BLOCK_PORT_CHEST = new Checks.At(PadZone.INPUTS, 1, 0, Kit.ROW - 1);
    private static final Checks.At PART_CHEST = new Checks.At(PadZone.OUTPUTS, 1, 0, Kit.ROW - 1);

    private static void ports() {
        Def.of("ports", StorageShowcase.DEVICES, "Ports", "Ports, interface")
                .step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Watch the block port (left)", "the chest in front of it empties",
                        Checks.emptied(BLOCK_PORT_CHEST))
                .step("Watch the port part on the cable (right)", "the iron chest empties", Checks.emptied(PART_CHEST))
                .step("Open the interface (far left)", "it keeps 16 cobblestone stocked")
                .items(() -> List.of(new ItemStack(PortContent.PORT.get()),
                        new ItemStack(PortContent.PORT_PART_ITEM.get()),
                        new ItemStack(InterfaceContent.INTERFACE.get())))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 3, StorageStations.itemCell(CellCasing.LARGE));
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.stock(controller, StorageStations.COBBLE, 500);
                    PortBlockEntity port = kit.entity(kit.port(PadZone.INPUTS, 1), PortBlockEntity.class);
                    if (port != null) {
                        port.setMode(PortMode.IMPORT);
                    }
                    kit.chest(PadZone.INPUTS, 1, 0, Kit.ROW - 1, new ItemStack(Items.COBBLESTONE, 16),
                            new ItemStack(Items.ANDESITE, 16));
                    kit.frameOn(PadZone.INPUTS, 1, 0, Kit.ROW - 1, new ItemStack(Items.ANDESITE));
                    // The port part on the north face of a cable over the floor's cross bar.
                    kit.cable(PadZone.OUTPUTS, 1, 0, Kit.ROW, 4);
                    kit.part(PadZone.OUTPUTS, 1, 0, Kit.ROW, Direction.NORTH, PortContent.PORT_PART,
                            new ItemStack(PortContent.PORT_PART_ITEM.get()));
                    kit.chest(PadZone.OUTPUTS, 1, 0, Kit.ROW - 1, new ItemStack(Items.IRON_INGOT, 16));
                    kit.frameOn(PadZone.OUTPUTS, 1, 0, Kit.ROW - 1, new ItemStack(Items.IRON_INGOT));
                    // The interface faces away from its chest, which takes what it stocks.
                    InterfaceBlockEntity iface = kit.entity(
                            kit.place(PadZone.INPUTS, 3, 0, Kit.ROW, InterfaceContent.INTERFACE.get(), Direction.SOUTH),
                            InterfaceBlockEntity.class);
                    if (iface != null) {
                        iface.worker().config().setItem(0, new ItemStack(Items.COBBLESTONE, 16));
                    }
                    kit.chest(PadZone.INPUTS, 3, 0, Kit.ROW - 1);
                    kit.marker(2, PadZone.INPUTS, 0, Kit.ROW - 1);
                    kit.marker(3, PadZone.OUTPUTS, 2, Kit.ROW - 1);
                    kit.marker(4, PadZone.INPUTS, 2, Kit.ROW - 1);
                });
    }

    // World devices: a placer, a breaker and a collector.

    private static void world() {
        Def def = Def.of("world", StorageShowcase.DEVICES, "World devices", "Place and break");
        Def.Reason idle = def.reason("idle", "Expected cobblestone placed and the stone broken");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Watch the placer (right) and the breaker with its collector (left)",
                        "cobblestone placed, the stone broken and collected",
                        Checks.when(pad -> pad.level().getBlockState(pad.pos(PadZone.OUTPUTS, 2, 0, Kit.ROW - 1))
                                .is(Blocks.COBBLESTONE)
                                && pad.level().getBlockState(pad.pos(PadZone.INPUTS, 1, 0, Kit.ROW - 1)).isAir(),
                                pad -> idle.of()))
                .step("Open the placer", "its filter holds cobblestone; it runs on its own")
                .items(() -> List.of(new ItemStack(WorldContent.PLACER.get()),
                        new ItemStack(WorldContent.BREAKER.get()), new ItemStack(WorldContent.COLLECTOR.get()),
                        new ItemStack(Items.STONE, 16)))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 3, StorageStations.itemCell(CellCasing.LARGE));
                    kit.stock(controller, StorageStations.COBBLE, 200);
                    // Continuous mode (1); in pulse mode (0) they wait for a redstone edge nothing here gives.
                    WorldDeviceBlockEntity placer = kit.entity(
                            kit.place(PadZone.OUTPUTS, 2, 0, Kit.ROW, WorldContent.PLACER.get(), Direction.NORTH),
                            WorldDeviceBlockEntity.class);
                    if (placer != null) {
                        placer.worker().filter().setItem(0, new ItemStack(Items.COBBLESTONE));
                        placer.worker().setMode(1);
                    }
                    WorldDeviceBlockEntity breaker = kit.entity(
                            kit.place(PadZone.INPUTS, 1, 0, Kit.ROW, WorldContent.BREAKER.get(), Direction.NORTH),
                            WorldDeviceBlockEntity.class);
                    if (breaker != null) {
                        breaker.worker().setMode(1);
                    }
                    kit.set(PadZone.INPUTS, 1, 0, Kit.ROW - 1, Blocks.STONE.defaultBlockState());
                    kit.place(PadZone.INPUTS, 2, 0, Kit.ROW, WorldContent.COLLECTOR.get(), Direction.NORTH);
                    kit.marker(2, PadZone.INPUTS, 2, Kit.ROW - 1);
                    kit.marker(3, PadZone.OUTPUTS, 1, Kit.ROW - 1);
                });
    }
}
