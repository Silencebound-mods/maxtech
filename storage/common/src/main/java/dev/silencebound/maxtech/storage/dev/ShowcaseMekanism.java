package dev.silencebound.maxtech.storage.dev;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.platform.ResourceLookup;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.cable.StorageCableBlock;
import dev.silencebound.maxtech.storage.cell.CellCasing;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.cell.ResourceGhostItem;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.dev.ShowcaseSteps.Check;
import dev.silencebound.maxtech.storage.dev.ShowcaseSteps.Step;
import dev.silencebound.maxtech.storage.display.DisplayContent;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.drive.DriveContent;
import dev.silencebound.maxtech.storage.logic.controller.LogicContent;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.network.ResourcePicks;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.network.StorageNetworks;
import dev.silencebound.maxtech.storage.part.CablePart;
import dev.silencebound.maxtech.storage.part.CableParts;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortDevice;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.storage.storageblock.StorageBlockContent;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.util.ArrayList;
import java.util.LinkedHashMap;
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
 * The Mekanism group of the showcase ({@code /maxtech_storage showcase mekanism}): ten stations that show Storage with
 * Mekanism's chemicals. Mekanism's blocks, items and chemicals are found by registry id and its machines are set up
 * through their saved form, so no Mekanism class loads and Storage builds without it; without Mekanism a station gets a
 * sign naming the dev-run flag. Machines run on a creative energy cube each. Dev tooling only.
 */
final class ShowcaseMekanism {
    static final String MOD = ShowcaseMods.MEKANISM;
    static final String FLAG = "-PwithMekanism=true";
    private static final String KEY = "showcase." + MaxtechStorage.MOD_ID + ".mekanism.";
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
    /** Graph name of the display station's Logic Controller. */
    static final String LAMP_GRAPH = "Lamp over 10,000 hydrogen";

    private ShowcaseMekanism() {
    }

    /** Sign texts of the group, for the language provider. */
    static Map<String, String> translations() {
        Map<String, String> out = new LinkedHashMap<>();
        out.put(KEY + "radioactive1", "Cells refuse");
        out.put(KEY + "radioactive2", "radioactive");
        out.put(KEY + "radioactive3", "chemicals: the");
        out.put(KEY + "radioactive4", "waste stays put");
        out.put(KEY + "reactor1", "No reactor here:");
        out.put(KEY + "reactor2", "it needs Mekanism");
        out.put(KEY + "reactor3", "Generators; this");
        out.put(KEY + "reactor4", "tank stands in");
        return out;
    }

    private static Component text(String path) {
        return Component.translatable(KEY + path);
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD, path);
    }

    /** Mekanism's chemical {@code path} as a storable key; empty without Mekanism. */
    static Optional<StoredKey<?>> chemical(String path) {
        return ShowcaseMods.loaded(MOD) ? ResourcePicks.otherById(id(path)) : Optional.empty();
    }

    static Optional<Block> block(String path) {
        return BuiltInRegistries.BLOCK.getOptional(id(path));
    }

    static Optional<Item> item(String path) {
        return BuiltInRegistries.ITEM.getOptional(id(path));
    }

    private static StoredKey<?> item(Item item) {
        return StorageKeys.of(ItemKey.of(item));
    }

    /** Builds {@code station} on {@code pad}; returns its controller. */
    static BlockPos build(ShowcaseStation station, Showcase.Pad pad) {
        BlockPos controller = pad.hub(13);
        if (!ShowcaseMods.loaded(MOD) || chemical("hydrogen").isEmpty()) {
            pad.sign(7, 4, Component.literal("Mekanism"), Component.translatable(Showcase.BRIDGE_MISSING),
                    Component.translatable(Showcase.BRIDGE_RUN_WITH), Component.literal(FLAG));
            return controller;
        }
        switch (station) {
            case MEKANISM_CELLS -> cells(pad, controller);
            case MEKANISM_SEPARATOR -> separator(pad, controller);
            case MEKANISM_BUS -> bus(pad, controller);
            case MEKANISM_TERMINAL -> terminal(pad, controller);
            case MEKANISM_CRAFTING -> crafting(pad, controller);
            case MEKANISM_DISPLAY -> display(pad, controller);
            case MEKANISM_RADIOACTIVE -> radioactive(pad, controller);
            case MEKANISM_ORE -> ore(pad, controller);
            case MEKANISM_FUEL -> fuel(pad, controller);
            case MEKANISM_UNIVERSAL -> universal(pad, controller);
            default -> throw new IllegalArgumentException("not a Mekanism station: " + station);
        }
        return controller;
    }

    private static ItemStack chemicalCell(CellCasing casing) {
        return Showcase.cell(casing, MaxtechStorage.id("chemical"));
    }

    /** Stocks {@code amount} mB of the chemical {@code path}. */
    private static void stock(Showcase.Pad pad, BlockPos controller, String path, long amount) {
        Optional<StoredKey<?>> key = chemical(path);
        if (key.isPresent()) {
            pad.stock(controller, key.get(), amount);
        } else {
            pad.warnings.add("no chemical mekanism:" + path);
        }
    }

    /** Chemical cells of four tiers, a drive with one cell of each kind, a terminal and a chest of empty tanks. */
    private static void cells(Showcase.Pad pad, BlockPos controller) {
        pad.drive(3, Showcase.DEVICES, chemicalCell(CellCasing.SMALL), chemicalCell(CellCasing.MEDIUM),
                chemicalCell(CellCasing.LARGE), chemicalCell(CellCasing.BULK));
        pad.label(3, 2, "Drive", "chemical cells, 4 tiers");
        pad.drive(6, Showcase.DEVICES, Showcase.cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()),
                Showcase.cell(CellCasing.LARGE, CellContent.FLUID_TYPE.id()), chemicalCell(CellCasing.LARGE));
        pad.label(6, 2, "Drive", "item, fluid, chemical");
        pad.place(9, 0, Showcase.DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(9, 2, "Terminal", "lists the chemicals");
        tanks(pad, 12, Showcase.DEVICES, 4);
        pad.label(12, 2, "Chest", "empty chemical tanks");
        stock(pad, controller, "hydrogen", 64_000);
        stock(pad, controller, "oxygen", 32_000);
        stock(pad, controller, "chlorine", 16_000);
        stock(pad, controller, "sulfuric_acid", 8_000);
        stock(pad, controller, "ethene", 8_000);
        stock(pad, controller, "brine", 4_000);
        pad.stock(controller, item(Items.COBBLESTONE), 256);
        pad.stock(controller, StorageKeys.of(FluidKey.of(Fluids.WATER)), 8_000);
    }

    /** A chest of {@code count} empty basic chemical tanks (and whatever {@code more} adds). */
    private static void tanks(Showcase.Pad pad, int x, int z, int count, ItemStack... more) {
        List<ItemStack> stacks = new ArrayList<>();
        for (ItemStack stack : more) {
            stacks.add(stack);
        }
        Optional<Item> tank = item("basic_chemical_tank");
        for (int i = 0; i < count && tank.isPresent(); i++) {
            stacks.add(new ItemStack(tank.get()));
        }
        pad.chest(x, 0, z, stacks.toArray(new ItemStack[0]));
    }

    /**
     * The separator faces north (Mekanism's default sides: hydrogen out on its left, east; oxygen out on its right,
     * west; water in anywhere): an export port on the cable behind it feeds water, import ports on the cables either
     * side take the gases.
     */
    private static void separator(Showcase.Pad pad, BlockPos controller) {
        pad.drive(3, Showcase.DEVICES, Showcase.cell(CellCasing.BULK, CellContent.FLUID_TYPE.id()),
                chemicalCell(CellCasing.BULK), chemicalCell(CellCasing.BULK));
        pad.label(3, 2, "Drive", "water and the gases");
        machine(pad, 7, 0, 5, "electrolytic_separator", Direction.NORTH);
        power(pad, 7, 1, 5);
        cable(pad, 6, 5);
        cable(pad, 6, 6);
        cable(pad, 7, 6);
        cable(pad, 8, 5);
        cable(pad, 8, 6);
        PortDevice water = port(pad, 7, 0, 6, Direction.NORTH, PortMode.EXPORT);
        if (water != null) {
            water.filter().setItem(0, new ItemStack(Items.WATER_BUCKET));
        }
        port(pad, 8, 0, 5, Direction.WEST, PortMode.IMPORT);
        port(pad, 6, 0, 5, Direction.EAST, PortMode.IMPORT);
        pad.label(6, 3, "Electrolytic separator", "water in, gases out");
        pad.place(12, 0, Showcase.DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(11, 2, "Terminal", "watch the gases rise");
        pad.stock(controller, StorageKeys.of(FluidKey.of(Fluids.WATER)), 64_000);
    }

    /** A port in storage mode on a chemical tank of ethene, the tank open both ways on that side. */
    private static void bus(Showcase.Pad pad, BlockPos controller) {
        pad.drive(3, Showcase.DEVICES, chemicalCell(CellCasing.MEDIUM));
        pad.label(3, 2, "Drive", "holds the hydrogen");
        BlockPos tank = machine(pad, 6, 0, 5, "basic_chemical_tank", Direction.NORTH);
        // Every side in and out, and no pushing: the bus both stores into the tank and takes from it.
        sides(pad, tank, CHEMICALS,
                new int[]{INPUT_OUTPUT, INPUT_OUTPUT, INPUT_OUTPUT, INPUT_OUTPUT, INPUT_OUTPUT, INPUT_OUTPUT}, false);
        fill(pad, tank, Direction.SOUTH, "ethene", 16_000);
        cable(pad, 6, 6);
        port(pad, 6, 0, 6, Direction.NORTH, PortMode.STORAGE);
        pad.label(6, 2, "Storage bus", "mounts the ethene tank");
        pad.place(9, 0, Showcase.DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(9, 2, "Terminal", "lists the tank's ethene");
        tanks(pad, 12, Showcase.DEVICES, 2);
        pad.label(12, 2, "Chest", "empty chemical tanks");
        stock(pad, controller, "hydrogen", 4_000);
    }

    /** A terminal on chemicals, with a chest of a full brine tank and empty ones. */
    private static void terminal(Showcase.Pad pad, BlockPos controller) {
        pad.drive(3, Showcase.DEVICES, chemicalCell(CellCasing.LARGE), chemicalCell(CellCasing.LARGE),
                Showcase.cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        pad.label(3, 2, "Drive", "chemicals and items");
        pad.place(6, 0, Showcase.DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(6, 2, "Terminal", "types tab: Chemicals");
        tanks(pad, 12, Showcase.DEVICES, 3, filledTank(pad, "brine", 8_000));
        pad.label(12, 2, "Chest", "a full brine tank");
        stock(pad, controller, "hydrogen", 32_000);
        stock(pad, controller, "oxygen", 16_000);
        stock(pad, controller, "chlorine", 16_000);
        stock(pad, controller, "hydrogen_chloride", 8_000);
        stock(pad, controller, "ethene", 8_000);
        stock(pad, controller, "sodium", 4_000);
        pad.stock(controller, item(Items.COBBLESTONE), 256);
    }

    /**
     * An interface feeding a chemical infuser hydrogen and chlorine, each into a face the infuser takes it on, and
     * taking the hydrogen chloride from the infuser's front, which faces the interface; the station's Recipe Book holds
     * the recipe with each input's face. A job starts once the network is up.
     */
    private static void crafting(Showcase.Pad pad, BlockPos controller) {
        pad.drive(3, Showcase.DEVICES, chemicalCell(CellCasing.LARGE));
        pad.label(3, 2, "Drive", "holds the chemicals");
        pad.cpu(6);
        pad.label(6, 2, "CPU", "runs the job");
        BlockPos infuser = machine(pad, 10, 0, 5, "chemical_infuser", Direction.SOUTH);
        power(pad, 10, 1, 5);
        Optional<StoredKey<?>> hydrogen = chemical("hydrogen");
        Optional<StoredKey<?>> chlorine = chemical("chlorine");
        Optional<StoredKey<?>> product = chemical("hydrogen_chloride");
        List<Direction> faces = faces(pad, infuser, hydrogen.orElse(null));
        if (hydrogen.isEmpty() || chlorine.isEmpty() || product.isEmpty() || faces.size() < 2) {
            pad.warnings.add("the infuser takes chemicals on " + faces.size() + " face(s)");
        } else {
            pad.worker(10, 0, Showcase.DEVICES);
            StoredKey<?> wanted = product.get();
            // Added by hand, not detected: each chemical goes into its own face, as the infuser's sides decide.
            Recipe recipe = new Recipe(UUID.nameUUIDFromBytes("showcase hydrogen chloride".getBytes(UTF_8)),
                    Recipe.Mode.PROCESSING,
                    List.of(input(hydrogen.get(), faces.get(0)), input(chlorine.get(), faces.get(1))),
                    List.of(hydrogen.get(), chlorine.get()), List.of(new PatternOutput(wanted, 100, 1f)),
                    Optional.empty(), Optional.empty(),
                    new WorkerType.Machine(new WorkerType.Target.Block(
                            BuiltInRegistries.BLOCK.getKey(pad.level.getBlockState(infuser).getBlock()))),
                    0, true, Recipe.Source.MANUAL, Recipe.Substitutes.NONE, Map.of());
            pad.library(13, Showcase.DEVICES, () -> List.of(recipe));
            pad.label(12, 2, "Recipe Library", "the infuser's recipe");
            Showcase.later(pad.level, pad.pos(10, 0, Showcase.DEVICES), () -> request(pad, controller, wanted));
        }
        pad.label(10, 2, "Interface", "feeds the infuser");
        pad.place(9, 0, Showcase.SPINE + 1, TerminalContent.TERMINAL.get(), Direction.SOUTH);
        pad.labelAt(8, 1, Showcase.SPINE + 1, 2, "Terminal", "request more");
        stock(pad, controller, "hydrogen", 20_000);
        stock(pad, controller, "chlorine", 20_000);
    }

    private static PatternInput input(StoredKey<?> key, Direction face) {
        return new PatternInput(new PatternIngredient.Exact(key), 100, Optional.of(face), false);
    }

    /** Asks for {@link #JOB} mB of {@code key} once the network is up and stocked; true once asked or refused. */
    private static boolean request(Showcase.Pad pad, BlockPos controller, StoredKey<?> key) {
        NetworkState network = StorageNetworks.network(pad.level, StorageNetworks.ID, controller);
        if (network == null || !network.isPowered() || Showcase.stockPending(pad.level, network)
                || network.recipes().snapshot().recipesFor(key).isEmpty()) {
            return false;
        }
        CraftingPlanner.Result plan = CraftingPlanner.planNow(network, key, JOB);
        JobQueue.Submission sent = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                JobQueue.Request.player(UUID.randomUUID()));
        if (sent.job().isEmpty()) {
            pad.warnings.add("the hydrogen chloride job was refused: " + sent.refusal());
        }
        return true;
    }

    /**
     * A display wall graphing hydrogen and a Logic Controller whose graph lights the lamp over {@link #LAMP_ON} mB,
     * with a terminal and empty tanks to take hydrogen out.
     */
    private static void display(Showcase.Pad pad, BlockPos controller) {
        pad.drive(3, Showcase.DEVICES, chemicalCell(CellCasing.BULK));
        pad.label(3, 2, "Drive", "holds the hydrogen");
        Optional<StoredKey<?>> hydrogen = chemical("hydrogen");
        for (int x = 6; x <= 7; x++) {
            pad.place(x, 0, Showcase.DEVICES, DisplayContent.PANEL.get(), Direction.NORTH);
        }
        DisplayPanelBlockEntity panel = pad.entity(pad.pos(6, 0, Showcase.DEVICES), DisplayPanelBlockEntity.class);
        if (panel != null && hydrogen.isPresent()) {
            panel.applyToWall(DisplaySettings.DEFAULT.withMode(DisplayMode.LINE)
                    .withSource(DisplaySourceKind.ITEM_COUNT).withItem(hydrogen.get()).withWindow(60));
        }
        pad.label(6, 2, "Display wall", "graphs the hydrogen");
        LogicControllerBlockEntity logic = pad.entity(
                pad.place(9, 0, Showcase.DEVICES, LogicContent.CONTROLLER.get(), Direction.NORTH),
                LogicControllerBlockEntity.class);
        if (logic != null) {
            logic.setOwner(pad.owner);
        }
        pad.label(9, 2, "Logic controller", "lamp over 10,000 mB");
        pad.logicSwitch(11, 0, Showcase.SPINE + 1, "lamp", DyeColor.YELLOW);
        pad.place(12, 0, Showcase.DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(12, 2, "Terminal", "take hydrogen out");
        tanks(pad, 13, Showcase.DEVICES, 2);
        stock(pad, controller, "hydrogen", 20_000);
        if (logic != null && hydrogen.isPresent()) {
            Showcase.graphsLater(pad.level, logic.getBlockPos(), List.of(LAMP_GRAPH),
                    List.of(LogicExamples.lampOver(LogicKey.of(hydrogen.get()), LAMP_ON, LAMP_OFF, "lamp")));
        }
    }

    /**
     * A radioactive waste barrel under an import port and a chemical tank facing the cable (its front, Mekanism's
     * output side, open to an import port and not pushing): hydrogen goes into the cells, nuclear waste stays where it
     * is.
     */
    private static void radioactive(Showcase.Pad pad, BlockPos controller) {
        pad.drive(3, Showcase.DEVICES, chemicalCell(CellCasing.LARGE),
                Showcase.cell(CellCasing.LARGE, StorageBlockContent.UNIVERSAL.id()));
        pad.label(3, 2, "Drive", "chemical, universal cell");
        // Mekanism's chemical tanks refuse radioactive chemicals; its waste barrel takes them, open at top and bottom.
        BlockPos barrel = machine(pad, 6, 0, 5, "radioactive_waste_barrel", Direction.NORTH);
        fill(pad, barrel, Direction.UP, "nuclear_waste", 8_000);
        cable(pad, 6, 6);
        pad.cable(6, 1, 6, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
        pad.cable(6, 1, 5, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
        port(pad, 6, 1, 5, Direction.DOWN, PortMode.IMPORT);
        pad.label(6, 2, "Import port", "the waste stays");
        importTank(pad, 9, "hydrogen", 8_000);
        pad.label(9, 2, "Import port", "hydrogen goes in");
        pad.sign(7, 3, text("radioactive1"), text("radioactive2"), text("radioactive3"), text("radioactive4"));
        pad.place(12, 0, Showcase.DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(12, 2, "Terminal", "no waste listed");
        pad.stock(controller, item(Items.COBBLESTONE), 64);
    }

    private static void importTank(Showcase.Pad pad, int x, String chemical, long amount) {
        BlockPos tank = machine(pad, x, 0, 5, "basic_chemical_tank", Direction.SOUTH);
        sides(pad, tank, CHEMICALS, new int[]{OUTPUT, INPUT, INPUT, INPUT, INPUT, INPUT}, false);
        fill(pad, tank, Direction.NORTH, chemical, amount);
        cable(pad, x, 6);
        port(pad, x, 0, 6, Direction.NORTH, PortMode.IMPORT);
    }

    /**
     * Three machines facing north, each fed on its left (east) by an export port and emptied on its right (west) by an
     * import port, Mekanism's default item sides: raw iron and oxygen (from behind) into the purification chamber, its
     * clumps into the crusher, the dirty dust into the enrichment chamber, the dust back into the network.
     */
    private static void ore(Showcase.Pad pad, BlockPos controller) {
        stage(pad, 3, "purification_chamber", Items.RAW_IRON);
        cable(pad, 3, 6);
        PortDevice oxygen = port(pad, 3, 0, 6, Direction.NORTH, PortMode.EXPORT);
        Optional<StoredKey<?>> oxygenKey = chemical("oxygen");
        if (oxygen != null && oxygenKey.isPresent()) {
            oxygen.filter().setItem(0, ResourceGhostItem.of(oxygenKey.get()));
        }
        pad.label(2, 2, "Purification chamber", "raw iron + oxygen");
        Optional<Item> clump = item("clump_iron");
        Optional<Item> dirty = item("dirty_dust_iron");
        clump.ifPresent(stack -> stage(pad, 7, "crusher", stack));
        pad.label(6, 2, "Crusher", "clumps to dirty dust");
        dirty.ifPresent(stack -> stage(pad, 11, "enrichment_chamber", stack));
        pad.label(10, 2, "Enrichment chamber", "dirty dust to dust");
        pad.drive(13, 0, Showcase.DEVICES, Direction.NORTH, Showcase.cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()),
                chemicalCell(CellCasing.LARGE));
        pad.place(13, 0, Showcase.SPINE + 1, TerminalContent.TERMINAL.get(), Direction.SOUTH);
        pad.stock(controller, item(Items.RAW_IRON), 64);
        stock(pad, controller, "oxygen", 32_000);
    }

    /** One machine of the ore chain at ({@code x}, 0, 5) facing north with its ports, fed {@code input}. */
    private static void stage(Showcase.Pad pad, int x, String machine, Item input) {
        machine(pad, x, 0, 5, machine, Direction.NORTH);
        power(pad, x, 1, 5);
        cable(pad, x + 1, 5);
        cable(pad, x + 1, 6);
        cable(pad, x - 1, 5);
        cable(pad, x - 1, 6);
        PortDevice in = port(pad, x + 1, 0, 5, Direction.WEST, PortMode.EXPORT);
        if (in != null) {
            in.filter().setItem(0, new ItemStack(input));
        }
        port(pad, x - 1, 0, 5, Direction.EAST, PortMode.IMPORT);
    }

    /**
     * An isotopic centrifuge facing east (output in front; uranium hexafluoride in from the south, its right side; the
     * cube at its back) and a chemical tank standing in for a fission reactor, kept at {@link #FUEL_KEPT} mB of fissile
     * fuel by an export port.
     */
    private static void fuel(Showcase.Pad pad, BlockPos controller) {
        pad.drive(3, Showcase.DEVICES, chemicalCell(CellCasing.LARGE));
        pad.label(3, 2, "Drive", "uranium and fuel");
        machine(pad, 7, 0, 5, "isotopic_centrifuge", Direction.EAST);
        power(pad, 6, 0, 5);
        cable(pad, 7, 6);
        cable(pad, 8, 5);
        cable(pad, 8, 6);
        PortDevice in = port(pad, 7, 0, 6, Direction.NORTH, PortMode.EXPORT);
        Optional<StoredKey<?>> hexafluoride = chemical("uranium_hexafluoride");
        if (in != null && hexafluoride.isPresent()) {
            in.filter().setItem(0, ResourceGhostItem.of(hexafluoride.get()));
        }
        port(pad, 8, 0, 5, Direction.WEST, PortMode.IMPORT);
        pad.label(6, 3, "Isotopic centrifuge", "makes fissile fuel");
        machine(pad, 11, 0, 5, "basic_chemical_tank", Direction.NORTH);
        cable(pad, 11, 6);
        PortDevice keeper = port(pad, 11, 0, 6, Direction.NORTH, PortMode.EXPORT);
        Optional<StoredKey<?>> fuel = chemical("fissile_fuel");
        if (keeper != null && fuel.isPresent()) {
            keeper.filter().setItem(0, ResourceGhostItem.of(fuel.get()));
            keeper.filter().setKeep(0, FUEL_KEPT);
        }
        pad.label(11, 2, "Reactor fuel tank", "kept at 4,000 mB");
        pad.sign(12, 3, text("reactor1"), text("reactor2"), text("reactor3"), text("reactor4"));
        pad.place(13, 0, Showcase.SPINE + 1, TerminalContent.TERMINAL.get(), Direction.SOUTH);
        stock(pad, controller, "uranium_hexafluoride", 32_000);
        // A first tank's worth, so the reactor tank is full at once; what the centrifuge makes then stays in the cells.
        stock(pad, controller, "fissile_fuel", FUEL_KEPT);
    }

    /** One universal cell holding items, fluids and chemicals, a terminal and a chest to add more of each. */
    private static void universal(Showcase.Pad pad, BlockPos controller) {
        pad.drive(3, Showcase.DEVICES, Showcase.cell(CellCasing.LARGE, StorageBlockContent.UNIVERSAL.id()));
        pad.label(3, 2, "Drive", "one universal cell");
        pad.place(6, 0, Showcase.DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(6, 2, "Terminal", "items, fluids, chemicals");
        pad.chest(9, 0, Showcase.DEVICES, new ItemStack(Items.WATER_BUCKET), filledTank(pad, "oxygen", 8_000),
                new ItemStack(Items.IRON_INGOT, 16));
        pad.label(9, 2, "Chest", "bucket, oxygen tank");
        pad.stock(controller, item(Items.COBBLESTONE), 500);
        pad.stock(controller, item(Items.IRON_INGOT), 64);
        pad.stock(controller, StorageKeys.of(FluidKey.of(Fluids.WATER)), 16_000);
        pad.stock(controller, StorageKeys.of(FluidKey.of(Fluids.LAVA)), 8_000);
        stock(pad, controller, "hydrogen", 16_000);
        stock(pad, controller, "oxygen", 8_000);
    }

    /** A cable of the stations' branches at ({@code x}, 0, {@code z}). */
    private static void cable(Showcase.Pad pad, int x, int z) {
        pad.cable(x, 0, z, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
    }

    /**
     * A port part on {@code face} of the cable at ({@code x}, {@code y}, {@code z}), in {@code mode}; null (with a
     * warning) when it was not placed.
     */
    private static @Nullable PortDevice port(Showcase.Pad pad, int x, int y, int z, Direction face, PortMode mode) {
        pad.part(x, y, z, face, PortContent.PORT_PART, new ItemStack(PortContent.PORT_PART_ITEM.get()));
        CableParts parts = StorageCableBlock.parts(pad.level, pad.pos(x, y, z));
        CablePart part = parts == null ? null : parts.part(face);
        if (part instanceof PortDevice port) {
            port.setMode(mode);
            return port;
        }
        pad.warnings.add("no port part at " + pad.pos(x, y, z).toShortString());
        return null;
    }

    /**
     * Places Mekanism's {@code path} facing {@code facing} with the sides a player's placement gives it (its item's
     * defaults); returns the position.
     */
    private static BlockPos machine(Showcase.Pad pad, int x, int y, int z, String path, Direction facing) {
        return place(pad, x, y, z, path, facing, null);
    }

    private static BlockPos place(Showcase.Pad pad, int x, int y, int z, String path, Direction facing,
            @Nullable ItemStack stack) {
        BlockPos pos = pad.pos(x, y, z);
        Optional<Block> block = block(path);
        if (block.isEmpty()) {
            pad.warnings.add("no block mekanism:" + path);
            return pos;
        }
        BlockState state = block.get().defaultBlockState();
        Property<?> property = block.get().getStateDefinition().getProperty("facing");
        if (property instanceof DirectionProperty direction && direction.getPossibleValues().contains(facing)) {
            state = state.setValue(direction, facing);
        }
        pad.level.setBlockAndUpdate(pos, state);
        BlockEntity entity = pad.level.getBlockEntity(pos);
        if (entity == null) {
            pad.warnings.add("no block entity for mekanism:" + path + " at " + pos.toShortString());
        } else {
            entity.applyComponentsFromItemStack(stack != null ? stack : new ItemStack(block.get()));
        }
        return pos;
    }

    /** A charged creative energy cube at ({@code x}, {@code y}, {@code z}) pushing energy out of every side. */
    private static void power(Showcase.Pad pad, int x, int y, int z) {
        try {
            ItemStack cube = ItemStack.parseOptional(pad.level.registryAccess(), TagParser.parseTag(CUBE));
            if (cube.isEmpty()) {
                pad.warnings.add("no creative energy cube");
                return;
            }
            place(pad, x, y, z, "creative_energy_cube", Direction.NORTH, cube);
        } catch (CommandSyntaxException e) {
            pad.warnings.add("creative energy cube: " + e.getMessage());
        }
    }

    /**
     * Sets the block's sides for transmission {@code type} to {@code sides} (front, left, right, back, top, bottom) and
     * its pushing out to {@code eject}, through its saved form as Mekanism's configurator would.
     */
    private static void sides(Showcase.Pad pad, BlockPos pos, int type, int[] sides, boolean eject) {
        BlockEntity entity = pad.level.getBlockEntity(pos);
        if (entity == null) {
            pad.warnings.add("no block entity to configure at " + pos.toShortString());
            return;
        }
        CompoundTag tag = entity.saveWithFullMetadata(pad.level.registryAccess());
        CompoundTag config = tag.getCompound("component_config");
        config.putIntArray("config" + type, sides);
        config.putBoolean("eject" + type, eject);
        tag.put("component_config", config);
        entity.loadWithComponents(tag, pad.level.registryAccess());
        entity.setChanged();
    }

    /** Puts {@code amount} mB of the chemical {@code path} into the block at {@code pos} through its {@code side}. */
    private static void fill(Showcase.Pad pad, BlockPos pos, Direction side, String path, long amount) {
        Optional<StoredKey<?>> key = chemical(path);
        if (key.isEmpty()) {
            pad.warnings.add("no chemical mekanism:" + path);
            return;
        }
        long moved = insert(pad, pos, side, key.get(), amount);
        if (moved < amount) {
            pad.warnings.add("the tank at " + pos.toShortString() + " took " + moved + " of " + amount + " mB " + path);
        }
    }

    @SuppressWarnings("unchecked") // the key is of the kind its storage is looked up for
    private static <K> long insert(Showcase.Pad pad, BlockPos pos, Direction side, StoredKey<?> key, long amount) {
        Optional<ResourceLookup<K>> lookup = Platform.get().transfer().kind((ResourceType<K>) key.type());
        if (lookup.isEmpty()) {
            return 0;
        }
        ResourceStorage<K> storage = lookup.get().cache(pad.level, pos, side, () -> true, () -> {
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

    /** A basic chemical tank item holding {@code amount} mB of {@code path}; an empty stack without the tank. */
    private static ItemStack filledTank(Showcase.Pad pad, String path, long amount) {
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
        if (moved < amount) {
            pad.warnings.add("the " + path + " tank took " + moved + " of " + amount + " mB");
        }
        return stack;
    }

    @SuppressWarnings("unchecked") // as above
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

    /** The faces of the block at {@code pos} that let {@code key}'s kind in, in {@link Direction} order. */
    @SuppressWarnings("unchecked") // as above
    private static <K> List<Direction> faces(Showcase.Pad pad, BlockPos pos, @Nullable StoredKey<?> key) {
        List<Direction> out = new ArrayList<>();
        if (key == null) {
            return out;
        }
        Optional<ResourceLookup<K>> lookup = Platform.get().transfer().kind((ResourceType<K>) key.type());
        int mask = lookup.map(found -> found.faces(pad.level, pos, true)).orElse(0);
        for (Direction side : Direction.values()) {
            if (mask != -1 && (mask & 1 << side.get3DDataValue()) != 0) {
                out.add(side);
            }
        }
        return out;
    }

    // Step walls. Positions match the builders above.

    /** The steps of {@code station}'s wall; without Mekanism only the network and the flag. */
    static List<Step> steps(ShowcaseStation station) {
        Optional<StoredKey<?>> hydrogen = chemical("hydrogen");
        if (hydrogen.isEmpty()) {
            return List.of(ShowcaseSteps.online(),
                    ShowcaseSteps.manual("Run the game with " + FLAG, "the stations of this group need Mekanism"));
        }
        StoredKey<?> h = hydrogen.get();
        String tank = icon("basic_chemical_tank");
        String terminal = ShowcaseSteps.icon(TerminalContent.TERMINAL.get());
        return switch (station) {
            case MEKANISM_CELLS -> List.of(ShowcaseSteps.online(),
                    ShowcaseSteps.auto(
                            "Open the " + terminal + " terminal, click hydrogen with an empty " + tank + " tank",
                            "the tank fills; hydrogen drops", ShowcaseSteps.drops(h, 64_000)),
                    ShowcaseSteps.manual(
                            "Point Jade at the " + ShowcaseSteps.icon(DriveContent.DRIVE.get()) + " drives",
                            "each cell's chemicals and bytes"),
                    ShowcaseSteps.manual("Pull a chemical cell", "its chemicals leave the terminal"));
            case MEKANISM_SEPARATOR -> List.of(ShowcaseSteps.online(),
                    ShowcaseSteps.auto("Watch the " + icon("electrolytic_separator") + " separator",
                            "hydrogen arrives in the network", ShowcaseSteps.reaches(h, 1)),
                    ShowcaseSteps.auto("Keep watching", "oxygen arrives too", reaches("oxygen", 1)),
                    ShowcaseSteps.manual("Open the " + terminal + " terminal", "water drops, the gases rise"));
            case MEKANISM_BUS -> List.of(ShowcaseSteps.online(),
                    ShowcaseSteps.auto("Open the " + terminal + " terminal", "the tank's ethene is listed",
                            reaches("ethene", 16_000)),
                    ShowcaseSteps.auto("Fill an empty " + tank + " tank from the ethene", "the tank block gives it",
                            drops("ethene", 16_000)),
                    ShowcaseSteps.manual("Point Jade at the tank block", "less ethene than before"));
            case MEKANISM_TERMINAL -> List.of(ShowcaseSteps.online(),
                    ShowcaseSteps.manual("Open the " + terminal + " terminal's types tab",
                            "tick Chemicals only: only chemicals listed"),
                    ShowcaseSteps.auto("Click the terminal with the full brine " + tank + " tank",
                            "brine shows up in the network", ShowcaseSteps.rises(chemical("brine").orElse(h), 0)),
                    ShowcaseSteps.manual("Shift-click a full tank into the "
                            + ShowcaseSteps.icon(TerminalContent.TERMINAL.get()) + " terminal",
                            "its chemical becomes an ingredient"));
            case MEKANISM_CRAFTING -> List.of(ShowcaseSteps.online(),
                    ShowcaseSteps.auto("Watch the " + icon("chemical_infuser") + " infuser",
                            "hydrogen chloride arrives", reaches("hydrogen_chloride", 1)),
                    ShowcaseSteps.manual("Request hydrogen chloride in the " + terminal + " terminal",
                            "the CPU runs the job again"));
            case MEKANISM_DISPLAY -> List.of(ShowcaseSteps.online(),
                    ShowcaseSteps.auto("Watch the " + ShowcaseSteps.icon(Items.REDSTONE_LAMP) + " lamp",
                            "lit: over 10,000 mB hydrogen", ShowcaseSteps.lit(11, 1, Showcase.SPINE + 1)),
                    ShowcaseSteps.auto("Fill " + tank + " tanks from hydrogen in the " + terminal + " terminal",
                            "under 8,000 mB the lamp goes out", ShowcaseSteps.drops(h, LAMP_OFF)),
                    ShowcaseSteps.manual("Look at the display wall", "a line graph of the hydrogen"));
            case MEKANISM_RADIOACTIVE -> List.of(ShowcaseSteps.online(),
                    ShowcaseSteps.auto("Watch the hydrogen " + tank + " tank", "its hydrogen goes into the cells",
                            ShowcaseSteps.reaches(h, 8_000)),
                    ShowcaseSteps.manual("Point Jade at the waste barrel",
                            "still full: cells refuse radioactive chemicals"));
            case MEKANISM_ORE -> List.of(ShowcaseSteps.online(),
                    ShowcaseSteps.auto("Watch the " + icon("purification_chamber") + " purification chamber",
                            "raw iron goes in", fedFrom(item(Items.RAW_IRON), 64)),
                    ShowcaseSteps.auto("Watch the " + icon("enrichment_chamber") + " enrichment chamber",
                            "iron dust arrives in the network",
                            ShowcaseSteps.reaches(item(item("dust_iron").orElse(Items.AIR)), 1)),
                    ShowcaseSteps.manual("Open the " + terminal + " terminal", "clumps and dust pass through"));
            case MEKANISM_FUEL -> List.of(ShowcaseSteps.online(),
                    ShowcaseSteps.auto("Watch the " + icon("isotopic_centrifuge") + " centrifuge",
                            "its fuel arrives; the tank is full", reaches("fissile_fuel", 1)),
                    ShowcaseSteps.manual("Point Jade at the fuel " + tank + " tank", "4,000 mB of fissile fuel"),
                    ShowcaseSteps.manual("Take fuel out of the tank", "the export port tops it up"));
            case MEKANISM_UNIVERSAL -> List.of(ShowcaseSteps.online(),
                    ShowcaseSteps.manual("Open the " + terminal + " terminal", "items, fluids and chemicals listed"),
                    ShowcaseSteps.auto("Click the terminal with the full oxygen " + tank + " tank",
                            "the same cell takes the oxygen", rises("oxygen", 8_000)),
                    ShowcaseSteps.manual("Point Jade at the " + ShowcaseSteps.icon(DriveContent.DRIVE.get()) + " drive",
                            "one cell, three types"));
            default -> throw new IllegalArgumentException("not a Mekanism station: " + station);
        };
    }

    /**
     * The network holds less than the {@code stocked} amount of {@code key} it was given, once that stock is in (a port
     * may take it before a check ever sees all of it).
     */
    private static ShowcaseSteps.Detector fedFrom(StoredKey<?> key, long stocked) {
        return spot -> {
            NetworkState network = spot.network();
            return network != null && network.isPowered() && !Showcase.stockPending(spot.level, network)
                    && network.contents().amount(key) < stocked ? Check.DONE : Check.OPEN;
        };
    }

    private static String icon(String path) {
        return ShowcaseSteps.icon(item(path).orElse(Items.AIR));
    }

    private static ShowcaseSteps.Detector reaches(String path, long amount) {
        Optional<StoredKey<?>> key = chemical(path);
        return key.isEmpty() ? spot -> Check.OPEN : ShowcaseSteps.reaches(key.get(), amount);
    }

    private static ShowcaseSteps.Detector drops(String path, long from) {
        Optional<StoredKey<?>> key = chemical(path);
        return key.isEmpty() ? spot -> Check.OPEN : ShowcaseSteps.drops(key.get(), from);
    }

    private static ShowcaseSteps.Detector rises(String path, long base) {
        Optional<StoredKey<?>> key = chemical(path);
        return key.isEmpty() ? spot -> Check.OPEN : ShowcaseSteps.rises(key.get(), base);
    }
}
