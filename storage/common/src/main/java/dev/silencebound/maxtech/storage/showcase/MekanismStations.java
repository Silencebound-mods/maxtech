package dev.silencebound.maxtech.storage.showcase;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.showcase.PadZone;
import dev.silencebound.maxtech.lib.api.showcase.StationPad;
import dev.silencebound.maxtech.lib.api.showcase.StepCheck;
import dev.silencebound.maxtech.lib.api.showcase.StepResult;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.ResourceLookup;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.cable.StorageCableBlock;
import dev.silencebound.maxtech.storage.cell.CellCasing;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.cell.ResourceGhostItem;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.logic.controller.LogicContent;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.ResourcePicks;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.network.StorageNetworks;
import dev.silencebound.maxtech.storage.part.CablePart;
import dev.silencebound.maxtech.storage.part.CableParts;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortDevice;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.storage.storageblock.StorageBlockContent;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingTerminalContent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

/**
 * The Mekanism stations: Storage with Mekanism's chemicals. They list only with Mekanism loaded; its blocks, items and
 * chemicals are found by registry id and its machines set up through their saved form, so no Mekanism class loads.
 * Machines stand on the platform, each run by a creative energy cube on top, with port parts on cables beside them.
 * Server thread for the builds and checks.
 */
final class MekanismStations {
    static final String MOD = "mekanism";
    /**
     * Mekanism's charged creative energy cube with every side an ejecting output, as its creative tab holds it
     * (Mekanism 10.7 for 1.21.1); a cube placed without it is empty and never fills.
     */
    private static final String CUBE = "{id:\"mekanism:creative_energy_cube\",count:1,components:{"
            + "\"mekanism:energy\":{energy_containers:[L;9223372036854775807L]},\"mekanism:side_config\":{config:{"
            + "energy:{eject:1b,side:{back:\"output\",bottom:\"output\",front:\"output\",left:\"output\","
            + "right:\"output\",top:\"output\"}},items:{side:{back:\"input\",bottom:\"input\",front:\"output\","
            + "left:\"input\",right:\"input\",top:\"input\"}}}}}}";
    /**
     * Mekanism's saved side configuration: {@code component_config.config<type>} holds a data type per side in the
     * order front, left, right, back, top, bottom, and {@code eject<type>} whether it pushes out. Type 2 is chemicals;
     * data types 1 input, 4 output, 7 input and output.
     */
    private static final int CHEMICALS = 2;
    private static final int INPUT = 1;
    private static final int OUTPUT = 4;
    private static final int INPUT_OUTPUT = 7;
    /** Hydrogen at which the display station's lamp lights, and under which it goes out again. */
    static final long LAMP_ON = 10_000;
    static final long LAMP_OFF = 8_000;
    /** What the fuel station's export port keeps in the reactor fuel tank, in mB. */
    static final int FUEL_KEPT = 4_000;
    /** The crafting station's job, in mB of hydrogen chloride: five batches. */
    static final long JOB = 500;
    static final String LAMP_GRAPH = "Lamp over 10,000 hydrogen";
    /** Machinery dx of a station's machine on the platform, in front of the cable row. */
    private static final int MACHINE_DX = 8;

    private MekanismStations() {
    }

    static void register() {
        cells();
        separator();
        bus();
        terminal();
        crafting();
        display();
        radioactive();
        ore();
        fuel();
        universal();
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD, path);
    }

    /** Mekanism's chemical {@code path} as a storable key; empty without Mekanism. */
    static Optional<StoredKey<?>> chemical(String path) {
        return ResourcePicks.otherById(id(path));
    }

    static Optional<Block> block(String path) {
        return BuiltInRegistries.BLOCK.getOptional(id(path));
    }

    static Optional<Item> item(String path) {
        return BuiltInRegistries.ITEM.getOptional(id(path));
    }

    private static ItemStack chemicalCell(CellCasing casing) {
        return Site.cell(casing, MaxtechStorage.id("chemical"));
    }

    private static Def station(String id, String title, String line) {
        return Def.of("mekanism_" + id, StorageShowcase.MEKANISM, title, line).requires(MOD);
    }

    /** Empty basic chemical tanks to give, and {@code more}. */
    private static List<ItemStack> tanks(int count, ItemStack... more) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack stack : more) {
            if (!stack.isEmpty()) {
                out.add(stack);
            }
        }
        item("basic_chemical_tank").ifPresent(tank -> {
            for (int i = 0; i < count; i++) {
                out.add(new ItemStack(tank));
            }
        });
        return out;
    }

    private static void stock(Kit kit, BlockPos controller, String path, long amount) {
        Optional<StoredKey<?>> key = chemical(path);
        if (key.isPresent()) {
            kit.stock(controller, key.get(), amount);
        } else {
            kit.warn("no chemical mekanism:" + path);
        }
    }

    /** The network holds at least {@code amount} mB of chemical {@code path}. */
    private static StepCheck atLeast(String path, long amount) {
        return (pad, ticks) -> {
            Optional<StoredKey<?>> key = chemical(path);
            return key.isEmpty()
                    ? StepResult.fail(Component.translatable(Checks.NO_RESOURCE, "mekanism:" + path))
                    : Checks.atLeast(key.get(), amount).check(pad, ticks);
        };
    }

    /** Waits for {@code from} mB of {@code path}, takes {@code amount} out and passes once it is under {@code from}. */
    private static StepCheck takeOut(String path, long from, long amount) {
        // Looked up when the check runs: Mekanism's chemicals are not registered yet when the stations are.
        @Nullable
        StepCheck[] check = {null};
        return (pad, ticks) -> {
            StepCheck current = check[0];
            if (ticks == 0 || current == null) {
                Optional<StoredKey<?>> key = chemical(path);
                if (key.isEmpty()) {
                    return StepResult.fail(Component.translatable(Checks.NO_RESOURCE, "mekanism:" + path));
                }
                current = StorageStations.takeOut(key.get(), from, amount);
                check[0] = current;
            }
            return current.check(pad, ticks);
        };
    }

    /** Puts {@code amount} mB of {@code path} into the network, as clicking the terminal with a full tank does. */
    private static void give(StationPad pad, String path, long amount) {
        Optional<StoredKey<?>> key = chemical(path);
        NetworkState network = Checks.network(pad, Checks.HUB);
        if (key.isEmpty() || network == null) {
            return;
        }
        try (Transaction transaction = Transaction.openRoot()) {
            network.insert(key.get(), amount, transaction);
            transaction.commit();
        }
    }

    // Placing Mekanism's blocks.

    /**
     * Places Mekanism's {@code path} at the zone position facing {@code facing} with the sides a player's placement
     * gives it (its item's defaults); returns the position.
     */
    private static BlockPos machine(Kit kit, PadZone zone, int dx, int dy, int dz, String path, Direction facing) {
        return place(kit, kit.pos(zone, dx, dy, dz), path, facing, null);
    }

    private static BlockPos place(Kit kit, BlockPos pos, String path, Direction facing, @Nullable ItemStack stack) {
        Optional<Block> block = block(path);
        if (block.isEmpty()) {
            kit.warn("no block mekanism:" + path);
            return pos;
        }
        BlockState state = block.get().defaultBlockState();
        Property<?> property = block.get().getStateDefinition().getProperty("facing");
        if (property instanceof DirectionProperty direction && direction.getPossibleValues().contains(facing)) {
            state = state.setValue(direction, facing);
        }
        kit.level.setBlockAndUpdate(pos, state);
        BlockEntity entity = kit.level.getBlockEntity(pos);
        if (entity == null) {
            kit.warn("no block entity for mekanism:" + path + " at " + pos.toShortString());
        } else {
            entity.applyComponentsFromItemStack(stack != null ? stack : new ItemStack(block.get()));
        }
        return pos;
    }

    /** A charged creative energy cube at the zone position pushing energy out of every side. */
    private static void power(Kit kit, PadZone zone, int dx, int dy, int dz) {
        BlockPos pos = kit.pos(zone, dx, dy, dz);
        try {
            ItemStack cube = ItemStack.parseOptional(kit.level.registryAccess(), TagParser.parseTag(CUBE));
            if (cube.isEmpty()) {
                kit.warn("no creative energy cube");
                return;
            }
            place(kit, pos, "creative_energy_cube", Direction.NORTH, cube);
        } catch (CommandSyntaxException e) {
            kit.warn("creative energy cube: " + e.getMessage());
        }
    }

    /**
     * A port part on {@code face} of a new tier-4 cable at the zone position, in {@code mode}; null (with a warning)
     * when it was not placed.
     */
    private static @Nullable PortDevice port(Kit kit, PadZone zone, int dx, int dy, int dz, Direction face,
            PortMode mode) {
        kit.cable(zone, dx, dy, dz, 4);
        kit.part(zone, dx, dy, dz, face, PortContent.PORT_PART, new ItemStack(PortContent.PORT_PART_ITEM.get()));
        CableParts parts = StorageCableBlock.parts(kit.level, kit.pos(zone, dx, dy, dz));
        CablePart part = parts == null ? null : parts.part(face);
        if (part instanceof PortDevice port) {
            port.setMode(mode);
            return port;
        }
        kit.warn("no port part at " + kit.pos(zone, dx, dy, dz).toShortString());
        return null;
    }

    /**
     * Sets the block's sides for transmission {@code type} to {@code sides} (front, left, right, back, top, bottom) and
     * its pushing out to {@code eject}, through its saved form as Mekanism's configurator would.
     */
    private static void sides(Kit kit, BlockPos pos, int type, int[] sides, boolean eject) {
        BlockEntity entity = kit.level.getBlockEntity(pos);
        if (entity == null) {
            kit.warn("no block entity to configure at " + pos.toShortString());
            return;
        }
        CompoundTag tag = entity.saveWithFullMetadata(kit.level.registryAccess());
        CompoundTag config = tag.getCompound("component_config");
        config.putIntArray("config" + type, sides);
        config.putBoolean("eject" + type, eject);
        tag.put("component_config", config);
        entity.loadWithComponents(tag, kit.level.registryAccess());
        entity.setChanged();
    }

    /** Puts {@code amount} mB of the chemical {@code path} into the block at {@code pos} through its {@code side}. */
    private static void fill(Kit kit, BlockPos pos, Direction side, String path, long amount) {
        Optional<StoredKey<?>> key = chemical(path);
        if (key.isEmpty()) {
            kit.warn("no chemical mekanism:" + path);
            return;
        }
        long moved = StorageStations.insert(kit.level, pos, side, key.get(), amount);
        if (moved < amount) {
            kit.warn("the tank at " + pos.toShortString() + " took " + moved + " of " + amount + " mB " + path);
        }
    }

    /** A basic chemical tank item holding {@code amount} mB of {@code path}; an empty stack without the tank. */
    private static ItemStack filledTank(String path, long amount) {
        Optional<Item> tank = item("basic_chemical_tank");
        Optional<StoredKey<?>> key = chemical(path);
        if (tank.isEmpty() || key.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(tank.get());
        // Mekanism limits how much a tank item takes per insert.
        long moved = 0;
        for (int i = 0; i < 64 && moved < amount; i++) {
            long step = fillItem(stack, key.get(), amount - moved);
            if (step <= 0) {
                break;
            }
            moved += step;
        }
        return stack;
    }

    @SuppressWarnings("unchecked") // the key is of the type its storage is looked up for
    private static <K> long fillItem(ItemStack stack, StoredKey<?> key, long amount) {
        Optional<ResourceLookup<K>> lookup = Platform.get().transfer().kind((ResourceType<K>) key.type());
        Optional<ResourceStorage<K>> storage = lookup.flatMap(found -> found.item(stack));
        if (storage.isEmpty()) {
            return 0;
        }
        try (Transaction transaction = Transaction.openRoot()) {
            long moved = storage.get().insert((K) key.key(), amount, transaction);
            transaction.commit();
            return moved;
        }
    }

    /** The faces of the block at {@code pos} that let {@code key}'s type in, in {@link Direction} order. */
    @SuppressWarnings("unchecked") // as above
    private static <K> List<Direction> faces(Kit kit, BlockPos pos, @Nullable StoredKey<?> key) {
        List<Direction> out = new ArrayList<>();
        if (key == null) {
            return out;
        }
        Optional<ResourceLookup<K>> lookup = Platform.get().transfer().kind((ResourceType<K>) key.type());
        int mask = lookup.map(found -> found.faces(kit.level, pos, true)).orElse(0);
        for (Direction side : Direction.values()) {
            if (mask != -1 && (mask & 1 << side.get3DDataValue()) != 0) {
                out.add(side);
            }
        }
        return out;
    }

    // The stations.

    private static void cells() {
        station("cells", "Chemical cells", "Tiers of cells")
                .step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Open the terminal, click hydrogen with an empty tank", "the tank fills; hydrogen drops",
                        takeOut("hydrogen", 64_000, 1_000))
                .step("Point Jade at the drives", "each cell's chemicals and bytes")
                .step("Pull a chemical cell", "its chemicals leave the terminal").items(() -> tanks(4)).build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 2, chemicalCell(CellCasing.SMALL), chemicalCell(CellCasing.MEDIUM),
                            chemicalCell(CellCasing.LARGE), chemicalCell(CellCasing.BULK));
                    kit.drive(PadZone.MACHINERY, 8, StorageStations.itemCell(CellCasing.LARGE),
                            StorageStations.fluidCell(CellCasing.LARGE), chemicalCell(CellCasing.LARGE));
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    stock(kit, controller, "hydrogen", 64_000);
                    stock(kit, controller, "oxygen", 32_000);
                    stock(kit, controller, "chlorine", 16_000);
                    stock(kit, controller, "sulfuric_acid", 8_000);
                    stock(kit, controller, "ethene", 8_000);
                    stock(kit, controller, "brine", 4_000);
                    kit.stock(controller, StorageStations.COBBLE, 256);
                    kit.stock(controller, StorageKeys.of(FluidKey.of(Fluids.WATER)), 8_000);
                    kit.marker(2, PadZone.CONTROLS, 2, 0);
                    kit.marker(3, PadZone.MACHINERY, 2, 1);
                });
    }

    /**
     * A machine on the platform in front of the cable row at machinery dx {@code dx}, a cube on top, a cable behind it
     * (port part facing it in {@code backMode}, or none) and a cable on each side joined to the row.
     */
    private static BlockPos platformMachine(Kit kit, int dx, String path, Direction facing) {
        BlockPos machine = machine(kit, PadZone.MACHINERY, dx, 0, Kit.MACHINE_DZ - 1, path, facing);
        power(kit, PadZone.MACHINERY, dx, 1, Kit.MACHINE_DZ - 1);
        return machine;
    }

    /**
     * The separator faces north (Mekanism's default sides: hydrogen out on its left, east; oxygen out on its right,
     * west; water in anywhere): an export port behind it feeds water, import ports either side take the gases.
     */
    private static void separator() {
        station("separator", "Separator", "Water to gases")
                .step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Watch the separator", "hydrogen arrives in the network", atLeast("hydrogen", 1))
                .step("Keep watching", "oxygen arrives too", atLeast("oxygen", 1))
                .step("Open the terminal", "water drops, the gases rise").build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 2, Site.cell(CellCasing.BULK, CellContent.FLUID_TYPE.id()),
                            chemicalCell(CellCasing.BULK), chemicalCell(CellCasing.BULK));
                    platformMachine(kit, MACHINE_DX, "electrolytic_separator", Direction.NORTH);
                    PortDevice water = port(kit, PadZone.MACHINERY, MACHINE_DX, 0, Kit.MACHINE_DZ, Direction.NORTH,
                            PortMode.EXPORT);
                    if (water != null) {
                        water.filter().setItem(0, new ItemStack(Items.WATER_BUCKET));
                    }
                    kit.cable(PadZone.MACHINERY, MACHINE_DX - 1, 0, Kit.MACHINE_DZ, 4);
                    kit.cable(PadZone.MACHINERY, MACHINE_DX + 1, 0, Kit.MACHINE_DZ, 4);
                    port(kit, PadZone.MACHINERY, MACHINE_DX + 1, 0, Kit.MACHINE_DZ - 1, Direction.WEST,
                            PortMode.IMPORT);
                    port(kit, PadZone.MACHINERY, MACHINE_DX - 1, 0, Kit.MACHINE_DZ - 1, Direction.EAST,
                            PortMode.IMPORT);
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.stock(controller, StorageKeys.of(FluidKey.of(Fluids.WATER)), 64_000);
                    kit.marker(2, PadZone.MACHINERY, MACHINE_DX, 0);
                    kit.marker(4, PadZone.CONTROLS, 2, 0);
                });
    }

    /** A port in storage mode on a chemical tank of ethene, the tank open both ways on that side. */
    private static void bus() {
        station("bus", "Bus on a tank", "Lists its ethene")
                .step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Open the terminal", "the tank's ethene is listed", atLeast("ethene", 16_000))
                .step("Fill an empty tank from the ethene", "the tank block gives it", takeOut("ethene", 16_000, 1_000))
                .step("Point Jade at the tank block", "less ethene than before").items(() -> tanks(2)).build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 2, chemicalCell(CellCasing.MEDIUM));
                    BlockPos tank = machine(kit, PadZone.MACHINERY, MACHINE_DX, 0, Kit.MACHINE_DZ - 1,
                            "basic_chemical_tank", Direction.NORTH);
                    // Every side in and out, and no pushing: the bus both stores into the tank and takes from it.
                    sides(kit, tank, CHEMICALS, new int[]{INPUT_OUTPUT, INPUT_OUTPUT, INPUT_OUTPUT, INPUT_OUTPUT,
                            INPUT_OUTPUT, INPUT_OUTPUT}, false);
                    fill(kit, tank, Direction.SOUTH, "ethene", 16_000);
                    port(kit, PadZone.MACHINERY, MACHINE_DX, 0, Kit.MACHINE_DZ, Direction.NORTH, PortMode.STORAGE);
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    stock(kit, controller, "hydrogen", 4_000);
                    kit.marker(2, PadZone.CONTROLS, 2, 0);
                    kit.marker(4, PadZone.MACHINERY, MACHINE_DX - 1, 1);
                });
    }

    /** A terminal on chemicals; the player gets a full brine tank and empty ones. */
    private static void terminal() {
        station("terminal", "Terminal types", "Tick Chemicals")
                .step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Open the terminal's types tab", "tick Chemicals only: only chemicals listed")
                .step("Click the terminal with the full brine tank", "brine shows up in the network",
                        Checks.act(pad -> give(pad, "brine", 8_000), atLeast("brine", 1)))
                .step("Shift-click a full tank into the terminal", "its chemical goes into the network")
                .items(() -> tanks(3, filledTank("brine", 8_000))).build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 2, chemicalCell(CellCasing.LARGE), chemicalCell(CellCasing.LARGE),
                            StorageStations.itemCell(CellCasing.LARGE));
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    stock(kit, controller, "hydrogen", 32_000);
                    stock(kit, controller, "oxygen", 16_000);
                    stock(kit, controller, "chlorine", 16_000);
                    stock(kit, controller, "hydrogen_chloride", 8_000);
                    stock(kit, controller, "ethene", 8_000);
                    stock(kit, controller, "sodium", 4_000);
                    kit.stock(controller, StorageStations.COBBLE, 256);
                    kit.marker(2, PadZone.CONTROLS, 2, 0);
                });
    }

    /**
     * An interface feeding a chemical infuser hydrogen and chlorine, each into a face the infuser takes it on, and
     * taking the hydrogen chloride from the infuser's front, which faces the interface; the Recipe Book holds the
     * recipe with each input's face. A job starts once the network is up.
     */
    private static void crafting() {
        station("crafting", "Infuser crafting", "Recipe with faces")
                .step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Open the Recipe Book from the Encoding Terminal",
                        "hydrogen chloride from the infuser, each input on its face",
                        Checks.when(
                                pad -> chemical("hydrogen_chloride").map(key -> CraftingStations.inBook(pad, key))
                                        .orElse(false),
                                pad -> Component.translatable(Checks.NO_RESOURCE, "mekanism:hydrogen_chloride")))
                .step("Watch the infuser", "hydrogen chloride arrives", atLeast("hydrogen_chloride", 1))
                .step("Request hydrogen chloride in the terminal", "the CPU runs the job again").build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 0, chemicalCell(CellCasing.LARGE));
                    kit.cpu(PadZone.MACHINERY, 2, 0, Kit.MACHINE_DZ);
                    BlockPos infuser = platformMachine(kit, MACHINE_DX, "chemical_infuser", Direction.SOUTH);
                    BlockPos worker = kit.worker(PadZone.MACHINERY, MACHINE_DX, 0, Kit.MACHINE_DZ);
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.place(PadZone.CONTROLS, 3, 0, Kit.ROW, EncodingTerminalContent.TERMINAL.get(), Direction.NORTH);
                    stock(kit, controller, "hydrogen", 20_000);
                    stock(kit, controller, "chlorine", 20_000);
                    Optional<StoredKey<?>> hydrogen = chemical("hydrogen");
                    Optional<StoredKey<?>> chlorine = chemical("chlorine");
                    Optional<StoredKey<?>> product = chemical("hydrogen_chloride");
                    List<Direction> faces = faces(kit, infuser, hydrogen.orElse(null));
                    if (hydrogen.isEmpty() || chlorine.isEmpty() || product.isEmpty() || faces.size() < 2) {
                        kit.warn("the infuser takes chemicals on " + faces.size() + " face(s)");
                        return;
                    }
                    StoredKey<?> wanted = product.get();
                    // Added by hand, not detected: each chemical goes into its own face, as the infuser's sides
                    // decide.
                    Recipe recipe = new Recipe(
                            UUID.nameUUIDFromBytes("showcase hydrogen chloride".getBytes(StandardCharsets.UTF_8)),
                            Recipe.Mode.PROCESSING,
                            List.of(input(hydrogen.get(), faces.get(0)), input(chlorine.get(), faces.get(1))),
                            List.of(hydrogen.get(), chlorine.get()), List.of(new PatternOutput(wanted, 100, 1f)),
                            Optional.empty(), Optional.empty(),
                            new WorkerType.Machine(new WorkerType.Target.Block(
                                    BuiltInRegistries.BLOCK.getKey(kit.level.getBlockState(infuser).getBlock()))),
                            0, true, Recipe.Source.MANUAL, Recipe.Substitutes.NONE, Map.of());
                    kit.library(PadZone.MACHINERY, 10, 0, Kit.MACHINE_DZ, Direction.SOUTH, () -> List.of(recipe));
                    Later.task(kit.level, worker, () -> request(kit.level, controller, wanted));
                    kit.marker(2, PadZone.CONTROLS, 3, 0);
                    kit.marker(3, PadZone.MACHINERY, MACHINE_DX - 1, 1);
                });
    }

    private static PatternInput input(StoredKey<?> key, Direction face) {
        return new PatternInput(new PatternIngredient.Exact(key), 100, Optional.of(face), false);
    }

    /** Asks for {@link #JOB} mB of {@code key} once the network is up and stocked; true once asked or refused. */
    private static boolean request(ServerLevel level, BlockPos controller, StoredKey<?> key) {
        NetworkState network = StorageNetworks.network(level, StorageNetworks.ID, controller);
        if (network == null || !network.isPowered() || Later.stockPending(level, network)
                || network.recipes().snapshot().recipesFor(key).isEmpty()) {
            return false;
        }
        CraftingPlanner.Result plan = CraftingPlanner.planNow(network, key, JOB);
        JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                JobQueue.Request.player(UUID.randomUUID()));
        return true;
    }

    private static final Checks.At DISPLAY_LAMP = new Checks.At(PadZone.INPUTS, 1, 1, Kit.ROW);

    /**
     * A display wall graphing hydrogen and a Logic Controller whose graph lights the lamp over {@link #LAMP_ON} mB,
     * with a terminal to take hydrogen out.
     */
    private static void display() {
        Def def = station("display", "Chemical display", "Lamp at 10,000 mB");
        Def.Reason stillLit = def.reason("still_lit", "Expected the lamp to go out under 8,000 mB of hydrogen");
        Def.Reason noGraph = def.reason("no_graph", "Expected the wall to graph hydrogen");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Watch the lamp (left)", "lit: over 10,000 mB hydrogen", Checks.lit(DISPLAY_LAMP))
                .step("Fill tanks from hydrogen in the terminal", "under 8,000 mB the lamp goes out",
                        Checks.act(
                                pad -> chemical("hydrogen")
                                        .ifPresent(key -> StorageStations.take(pad, Kit.hub(pad), key, 13_000)),
                                Checks.when(pad -> !Checks.lit(pad.level().getBlockState(DISPLAY_LAMP.apply(pad))),
                                        pad -> stillLit.of())))
                .step("Look at the display wall", "a line graph of the hydrogen",
                        Checks.when(pad -> LogicStations.shows(pad,
                                LogicStations.wallAt(PadZone.MACHINERY, 7, Kit.MACHINE_DZ),
                                DisplaySourceKind.ITEM_COUNT), pad -> noGraph.of()))
                .items(() -> tanks(2)).build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 2, chemicalCell(CellCasing.BULK));
                    Optional<StoredKey<?>> hydrogen = chemical("hydrogen");
                    BlockPos wall = LogicStations.wall(kit, PadZone.MACHINERY, 7, Kit.MACHINE_DZ, 2, 1);
                    if (hydrogen.isPresent()) {
                        LogicStations.show(kit, wall, DisplaySettings.DEFAULT.withMode(DisplayMode.LINE)
                                .withSource(DisplaySourceKind.ITEM_COUNT).withItem(hydrogen.get()).withWindow(60));
                    }
                    LogicControllerBlockEntity logic = kit.entity(
                            kit.place(PadZone.CONTROLS, 4, 0, Kit.ROW, LogicContent.CONTROLLER.get(), Direction.NORTH),
                            LogicControllerBlockEntity.class);
                    kit.logicSwitch(PadZone.INPUTS, 1, 0, Kit.ROW, "lamp", DyeColor.YELLOW);
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    stock(kit, controller, "hydrogen", 20_000);
                    if (logic != null && hydrogen.isPresent()) {
                        Later.graphs(kit.level, logic.getBlockPos(), List.of(LAMP_GRAPH), List
                                .of(LogicExamples.lampOver(LogicKey.of(hydrogen.get()), LAMP_ON, LAMP_OFF, "lamp")));
                    }
                    kit.marker(2, PadZone.INPUTS, 1, Kit.ROW - 1);
                    kit.marker(3, PadZone.CONTROLS, 2, 0);
                    kit.marker(4, PadZone.MACHINERY, 7, 1);
                });
    }

    /**
     * A radioactive waste barrel under an import port and a chemical tank of hydrogen facing an import port: the
     * hydrogen goes into the cells, the nuclear waste stays where it is.
     */
    private static void radioactive() {
        Def def = station("radioactive", "Radioactive", "Waste stays out");
        Def.Reason taken = def.reason("taken", "Expected no nuclear waste in the network");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Watch the hydrogen tank (right on the platform)", "its hydrogen goes into the cells",
                        atLeast("hydrogen", 8_000))
                .step("Point Jade at the waste barrel (left)", "still full: cells refuse radioactive chemicals",
                        Checks.when(pad -> chemical("nuclear_waste").map(key -> Checks.count(pad, Checks.HUB, key) == 0)
                                .orElse(false), pad -> taken.of()))
                .step("Open the terminal", "no nuclear waste listed").build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 0, chemicalCell(CellCasing.LARGE),
                            Site.cell(CellCasing.LARGE, StorageBlockContent.UNIVERSAL.id()));
                    // Mekanism's chemical tanks refuse radioactive chemicals; its waste barrel takes them, open at
                    // top and bottom: an import port hangs over it from a cable bend.
                    BlockPos barrel = machine(kit, PadZone.MACHINERY, 2, 0, Kit.MACHINE_DZ - 1,
                            "radioactive_waste_barrel", Direction.NORTH);
                    fill(kit, barrel, Direction.UP, "nuclear_waste", 8_000);
                    kit.cable(PadZone.MACHINERY, 2, 0, Kit.MACHINE_DZ, 4);
                    kit.cable(PadZone.MACHINERY, 2, 1, Kit.MACHINE_DZ, 4);
                    port(kit, PadZone.MACHINERY, 2, 1, Kit.MACHINE_DZ - 1, Direction.DOWN, PortMode.IMPORT);
                    BlockPos tank = machine(kit, PadZone.MACHINERY, MACHINE_DX, 0, Kit.MACHINE_DZ - 1,
                            "basic_chemical_tank", Direction.SOUTH);
                    sides(kit, tank, CHEMICALS, new int[]{OUTPUT, INPUT, INPUT, INPUT, INPUT, INPUT}, false);
                    fill(kit, tank, Direction.NORTH, "hydrogen", 8_000);
                    port(kit, PadZone.MACHINERY, MACHINE_DX, 0, Kit.MACHINE_DZ, Direction.NORTH, PortMode.IMPORT);
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.stock(controller, StorageStations.COBBLE, 64);
                    kit.marker(2, PadZone.MACHINERY, MACHINE_DX - 1, 1);
                    kit.marker(3, PadZone.MACHINERY, 3, 1);
                    kit.marker(4, PadZone.CONTROLS, 2, 0);
                });
    }

    /** Machinery dx of the ore chain's machines: purification chamber, crusher, enrichment chamber. */
    private static final int[] STAGE_DX = {1, 5, 9};
    private static final int ORE_HUB = 3;

    /**
     * Three machines facing north, each fed on its left (east) by an export port and emptied on its right (west) by an
     * import port, Mekanism's default item sides: raw iron and oxygen (from behind) into the purification chamber, its
     * clumps into the crusher, the dirty dust into the enrichment chamber, the dust back into the network.
     */
    private static void ore() {
        Def def = station("ore", "Ore processing", "Raw iron to dust");
        StoredKey<?> raw = StorageStations.item(Items.RAW_IRON);
        Def.Reason unfed = def.reason("unfed", "Expected raw iron to go into the purification chamber");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online(Kit.hubAt(ORE_HUB)))
                .step("Watch the purification chamber (left)", "raw iron goes in", Checks.when(pad -> {
                    NetworkState network = Checks.network(pad, Kit.hubAt(ORE_HUB));
                    return network != null && network.isPowered() && !Later.stockPending(pad.level(), network)
                            && network.contents().amount(raw) < 64;
                }, pad -> unfed.of())).step("Watch the enrichment chamber (right)", "iron dust arrives in the network")
                .step("Open the terminal", "clumps and dust pass through").build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network(ORE_HUB, true);
                    kit.drive(PadZone.MACHINERY, 7, StorageStations.itemCell(CellCasing.LARGE),
                            chemicalCell(CellCasing.LARGE));
                    stage(kit, STAGE_DX[0], "purification_chamber", Items.RAW_IRON);
                    PortDevice oxygen = port(kit, PadZone.MACHINERY, STAGE_DX[0], 0, Kit.MACHINE_DZ, Direction.NORTH,
                            PortMode.EXPORT);
                    Optional<StoredKey<?>> oxygenKey = chemical("oxygen");
                    if (oxygen != null && oxygenKey.isPresent()) {
                        oxygen.filter().setItem(0, ResourceGhostItem.of(oxygenKey.get()));
                    }
                    item("clump_iron").ifPresent(clump -> stage(kit, STAGE_DX[1], "crusher", clump));
                    item("dirty_dust_iron").ifPresent(dirty -> stage(kit, STAGE_DX[2], "enrichment_chamber", dirty));
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.stock(controller, raw, 64);
                    stock(kit, controller, "oxygen", 32_000);
                    kit.frameOn(PadZone.MACHINERY, STAGE_DX[0], 1, Kit.MACHINE_DZ - 1, new ItemStack(Items.RAW_IRON));
                    kit.marker(2, PadZone.MACHINERY, STAGE_DX[0], 0);
                    kit.marker(3, PadZone.MACHINERY, STAGE_DX[2], 0);
                    kit.marker(4, PadZone.CONTROLS, 2, 0);
                });
    }

    /** One machine of the ore chain on the platform facing north with its ports, fed {@code input}. */
    private static void stage(Kit kit, int dx, String machine, Item input) {
        platformMachine(kit, dx, machine, Direction.NORTH);
        kit.cable(PadZone.MACHINERY, dx + 1, 0, Kit.MACHINE_DZ, 4);
        kit.cable(PadZone.MACHINERY, dx - 1, 0, Kit.MACHINE_DZ, 4);
        PortDevice in = port(kit, PadZone.MACHINERY, dx + 1, 0, Kit.MACHINE_DZ - 1, Direction.WEST, PortMode.EXPORT);
        if (in != null) {
            in.filter().setItem(0, new ItemStack(input));
        }
        port(kit, PadZone.MACHINERY, dx - 1, 0, Kit.MACHINE_DZ - 1, Direction.EAST, PortMode.IMPORT);
    }

    /**
     * An isotopic centrifuge facing east (output in front; uranium hexafluoride in from the south, its right side; the
     * cube at its back) and a chemical tank standing in for a fission reactor, kept at {@link #FUEL_KEPT} mB of fissile
     * fuel by an export port.
     */
    private static void fuel() {
        station("fuel", "Reactor fuel", "Centrifuge, tank")
                .step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Watch the centrifuge (left)", "fissile fuel arrives; the tank is kept full",
                        atLeast("fissile_fuel", 1))
                .step("Point Jade at the fuel tank (right)", "4,000 mB of fissile fuel; it stands in for a reactor")
                .step("Take fuel out of the tank", "the export port tops it up").build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 0, chemicalCell(CellCasing.LARGE));
                    machine(kit, PadZone.MACHINERY, 2, 0, Kit.MACHINE_DZ - 1, "isotopic_centrifuge", Direction.EAST);
                    power(kit, PadZone.MACHINERY, 1, 0, Kit.MACHINE_DZ - 1);
                    PortDevice in = port(kit, PadZone.MACHINERY, 2, 0, Kit.MACHINE_DZ, Direction.NORTH,
                            PortMode.EXPORT);
                    Optional<StoredKey<?>> hexafluoride = chemical("uranium_hexafluoride");
                    if (in != null && hexafluoride.isPresent()) {
                        in.filter().setItem(0, ResourceGhostItem.of(hexafluoride.get()));
                    }
                    kit.cable(PadZone.MACHINERY, 3, 0, Kit.MACHINE_DZ, 4);
                    port(kit, PadZone.MACHINERY, 3, 0, Kit.MACHINE_DZ - 1, Direction.WEST, PortMode.IMPORT);
                    machine(kit, PadZone.MACHINERY, MACHINE_DX, 0, Kit.MACHINE_DZ - 1, "basic_chemical_tank",
                            Direction.NORTH);
                    PortDevice keeper = port(kit, PadZone.MACHINERY, MACHINE_DX, 0, Kit.MACHINE_DZ, Direction.NORTH,
                            PortMode.EXPORT);
                    Optional<StoredKey<?>> fuel = chemical("fissile_fuel");
                    if (keeper != null && fuel.isPresent()) {
                        keeper.filter().setItem(0, ResourceGhostItem.of(fuel.get()));
                        keeper.filter().setKeep(0, FUEL_KEPT);
                    }
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    stock(kit, controller, "uranium_hexafluoride", 32_000);
                    // A first tank's worth, so the reactor tank is full at once; what the centrifuge makes then stays
                    // in the cells.
                    stock(kit, controller, "fissile_fuel", FUEL_KEPT);
                    kit.marker(2, PadZone.MACHINERY, 2, 0);
                    kit.marker(3, PadZone.MACHINERY, MACHINE_DX, 0);
                });
    }

    /** One universal cell holding items, fluids and chemicals, a terminal, and a bucket and an oxygen tank to give. */
    private static void universal() {
        station("universal", "Universal cell", "Items, fluids, gas")
                .step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Open the terminal", "items, fluids and chemicals listed", atLeast("hydrogen", 16_000))
                .step("Click the terminal with the full oxygen tank", "the same cell takes the oxygen",
                        Checks.act(pad -> give(pad, "oxygen", 8_000), atLeast("oxygen", 16_000)))
                .step("Point Jade at the drive", "one cell, three types")
                .items(() -> List.of(new ItemStack(Items.WATER_BUCKET), filledTank("oxygen", 8_000),
                        new ItemStack(Items.IRON_INGOT, 16)))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, 2, Site.cell(CellCasing.LARGE, StorageBlockContent.UNIVERSAL.id()));
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.stock(controller, StorageStations.COBBLE, 500);
                    kit.stock(controller, StorageStations.item(Items.IRON_INGOT), 64);
                    kit.stock(controller, StorageKeys.of(FluidKey.of(Fluids.WATER)), 16_000);
                    kit.stock(controller, StorageKeys.of(FluidKey.of(Fluids.LAVA)), 8_000);
                    stock(kit, controller, "hydrogen", 16_000);
                    stock(kit, controller, "oxygen", 8_000);
                    kit.marker(2, PadZone.CONTROLS, 2, 0);
                    kit.marker(4, PadZone.MACHINERY, 2, 1);
                });
    }
}
