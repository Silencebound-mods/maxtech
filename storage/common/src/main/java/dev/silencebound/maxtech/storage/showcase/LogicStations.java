package dev.silencebound.maxtech.storage.showcase;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.showcase.PadZone;
import dev.silencebound.maxtech.lib.api.showcase.StationPad;
import dev.silencebound.maxtech.lib.api.showcase.StepResult;
import dev.silencebound.maxtech.storage.cable.StorageCableBlock;
import dev.silencebound.maxtech.storage.cell.CellCasing;
import dev.silencebound.maxtech.storage.condition.ConditionContent;
import dev.silencebound.maxtech.storage.condition.ConditionSettings;
import dev.silencebound.maxtech.storage.condition.ConditionSwitchBlockEntity;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterContent;
import dev.silencebound.maxtech.storage.display.DisplayContent;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.template.Templates;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicContent;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.part.CablePart;
import dev.silencebound.maxtech.storage.part.CableParts;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.storage.sensor.SensorContent;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The stations of displays and logic: the display wall, the layout script and the Logic Controller. */
final class LogicStations {
    /**
     * The layout script on the script station's wall: every widget but the crafting ones, with rows and columns, within
     * the default limits of 24 lines and 32 placeholders and widgets.
     */
    static final String SCRIPT_TEXT = """
            #script
            text {amber}Layout script{/}{right}every widget
            row: big {count cobblestone} | eta {count cobblestone} | icon cobblestone
            row: sparkline {count cobblestone} | histogram {count cobblestone} {count iron_ingot}
            columns 3
              progress {count iron_ingot} 256
              bar {count redstone} 300
              ring {count diamond} 64
              gauge {count oak_planks} 512
              light {count diamond} 20 10
              stacked {count iron_ingot} {count redstone}
            ticker Cobblestone {count cobblestone}
            grid cobblestone iron_ingot
            table iron_ingot""";

    private LogicStations() {
    }

    static void register() {
        display();
        script();
        logic();
    }

    /** A wall of full displays facing north, {@code width} by {@code height}, from the zone position up and east. */
    static BlockPos wall(Kit kit, PadZone zone, int dx, int dz, int width, int height) {
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                kit.place(zone, dx + x, y, dz, DisplayContent.FULL.get(), Direction.NORTH);
            }
        }
        return kit.pos(zone, dx, 0, dz);
    }

    static void show(Kit kit, BlockPos first, DisplaySettings settings) {
        DisplayPanelBlockEntity panel = kit.entity(first, DisplayPanelBlockEntity.class);
        if (panel != null) {
            panel.applyToWall(settings);
        }
    }

    static Checks.At wallAt(PadZone zone, int dx, int dz) {
        return new Checks.At(zone, dx, 0, dz);
    }

    static boolean shows(StationPad pad, Checks.At at, DisplaySourceKind source) {
        return pad.blockEntity(at.apply(pad), DisplayPanelBlockEntity.class)
                .map(panel -> panel.settings().source() == source).orElse(false);
    }

    // Display: a wall graphing cobblestone and a condition switch that lights a lamp over 64 of it.

    private static final Checks.At DISPLAY_LAMP = new Checks.At(PadZone.INPUTS, 1, 0, Kit.ROW - 1);
    private static final Checks.At DISPLAY_WALL = wallAt(PadZone.MACHINERY, 7, Kit.MACHINE_DZ);

    private static void display() {
        Def def = Def.of("display", StorageShowcase.LOGIC, "Displays", "Graph and lamp");
        Def.Reason noGraph = def.reason("no_graph", "Expected the wall to show a cobblestone count");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Watch the condition switch (left)", "its lamp lights over 64 cobblestone",
                        Checks.lit(DISPLAY_LAMP))
                .step("Look at the display wall", "a line graph of cobblestone",
                        Checks.when(pad -> shows(pad, DISPLAY_WALL, DisplaySourceKind.ITEM_COUNT), pad -> noGraph.of()))
                .step("Right-click the wall", "its settings: source, mode, window").items(() -> List
                        .of(new ItemStack(DisplayContent.FULL.get(), 4), new ItemStack(ConditionContent.SWITCH.get())))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 3, StorageStations.itemCell(CellCasing.LARGE));
                    kit.stock(controller, StorageStations.COBBLE, 500);
                    BlockPos first = wall(kit, PadZone.MACHINERY, 7, Kit.MACHINE_DZ, 3, 2);
                    show(kit, first, DisplaySettings.DEFAULT.withMode(DisplayMode.LINE)
                            .withSource(DisplaySourceKind.ITEM_COUNT).withItem(StorageStations.COBBLE).withWindow(60));
                    ConditionSwitchBlockEntity condition = kit.entity(
                            kit.place(PadZone.INPUTS, 1, 0, Kit.ROW, ConditionContent.SWITCH.get(), null),
                            ConditionSwitchBlockEntity.class);
                    if (condition != null) {
                        condition.worker().setSettings(
                                ConditionSettings.DEFAULT.withItem(Optional.of(ItemKey.of(Items.COBBLESTONE)))
                                        .withAbove(true).withThreshold(64));
                    }
                    kit.set(PadZone.INPUTS, 1, 0, Kit.ROW - 1, Blocks.REDSTONE_LAMP.defaultBlockState());
                    kit.marker(2, PadZone.INPUTS, 0, Kit.ROW - 1);
                    kit.marker(3, PadZone.MACHINERY, 8, 1);
                });
    }

    // Script: a 7 by 4 wall running a layout script, with two port loops keeping counts moving.

    private static final int SCRIPT_HUB = 0;
    private static final Checks.At SCRIPT_WALL = wallAt(PadZone.MACHINERY, 2, Kit.MACHINE_DZ);

    private static void script() {
        Def def = Def.of("script", StorageShowcase.LOGIC, "Layout script", "Every widget");
        Def.Reason noScript = def.reason("no_script", "Expected the wall to run a layout script the editor accepts");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online(Kit.hubAt(SCRIPT_HUB)))
                .step("Look at the display wall", "rows, columns and every widget, counts moving", Checks.when(
                        pad -> pad.blockEntity(SCRIPT_WALL.apply(pad), DisplayPanelBlockEntity.class)
                                .map(panel -> panel.settings().template().startsWith("#script")
                                        && Templates.firstProblem(panel.settings().template()) == null)
                                .orElse(false),
                        pad -> noScript.of()))
                .step("Right-click the wall, open the script", "the editor lists the widgets")
                .step("Watch the sparkline and histogram", "the port loops keep cobblestone and iron moving")
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network(SCRIPT_HUB, true);
                    kit.drive(PadZone.MACHINERY, 10, StorageStations.itemCell(CellCasing.LARGE));
                    kit.stock(controller, StorageStations.COBBLE, 500);
                    kit.stock(controller, StorageStations.item(Items.IRON_INGOT), 128);
                    kit.stock(controller, StorageStations.item(Items.REDSTONE), 150);
                    kit.stock(controller, StorageStations.item(Items.DIAMOND), 12);
                    kit.stock(controller, StorageStations.item(Items.OAK_PLANKS), 256);
                    loop(kit, PadZone.OUTPUTS, Items.COBBLESTONE);
                    loop(kit, PadZone.INPUTS, Items.IRON_INGOT);
                    BlockPos first = wall(kit, PadZone.MACHINERY, 2, Kit.MACHINE_DZ, 7, 4);
                    show(kit, first, DisplaySettings.DEFAULT.withSource(DisplaySourceKind.POWER_STORED)
                            .withTemplate(SCRIPT_TEXT));
                    kit.marker(2, PadZone.MACHINERY, 5, 1);
                    kit.marker(4, PadZone.OUTPUTS, 0, Kit.ROW - 1);
                });
    }

    /** An export port, a hopper into a chest, and an import port that pulls the chest empty again. */
    private static void loop(Kit kit, PadZone zone, Item item) {
        PortBlockEntity export = kit.entity(kit.port(zone, 1), PortBlockEntity.class);
        if (export != null) {
            export.setMode(PortMode.EXPORT);
            export.filter().setItem(0, new ItemStack(item));
        }
        kit.set(zone, 1, 0, Kit.ROW - 1,
                Blocks.HOPPER.defaultBlockState().setValue(BlockStateProperties.FACING_HOPPER, Direction.EAST));
        kit.chest(zone, 2, 0, Kit.ROW - 1);
        kit.frameOn(zone, 2, 0, Kit.ROW - 1, new ItemStack(item));
        PortBlockEntity back = kit.entity(kit.port(zone, 2), PortBlockEntity.class);
        if (back != null) {
            back.setMode(PortMode.IMPORT);
        }
    }

    // Logic: a Logic Controller with eight graphs, labelled ports, a drive, condition switches and sensors.

    /** Outputs dx of the lever over the cable, behind the row between the two ports, so no lamp touches a lever. */
    private static final int LEVER_DX = 2;
    private static final Checks.At INTAKE = new Checks.At(PadZone.OUTPUTS, 3, 0, Kit.ROW);
    private static final Checks.At OUTBOX_CHEST = new Checks.At(PadZone.OUTPUTS, 1, 0, Kit.ROW - 1);
    private static final Checks.At OUTBOX_BUTTON = new Checks.At(PadZone.OUTPUTS, 1, 1, Kit.ROW);
    private static final Checks.At SENSED_CHEST = new Checks.At(PadZone.INPUTS, 1, 0, Kit.ROW - 1);
    private static final Checks.At LOGIC_LEVER = new Checks.At(PadZone.CONTROLS, 2, 1, Kit.ROW);
    private static final Checks.At CABLE_LEVER = new Checks.At(PadZone.OUTPUTS, LEVER_DX, 1, Kit.ROW + 1);
    private static final Checks.At LAMP = new Checks.At(PadZone.CONTROLS, 4, 1, Kit.ROW);
    private static final Checks.At LATCH_LAMP = new Checks.At(PadZone.CONTROLS, 0, 1, Kit.ROW);
    private static final int BANK_DX = 3;
    private static final Checks.At LOGIC = new Checks.At(PadZone.CONTROLS, 2, 0, Kit.ROW);
    private static final int CPU_DX = 7;
    private static final int CRAFTER_DX = 9;
    private static final int LIBRARY_DX = 10;

    static void pull(StationPad pad, BlockPos pos) {
        BlockState lever = pad.level().getBlockState(pos);
        if (lever.getBlock() instanceof LeverBlock block) {
            block.pull(lever, pad.level(), pos, null);
        }
    }

    private static void logic() {
        Def def = Def.of("logic", StorageShowcase.LOGIC, "Logic", "Eight graphs");
        Def.Reason intakeOff = def.reason("intake_off", "Expected the lever to turn the intake port on");
        Def.Reason outbox = def.reason("outbox", "Expected 16 cobblestone in the outbox chest");
        Def.Reason chestNotice = def.reason("chest_notice", "Expected the sensed chest's notice on the network");
        Def.Reason sticksNotice = def.reason("sticks_notice", "Expected the \"Sticks are ready\" notice");
        Def.Reason noGraphs = def.reason("no_graphs", "Expected the Logic Controller to run its eight graphs");
        def.step(
                "Walk up to the pad", "the controller is online; the Logic Controller runs eight graphs", Checks
                        .when(pad -> pad.blockEntity(LOGIC.apply(pad), LogicControllerBlockEntity.class)
                                .map(logic -> logic.worker().size() == LogicExamples.NAMES.size()).orElse(false),
                                pad -> noGraphs.of()))
                .step("Flip the lever on the Logic Controller", "port \"intake\" turns on, \"bank\" gets priority 15",
                        Checks.act(pad -> pull(pad, LOGIC_LEVER.apply(pad)),
                                Checks.when(
                                        pad -> pad.blockEntity(INTAKE.apply(pad), PortBlockEntity.class)
                                                .map(port -> !port.switchedOff()).orElse(false),
                                        pad -> intakeOff.of())))
                .step("Then wait", "over 100 cobblestone lights the lamp", Checks.lit(LAMP))
                .step("Press the button on port \"outbox\"", "16 cobblestone in its chest", Checks.act(pad -> {
                    BlockPos at = OUTBOX_BUTTON.apply(pad);
                    BlockState button = pad.level().getBlockState(at);
                    if (button.getBlock() instanceof ButtonBlock block) {
                        block.press(button, pad.level(), at, null);
                    }
                }, Checks.when(pad -> pad.level().getBlockEntity(OUTBOX_CHEST.apply(pad)) instanceof Container chest
                        && chest.countItem(Items.COBBLESTONE) >= 16, pad -> outbox.of())))
                .step("Put 13 items into the sensed chest (left)", "a notice on the wall, in the log and chat",
                        Checks.act(pad -> {
                            if (pad.level().getBlockEntity(SENSED_CHEST.apply(pad)) instanceof Container chest) {
                                chest.setItem(1, new ItemStack(Items.DIRT, 20));
                                chest.setChanged();
                            }
                        }, Checks.when(pad -> Checks.noticed(pad, Checks.HUB, LogicExamples.CHEST_FULL),
                                pad -> chestNotice.of())))
                .step("Flip the lever over the cable (right, behind) three times", "the latch lamp lights",
                        (pad, ticks) -> {
                            // Five pulls, five ticks apart, make three flips on.
                            if (ticks % 5 == 0 && ticks <= 20) {
                                pull(pad, CABLE_LEVER.apply(pad));
                            }
                            return ticks <= 20 ? StepResult.waiting() : Checks.lit(LATCH_LAMP).check(pad, ticks - 21);
                        })
                .step("Watch the notice wall (right)", "\"Sticks are ready\", with a toast",
                        Checks.when(pad -> Checks.noticed(pad, Checks.HUB, LogicExamples.STICKS_READY),
                                pad -> sticksNotice.of()))
                .step("Open the Logic Controller's editor", "it scales; live values and the why line")
                .step("Open \"intake\" and look with Jade", "label tab, \"Turned off by logic\", label colours")
                .items(() -> List.of(new ItemStack(LogicContent.CONTROLLER.get()),
                        new ItemStack(SensorContent.SENSOR.get()), new ItemStack(SensorContent.SENSOR_PART_ITEM.get())))
                .build(LogicStations::buildLogic);
    }

    private static void buildLogic(StationPad pad) {
        Kit kit = new Kit(pad);
        BlockPos controller = kit.network();
        // An export port with an empty filter moves nothing on its own: only the move graph uses it.
        PortBlockEntity outbox = kit.entity(kit.port(PadZone.OUTPUTS, 1), PortBlockEntity.class);
        if (outbox != null) {
            outbox.setMode(PortMode.EXPORT);
            outbox.setLabel(DeviceLabel.of("outbox", DyeColor.ORANGE));
        }
        kit.chest(PadZone.OUTPUTS, 1, 0, Kit.ROW - 1);
        kit.attached(PadZone.OUTPUTS, 1, 1, Kit.ROW, Blocks.STONE_BUTTON, AttachFace.FLOOR);
        PortBlockEntity intake = kit.entity(kit.port(PadZone.OUTPUTS, 3), PortBlockEntity.class);
        if (intake != null) {
            intake.setMode(PortMode.IMPORT);
            intake.setLabel(DeviceLabel.of("intake", DyeColor.LIME));
            // Off from the start, as its graph keeps it while the lever is off, so the chest stays full until then.
            intake.setSwitchedOff(true);
        }
        kit.chest(PadZone.OUTPUTS, 3, 0, Kit.ROW - 1, new ItemStack(Items.COBBLESTONE, 64));
        kit.frameOn(PadZone.OUTPUTS, 3, 0, Kit.ROW - 1, new ItemStack(Items.COBBLESTONE));
        BlockEntity sensor = kit.level
                .getBlockEntity(kit.place(PadZone.INPUTS, 1, 0, Kit.ROW, SensorContent.SENSOR.get(), Direction.NORTH));
        if (sensor instanceof NetworkDevice device) {
            device.setLabel(DeviceLabel.of("chest sensor", DyeColor.LIGHT_BLUE));
        } else {
            kit.warn("no sensor in the inputs row");
        }
        kit.chest(PadZone.INPUTS, 1, 0, Kit.ROW - 1, new ItemStack(Items.COBBLESTONE, 20));
        BlockPos notices = wall(kit, PadZone.INPUTS, 2, Kit.ROW, 2, 1);
        show(kit, notices, DisplaySettings.DEFAULT.withSource(DisplaySourceKind.LOGIC_NOTICES));
        // Controls: the latch lamp's switch, the Logic Controller with its lever, the terminal and the lamp. The lever
        // over a cable stands behind the outputs row, so no lamp touches a lever.
        kit.logicSwitch(PadZone.CONTROLS, 0, 0, Kit.ROW, "latch lamp", DyeColor.RED);
        LogicControllerBlockEntity logic = kit.entity(
                kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, LogicContent.CONTROLLER.get(), Direction.NORTH),
                LogicControllerBlockEntity.class);
        kit.attached(PadZone.CONTROLS, 2, 1, Kit.ROW, Blocks.LEVER, AttachFace.FLOOR);
        // A lever hanging from a block over the cable; the sensor part on the cable's top face reads it.
        kit.cable(PadZone.OUTPUTS, LEVER_DX, 0, Kit.ROW, 4);
        kit.cable(PadZone.OUTPUTS, LEVER_DX, 0, Kit.ROW + 1, 4);
        kit.set(PadZone.OUTPUTS, LEVER_DX, 2, Kit.ROW + 1, Blocks.POLISHED_ANDESITE.defaultBlockState());
        kit.attached(PadZone.OUTPUTS, LEVER_DX, 1, Kit.ROW + 1, Blocks.LEVER, AttachFace.CEILING);
        kit.part(PadZone.OUTPUTS, LEVER_DX, 0, Kit.ROW + 1, Direction.UP, SensorContent.SENSOR_PART,
                new ItemStack(SensorContent.SENSOR_PART_ITEM.get()));
        CableParts parts = StorageCableBlock.parts(kit.level, kit.pos(PadZone.OUTPUTS, LEVER_DX, 0, Kit.ROW + 1));
        CablePart part = parts == null ? null : parts.part(Direction.UP);
        if (part != null) {
            part.setLabel(DeviceLabel.of("lever sensor", DyeColor.CYAN));
        }
        kit.logicSwitch(PadZone.CONTROLS, 4, 0, Kit.ROW, "lamp", DyeColor.YELLOW);
        kit.place(PadZone.CONTROLS, 3, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
        // Machinery: the drive "bank", a CPU and a Crafter with the Recipe Library for sticks.
        DriveBlockEntity bank = kit.drive(PadZone.MACHINERY, BANK_DX, StorageStations.itemCell(CellCasing.LARGE));
        if (bank != null) {
            bank.setLabel(DeviceLabel.of("bank", DyeColor.PURPLE));
        }
        kit.cpu(PadZone.MACHINERY, CPU_DX, 0, Kit.MACHINE_DZ);
        kit.place(PadZone.MACHINERY, CRAFTER_DX, 0, Kit.MACHINE_DZ, CrafterContent.CRAFTER.get(), Direction.NORTH);
        kit.library(PadZone.MACHINERY, LIBRARY_DX, 0, Kit.MACHINE_DZ, Direction.SOUTH, () -> List.of(Site.STICKS));
        kit.stock(controller, StorageStations.COBBLE, 50);
        kit.stock(controller, StorageStations.item(Items.OAK_PLANKS), 256);
        if (logic != null) {
            Later.graphs(kit.level, logic.getBlockPos(), LogicExamples.NAMES, LogicExamples.graphs());
        }
        kit.marker(2, PadZone.CONTROLS, 2, 0);
        kit.marker(3, PadZone.CONTROLS, 4, 0);
        kit.marker(4, PadZone.OUTPUTS, 0, Kit.ROW - 1);
        kit.marker(5, PadZone.INPUTS, 0, Kit.ROW - 1);
        kit.marker(6, PadZone.OUTPUTS, LEVER_DX, Kit.ROW + 2);
        kit.marker(7, PadZone.INPUTS, 3, Kit.ROW - 1);
    }
}
