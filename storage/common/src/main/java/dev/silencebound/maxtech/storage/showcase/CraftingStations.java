package dev.silencebound.maxtech.storage.showcase;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.showcase.PadZone;
import dev.silencebound.maxtech.lib.api.showcase.StationPad;
import dev.silencebound.maxtech.lib.api.showcase.StepResult;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.cell.CellCasing;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterContent;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.record.RecordContent;
import dev.silencebound.maxtech.storage.crafting.share.ShareContent;
import dev.silencebound.maxtech.storage.crafting.stock.StockKeeperBlockEntity;
import dev.silencebound.maxtech.storage.crafting.stock.StockKeeperContent;
import dev.silencebound.maxtech.storage.crafting.stock.StockRule;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.crafting.CraftingDetail;
import dev.silencebound.maxtech.storage.machine.MachineContent;
import dev.silencebound.maxtech.storage.machine.StorageMachineBlockEntity;
import dev.silencebound.maxtech.storage.material.MaterialContent;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageNetworks;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingTerminalContent;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.EditorPayloads;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/**
 * The crafting stations: the Recipe Book with a Crafter, the encoding terminal, the stock keeper, the crafting card
 * with an interface working a furnace, crafting progress, CPU clusters and Storage's machines. Server thread for the
 * builds and checks.
 */
final class CraftingStations {
    static final StoredKey<?> STICK = StorageStations.item(Items.STICK);
    static final StoredKey<?> IRON_INGOT = StorageStations.item(Items.IRON_INGOT);

    private CraftingStations() {
    }

    static void register() {
        crafting();
        encoding();
        keeper();
        card();
        progress();
        cpus();
        machines();
    }

    /** Machinery dx of the usual parts: a drive, a CPU (lane east of it), a worker or Crafter and the library. */
    private static final int DRIVE_DX = 1;
    private static final int CPU_DX = 2;
    private static final int WORKER_DX = 7;
    private static final int LIBRARY_DX = 9;

    /** Whether the network's Recipe Book can make {@code key}. */
    static boolean inBook(StationPad pad, StoredKey<?> key) {
        NetworkState network = Checks.network(pad, Checks.HUB);
        return network != null && !network.recipes().snapshot().recipesFor(key).isEmpty();
    }

    /**
     * Background crafts of four at a time: a job hands its results over only when it ends, so small jobs show results
     * soon; the stock keeper's sticks and the card's ingots come in jobs of 4.
     */
    private static void limitJobs(Kit kit, BlockPos controller) {
        kit.site.limitJobs(controller);
    }

    /** Asks the network at the hub for {@code amount} of {@code key}; the reason when it is refused, else null. */
    static @Nullable String request(StationPad pad, StoredKey<?> key, long amount, @Nullable UUID[] job) {
        NetworkState network = Checks.network(pad, Checks.HUB);
        if (network == null) {
            return "no network";
        }
        CraftingPlanner.Result plan = CraftingPlanner.planNow(network, key, amount);
        JobQueue.Submission sent = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                JobQueue.Request.player(UUID.randomUUID()));
        sent.job().ifPresent(found -> job[0] = found.id());
        return sent.job().isEmpty() ? String.valueOf(sent.refusal()) : null;
    }

    /** What became of job {@code id}: its state, or "done" once it is gone. */
    static String jobState(StationPad pad, @Nullable UUID id) {
        if (id == null) {
            return "none";
        }
        CraftingJob job = CraftingJobs.get(pad.level()).get(id);
        return job == null ? "done" : String.valueOf(job.state());
    }

    /** The common part of the crafting stations: network, drive, CPU, terminal. */
    private static BlockPos base(Kit kit) {
        BlockPos controller = kit.network();
        kit.drive(PadZone.MACHINERY, DRIVE_DX, StorageStations.itemCell(CellCasing.LARGE));
        kit.cpu(PadZone.MACHINERY, CPU_DX, 0, Kit.MACHINE_DZ);
        kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
        return controller;
    }

    /** An encoding terminal beside the base's terminal, to open the Recipe Book from. */
    private static void encodingTerminal(Kit kit) {
        kit.place(PadZone.CONTROLS, 3, 0, Kit.ROW, EncodingTerminalContent.TERMINAL.get(), Direction.NORTH);
    }

    // Recipe Book and Crafter.

    private static void crafting() {
        Def def = Def.of("crafting", StorageShowcase.CRAFTING, "Autocrafting", "Book and Crafter");
        Def.Reason noRecipe = def.reason("no_recipe", "Expected the sticks recipe in the Recipe Book");
        Def.Reason refused = def.reason("refused", "Expected the sticks job to start; it was refused: %s");
        Def.Reason noSticks = def.reason("no_sticks", "Expected 4 sticks from the Crafter, found %s; the job is %s");
        String[] refusal = {""};
        @Nullable
        UUID[] job = {null};
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Open the Recipe Book from the Encoding Terminal",
                        "planks to sticks, from the Recipe Library, enabled",
                        Checks.when(pad -> inBook(pad, STICK), pad -> noRecipe.of()))
                .step("Request sticks in the terminal", "the planner shows the steps; the CPU runs them on the Crafter",
                        (pad, ticks) -> {
                            if (ticks == 0) {
                                job[0] = null;
                                String why = request(pad, STICK, 4, job);
                                refusal[0] = why == null ? "" : why;
                            }
                            if (!refusal[0].isEmpty()) {
                                return StepResult.fail(refused.of(refusal[0]));
                            }
                            long sticks = Checks.count(pad, Checks.HUB, STICK);
                            return Checks.until(ticks, sticks >= 4, () -> noSticks.of(sticks, jobState(pad, job[0])));
                        })
                .step("Open the Crafter", "idle, busy or stuck, and why; the item it crafts turns behind its glass")
                .step("Open the CPU core", "tier, parts and the running job")
                .step("Tick the recipe in the Recipe Book, then Copy selected at the library core",
                        "the recipe data holds the recipe; Import adds it to another library")
                .items(() -> List.of(new ItemStack(ShareContent.RECIPE_DATA.get()),
                        new ItemStack(CrafterContent.CRAFTER.get()), new ItemStack(LibraryContent.CORE.get()),
                        new ItemStack(LibraryContent.SHELF.get()), new ItemStack(LibraryContent.MEMORY_1.get()),
                        new ItemStack(Items.OAK_PLANKS, 16)))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = base(kit);
                    kit.place(PadZone.MACHINERY, WORKER_DX, 0, Kit.MACHINE_DZ, CrafterContent.CRAFTER.get(),
                            Direction.NORTH);
                    kit.library(PadZone.MACHINERY, LIBRARY_DX, 0, Kit.MACHINE_DZ, Direction.SOUTH,
                            () -> List.of(Site.STICKS));
                    encodingTerminal(kit);
                    limitJobs(kit, controller);
                    kit.stock(controller, StorageStations.item(Items.OAK_PLANKS), 256);
                    kit.marker(2, PadZone.CONTROLS, 3, 0);
                    kit.marker(4, PadZone.MACHINERY, WORKER_DX, 1);
                    kit.marker(5, PadZone.MACHINERY, CPU_DX, 0);
                    kit.marker(6, PadZone.MACHINERY, LIBRARY_DX, 1);
                });
    }

    // Encoding terminal: writes recipes into the book; a Crafter and an interface on a furnace to run them.

    private static final int ENCODING_DX = 2;
    private static final int ENCODING_CRAFTER_DX = 5;
    private static final Checks.At ENCODING = new Checks.At(PadZone.CONTROLS, ENCODING_DX, 0, Kit.ROW);

    /** Whether the network offers a Crafter and a machine worker, as the encoding terminal's "runs on" lists them. */
    private static boolean offersBoth(StationPad pad) {
        NetworkState network = Checks.network(pad, Checks.HUB);
        if (network == null) {
            return false;
        }
        boolean crafter = false;
        boolean machine = false;
        for (WorkerType type : EditorPayloads.workers(network)) {
            crafter |= type instanceof WorkerType.Crafter;
            machine |= type instanceof WorkerType.Machine;
        }
        return crafter && machine;
    }

    private static void encoding() {
        Def def = Def.of("encoding", StorageShowcase.CRAFTING, "Encoding Terminal", "Write recipes");
        Def.Reason noWorkers = def.reason("no_workers",
                "Expected the network to offer the Crafter and the furnace's interface as workers");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Open the Encoding Terminal", "the network's items on top, the encoding panel under them",
                        Checks.online(ENCODING))
                .step("Take planks from the grid, click two input cells one above the other",
                        "the cells show planks and the output 4 sticks; the planks stay on the cursor")
                .step("With JEI, REI or EMI, press + on a recipe", "the cells, mode and worker fill; nothing is saved")
                .step("Pick the processing tab, put raw iron in a cell and an iron ingot in an output",
                        "the chip under Save says it runs on the furnace",
                        Checks.when(CraftingStations::offersBoth, pad -> noWorkers.of()))
                .step("Press the gear beside Save", "More: runs on, priority, amount of the selected cell, enabled")
                .step("Press Save", "the recipe goes into the Recipe Book; the cells stay")
                .step("Press the Recipe Book button in the left toolbar",
                        "the book lists the sticks recipe and yours; Escape goes back")
                .items(() -> List.of(new ItemStack(EncodingTerminalContent.TERMINAL.get()),
                        new ItemStack(EncodingTerminalContent.TERMINAL_PART_ITEM.get())))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = kit.network();
                    kit.drive(PadZone.MACHINERY, DRIVE_DX, StorageStations.itemCell(CellCasing.LARGE));
                    kit.place(PadZone.MACHINERY, ENCODING_CRAFTER_DX, 0, Kit.MACHINE_DZ, CrafterContent.CRAFTER.get(),
                            Direction.NORTH);
                    furnace(kit);
                    kit.library(PadZone.MACHINERY, LIBRARY_DX, 0, Kit.MACHINE_DZ, Direction.SOUTH,
                            () -> List.of(Site.STICKS));
                    kit.place(PadZone.CONTROLS, ENCODING_DX, 0, Kit.ROW, EncodingTerminalContent.TERMINAL.get(),
                            Direction.NORTH);
                    kit.stock(controller, StorageStations.item(Items.OAK_PLANKS), 256);
                    kit.stock(controller, StorageStations.item(Items.RAW_IRON), 64);
                    kit.stock(controller, StorageStations.COBBLE, 256);
                    kit.marker(2, PadZone.CONTROLS, ENCODING_DX, 0);
                    kit.marker(5, PadZone.MACHINERY, WORKER_DX, 1);
                });
    }

    // Stock keeper.

    private static void keeper() {
        Def def = Def.of("keeper", StorageShowcase.CRAFTING, "Stock keeper", "Keeps 32 sticks");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Watch the stock keeper", "sticks arrive in batches until 32 are stored",
                        Checks.atLeast(STICK, 4))
                .step("Open the stock keeper", "the rule: keep 32 sticks, batches of 16")
                .step("Take sticks out in the terminal", "the keeper crafts them again")
                .items(() -> List.of(new ItemStack(StockKeeperContent.KEEPER.get()))).build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = base(kit);
                    kit.place(PadZone.MACHINERY, WORKER_DX, 0, Kit.MACHINE_DZ, CrafterContent.CRAFTER.get(),
                            Direction.NORTH);
                    kit.library(PadZone.MACHINERY, LIBRARY_DX, 0, Kit.MACHINE_DZ, Direction.SOUTH,
                            () -> List.of(Site.STICKS));
                    BlockPos keeperPos = kit.place(PadZone.INPUTS, 1, 0, Kit.ROW, StockKeeperContent.KEEPER.get(),
                            null);
                    // The rule goes in once the book has the sticks recipe: a request refused before that would wait
                    // crafting.stockRetryTicks to ask again.
                    ServerLevel level = kit.level;
                    Later.task(level, keeperPos, () -> {
                        if (!(level.getBlockEntity(keeperPos) instanceof StockKeeperBlockEntity keeper)) {
                            return true;
                        }
                        NetworkState network = StorageNetworks.network(level, StorageNetworks.ID, controller);
                        if (network == null || network.recipes().snapshot().recipesFor(STICK).isEmpty()) {
                            return false;
                        }
                        keeper.worker().setRule(0,
                                StockRule.EMPTY.withKey(ItemKey.of(Items.STICK)).withKeep(32).withBatch(16));
                        return true;
                    });
                    kit.frameOn(PadZone.INPUTS, 1, 0, Kit.ROW, new ItemStack(Items.STICK));
                    limitJobs(kit, controller);
                    kit.stock(controller, StorageStations.item(Items.OAK_PLANKS), 256);
                    kit.marker(2, PadZone.INPUTS, 1, 0);
                    kit.marker(4, PadZone.CONTROLS, 2, 0);
                });
    }

    // Crafting card: an interface works a furnace for the Recipe Book; an export port's card orders ingots.

    private static final Checks.At FURNACE = new Checks.At(PadZone.MACHINERY, WORKER_DX, 0, Kit.MACHINE_DZ - 1);

    /** The furnace in front of the interface, with coal, which the interface works. */
    private static void furnace(Kit kit) {
        kit.worker(PadZone.MACHINERY, WORKER_DX, 0, Kit.MACHINE_DZ);
        kit.set(PadZone.MACHINERY, WORKER_DX, 0, Kit.MACHINE_DZ - 1,
                Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        if (kit.level.getBlockEntity(
                kit.pos(PadZone.MACHINERY, WORKER_DX, 0, Kit.MACHINE_DZ - 1)) instanceof Container furnace) {
            furnace.setItem(1, new ItemStack(Items.COAL, 64));
        }
    }

    private static void card() {
        Def def = Def.of("card", StorageShowcase.CRAFTING, "Crafting card", "Card, interface");
        Def.Reason noRecipe = def.reason("no_recipe", "Expected the furnace's detected smelting recipe in the book");
        Def.Reason noIron = def.reason("no_iron", "Expected the interface to put raw iron into the furnace");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Open the Recipe Book from the Encoding Terminal",
                        "the furnace's smelting recipe, detected through the interface, enabled",
                        Checks.when(pad -> inBook(pad, IRON_INGOT), pad -> noRecipe.of()))
                .step("Watch the furnace", "the interface puts raw iron in for the export port's card",
                        Checks.when(
                                pad -> pad.level().getBlockEntity(FURNACE.apply(pad)) instanceof Container furnace
                                        && (!furnace.getItem(0).isEmpty() || !furnace.getItem(2).isEmpty()),
                                pad -> noIron.of()))
                .step("Wait a little", "iron ingots arrive in the export port's chest (left)")
                .step("Open the export port", "the crafting card in its card slot")
                .step("Press Record once in the interface's mode tab, smelt one raw iron by hand",
                        "the recording opens in the editor when you open the Recipe Book")
                .items(() -> List.of(new ItemStack(RecordContent.RECORDER.get()),
                        new ItemStack(PortContent.CRAFTING_CARD.get()), new ItemStack(Items.RAW_IRON, 8),
                        new ItemStack(Items.COAL, 8)))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = base(kit);
                    furnace(kit);
                    kit.library(PadZone.MACHINERY, LIBRARY_DX, 0, Kit.MACHINE_DZ, Direction.SOUTH,
                            () -> kit.site.smelting());
                    encodingTerminal(kit);
                    PortBlockEntity export = kit.entity(kit.port(PadZone.INPUTS, 1), PortBlockEntity.class);
                    if (export != null) {
                        export.setMode(PortMode.EXPORT);
                        // The port exports all it sees, so a filter keeps the raw iron in the network.
                        export.filter().setItem(0, new ItemStack(Items.IRON_INGOT));
                        export.worker().cards().setItem(0, new ItemStack(PortContent.CRAFTING_CARD.get()));
                    }
                    kit.chest(PadZone.INPUTS, 1, 0, Kit.ROW - 1);
                    kit.frameOn(PadZone.INPUTS, 1, 0, Kit.ROW - 1, new ItemStack(Items.IRON_INGOT));
                    limitJobs(kit, controller);
                    kit.stock(controller, StorageStations.item(Items.RAW_IRON), 256);
                    kit.stock(controller, StorageStations.item(Items.COAL), 64);
                    kit.marker(2, PadZone.CONTROLS, 3, 0);
                    kit.marker(3, PadZone.MACHINERY, WORKER_DX - 1, 1);
                    kit.marker(4, PadZone.INPUTS, 0, Kit.ROW - 1);
                    kit.marker(6, PadZone.MACHINERY, WORKER_DX + 1, 1);
                });
    }

    // Crafting progress: a job for 8 ingots with 5 raw iron, a blockers wall and a steps wall.

    private static final Checks.At BLOCKERS = LogicStations.wallAt(PadZone.OUTPUTS, 0, Kit.ROW);
    private static final Checks.At STEPS = LogicStations.wallAt(PadZone.INPUTS, 0, Kit.ROW);

    private static void progress() {
        Def def = Def.of("progress", StorageShowcase.CRAFTING, "Job progress", "Job short of iron");
        Def.Reason noBlocker = def.reason("no_blocker", "Expected the job to wait for raw iron");
        Def.Reason noSteps = def.reason("no_steps", "Expected the left wall to show the job's steps");
        def.step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Look at the blockers wall (right)", "the job waits for 3 raw iron", Checks.when(pad -> {
                    NetworkState network = Checks.network(pad, Checks.HUB);
                    return network != null && LogicStations.shows(pad, BLOCKERS, DisplaySourceKind.CRAFTING_BLOCKERS)
                            && !CraftingDetail.rows(network, CraftingDetail.View.BLOCKERS, null).rows().isEmpty();
                }, pad -> noBlocker.of()))
                .step("Look at the steps wall (left)", "the smelting step with its done count",
                        Checks.when(pad -> LogicStations.shows(pad, STEPS, DisplaySourceKind.CRAFTING_STEPS),
                                pad -> noSteps.of()))
                .step("Put 3 raw iron into the terminal", "the job goes on and finishes")
                .items(() -> List.of(new ItemStack(Items.RAW_IRON, 3))).build(pad -> {
                    Kit kit = new Kit(pad);
                    BlockPos controller = base(kit);
                    furnace(kit);
                    kit.library(PadZone.MACHINERY, LIBRARY_DX, 0, Kit.MACHINE_DZ, Direction.SOUTH,
                            () -> kit.site.smelting());
                    kit.stock(controller, StorageStations.item(Items.RAW_IRON), 5);
                    BlockPos blockers = LogicStations.wall(kit, PadZone.OUTPUTS, 0, Kit.ROW, 4, 3);
                    LogicStations.show(kit, blockers,
                            DisplaySettings.DEFAULT.withSource(DisplaySourceKind.CRAFTING_BLOCKERS));
                    BlockPos steps = LogicStations.wall(kit, PadZone.INPUTS, 0, Kit.ROW, 4, 3);
                    LogicStations.show(kit, steps,
                            DisplaySettings.DEFAULT.withSource(DisplaySourceKind.CRAFTING_STEPS));
                    Later.task(kit.level, controller, () -> requestIngots(kit.level, controller));
                    kit.marker(2, PadZone.OUTPUTS, 1, Kit.ROW - 1);
                    kit.marker(3, PadZone.INPUTS, 2, Kit.ROW - 1);
                    kit.marker(4, PadZone.CONTROLS, 2, 0);
                });
    }

    /**
     * Asks for 8 ingots once the network is powered, stocked and an interface runs the book's smelting recipe; true
     * once asked or refused.
     */
    private static boolean requestIngots(ServerLevel level, BlockPos controller) {
        NetworkState network = StorageNetworks.network(level, StorageNetworks.ID, controller);
        if (network == null || !network.isPowered() || Later.stockPending(level, network)
                || network.recipes().snapshot().recipesFor(IRON_INGOT).isEmpty()) {
            return false;
        }
        CraftingPlanner.Result plan = CraftingPlanner.planNow(network, IRON_INGOT, 8);
        JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                JobQueue.Request.player(UUID.randomUUID()));
        return true;
    }

    // CPU clusters of tiers 1 to 3.

    /** Machinery dx of the three cores; each has its lane east of it, its storage north. */
    private static final int[] CORE_DX = {0, 3, 7};

    private static void cpus() {
        Def.of("cpus", StorageShowcase.CRAFTING, "CPU clusters", "Tiers 1 to 3")
                .step("Walk up to the pad", "the controller is online and powered", Checks.online())
                .step("Open each CPU core", "tier, parts and the running job; the second has a cache")
                .step("Look at the co-processors on top", "basic, advanced and elite add 1, 4 and 16 lanes")
                .items(() -> List.of(new ItemStack(CpuContent.CORE_1.get()), new ItemStack(CpuContent.STORAGE.get()),
                        new ItemStack(CpuContent.LANE.get()), new ItemStack(CpuContent.CACHE.get())))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    kit.network();
                    Block[] cores = {CpuContent.CORE_1.get(), CpuContent.CORE_2.get(), CpuContent.CORE_3.get()};
                    Block[] co = {CpuContent.CO_PROCESSOR_BASIC.get(), CpuContent.CO_PROCESSOR_ADVANCED.get(),
                            CpuContent.CO_PROCESSOR_ELITE.get()};
                    for (int i = 0; i < 3; i++) {
                        int dx = CORE_DX[i];
                        kit.place(PadZone.MACHINERY, dx, 0, Kit.MACHINE_DZ, cores[i], null);
                        kit.place(PadZone.MACHINERY, dx, 0, Kit.MACHINE_DZ - 1, CpuContent.STORAGE.get(), null);
                        kit.place(PadZone.MACHINERY, dx + 1, 0, Kit.MACHINE_DZ, CpuContent.LANE.get(), null);
                        kit.place(PadZone.MACHINERY, dx, 1, Kit.MACHINE_DZ - 1, co[i], null);
                    }
                    kit.place(PadZone.MACHINERY, CORE_DX[1], 0, Kit.MACHINE_DZ - 2, CpuContent.CACHE.get(), null);
                    kit.place(PadZone.CONTROLS, 2, 0, Kit.ROW, TerminalContent.TERMINAL.get(), Direction.NORTH);
                    kit.marker(2, PadZone.MACHINERY, CORE_DX[1] + 1, 1);
                    kit.marker(3, PadZone.MACHINERY, CORE_DX[2] + 1, 1);
                });
    }

    // Machines: each beside its own fuel generator, no network.

    /** Machinery dx of the generators; each machine stands east of its generator. */
    private static final int[] GENERATOR_DX = {0, 4, 8};

    private static boolean working(StationPad pad, int dx) {
        return pad.blockEntity(pad.pos(PadZone.MACHINERY, dx, 0, Kit.MACHINE_DZ), StorageMachineBlockEntity.class)
                .map(machine -> {
                    if (machine.duration() > 0) {
                        return true;
                    }
                    for (int i = 0; i < machine.outputs().size(); i++) {
                        if (!machine.outputs().stack(i).isEmpty()) {
                            return true;
                        }
                    }
                    return false;
                }).orElse(false);
    }

    private static void machines() {
        Def def = Def.of("machines", StorageShowcase.CRAFTING, "Machines", "Own generators");
        Def.Reason idle = def.reason("idle", "Expected the %s to work");
        def.step("Watch the fuel generators", "they burn coal",
                Checks.when(pad -> pad
                        .blockEntity(pad.pos(PadZone.MACHINERY, GENERATOR_DX[0], 0, Kit.MACHINE_DZ),
                                StorageMachineBlockEntity.class)
                        .map(generator -> generator.duration() > 0 || generator.inputs().stack(0).getCount() < 64)
                        .orElse(false), pad -> idle.of("fuel generator")))
                .step("Watch the lithograph (left)", "it starts making wafers",
                        Checks.when(pad -> working(pad, GENERATOR_DX[0] + 1), pad -> idle.of("lithograph")))
                .step("Watch the fabricator", "it starts making wire",
                        Checks.when(pad -> working(pad, GENERATOR_DX[1] + 1), pad -> idle.of("fabricator")))
                .step("Watch the assembler (right)", "it starts making a processor",
                        Checks.when(pad -> working(pad, GENERATOR_DX[2] + 1), pad -> idle.of("assembler")))
                .step("Open a machine", "progress, energy and slots").items(() -> List.of(new ItemStack(Items.COAL, 64),
                        new ItemStack(MaterialContent.SILICON.get(), 64), new ItemStack(Items.COPPER_INGOT, 64)))
                .build(pad -> {
                    Kit kit = new Kit(pad);
                    Block[] machines = {MachineContent.LITHOGRAPH.get(), MachineContent.FABRICATOR.get(),
                            MachineContent.ASSEMBLER.get()};
                    ItemStack[][] inputs = {{new ItemStack(MaterialContent.SILICON.get(), 16)},
                            {new ItemStack(Items.COPPER_INGOT, 16)},
                            {new ItemStack(MaterialContent.LOGIC_DIE.get(), 4),
                                    new ItemStack(MaterialContent.INSULATED_COPPER_WIRE.get(), 8),
                                    new ItemStack(MaterialContent.OSCILLATOR.get(), 4),
                                    new ItemStack(MaterialContent.CIRCUIT_BOARD.get(), 4)}};
                    for (int i = 0; i < 3; i++) {
                        int dx = GENERATOR_DX[i];
                        kit.machine(PadZone.MACHINERY, dx, 0, Kit.MACHINE_DZ, Direction.NORTH,
                                MachineContent.FUEL_GENERATOR.get(), new ItemStack(Items.COAL, 64));
                        kit.machine(PadZone.MACHINERY, dx + 1, 0, Kit.MACHINE_DZ, Direction.NORTH, machines[i],
                                inputs[i]);
                        kit.frameOn(PadZone.MACHINERY, dx + 1, 0, Kit.MACHINE_DZ, inputs[i][0].copyWithCount(1));
                        kit.marker(i + 2, PadZone.MACHINERY, dx + 1, Kit.MACHINE_DZ - 1);
                    }
                    kit.marker(1, PadZone.MACHINERY, GENERATOR_DX[0], Kit.MACHINE_DZ - 1);
                });
    }
}
