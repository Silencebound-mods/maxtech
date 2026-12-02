package dev.silencebound.maxtech.storage.dev;

// PLATFORM-LEAK: transfer types to stock networks and machines; allowed in common (ADR-0002).
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.storage.energy.ItemEnergy;
import dev.silencebound.maxtech.lib.api.conduit.ConduitType;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.lib.conduit.ConduitBlockEntity;
import dev.silencebound.maxtech.lib.facade.Facades;
import dev.silencebound.maxtech.lib.tool.layer.ConduitLayerContent;
import dev.silencebound.maxtech.lib.tool.layer.ConduitLayerItem;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeIndex;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfBlockEntity;
import dev.silencebound.maxtech.storage.bulk.BulkContent;
import dev.silencebound.maxtech.storage.bulk.BulkDriveBlockEntity;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.cable.CableLook;
import dev.silencebound.maxtech.storage.cable.StorageCableBlock;
import dev.silencebound.maxtech.storage.cell.CellCasing;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.cell.CellData;
import dev.silencebound.maxtech.storage.cell.StorageCellItem;
import dev.silencebound.maxtech.storage.condition.ConditionContent;
import dev.silencebound.maxtech.storage.condition.ConditionSettings;
import dev.silencebound.maxtech.storage.condition.ConditionSwitchBlockEntity;
import dev.silencebound.maxtech.storage.condition.ConditionType;
import dev.silencebound.maxtech.storage.controller.ClusterStats;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.controller.card.CardContent;
import dev.silencebound.maxtech.storage.controller.card.CardKind;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.creative.CreativeEnergyContent;
import dev.silencebound.maxtech.storage.energy.EnergyContent;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.job.CraftLimits;
import dev.silencebound.maxtech.storage.crafting.stock.StockKeeperBlockEntity;
import dev.silencebound.maxtech.storage.crafting.stock.StockKeeperContent;
import dev.silencebound.maxtech.storage.crafting.stock.StockRule;
import dev.silencebound.maxtech.storage.display.DisplayContent;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.drive.DriveContent;
import dev.silencebound.maxtech.storage.hub.HubContent;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.logic.LogicGraph;
import dev.silencebound.maxtech.storage.logic.controller.LogicContent;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.machine.MachineContent;
import dev.silencebound.maxtech.storage.machine.ModuleContent;
import dev.silencebound.maxtech.storage.machine.StorageMachineBlockEntity;
import dev.silencebound.maxtech.storage.material.MaterialContent;
import dev.silencebound.maxtech.storage.material.VoidCrystalContent;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.NetworkContent;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.network.StorageNetworks;
import dev.silencebound.maxtech.storage.p2p.P2PBlockEntity;
import dev.silencebound.maxtech.storage.p2p.P2PContent;
import dev.silencebound.maxtech.storage.p2p.P2PKind;
import dev.silencebound.maxtech.storage.p2p.P2PRole;
import dev.silencebound.maxtech.storage.p2p.P2PSettings;
import dev.silencebound.maxtech.storage.part.CablePart;
import dev.silencebound.maxtech.storage.part.CableParts;
import dev.silencebound.maxtech.storage.part.PartType;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.research.StorageResearch;
import dev.silencebound.maxtech.storage.sensor.SensorContent;
import dev.silencebound.maxtech.storage.signal.AntennaLinking;
import dev.silencebound.maxtech.storage.signal.SignalContent;
import dev.silencebound.maxtech.storage.signal.WirelessTerminalItem;
import dev.silencebound.maxtech.storage.storagechest.StorageChestContent;
import dev.silencebound.maxtech.storage.subnet.SubnetBlockEntity;
import dev.silencebound.maxtech.storage.subnet.SubnetContent;
import dev.silencebound.maxtech.storage.subnet.SubnetMode;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.crafting.CraftingTerminalContent;
import dev.silencebound.maxtech.storage.tool.belt.BeltContent;
import dev.silencebound.maxtech.storage.tool.blueprint.BlueprintContent;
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
import dev.silencebound.maxtech.storage.world.WorldDeviceBlockEntity;
import dev.silencebound.maxtech.storage.dev.ShowcaseBridges.Foreign;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandlerUtil;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/**
 * Builds the dev showcase: one fenced 15 x 15 pad per {@link ShowcaseStation} on a floor it lays itself, each wired,
 * powered by a creative energy source and stocked, with small display labels naming what each part does. Dev tooling
 * only; the NeoForge glue registers the command outside production. Everything is placed with plain {@code setBlock}
 * calls and configured through the same block-entity methods the GameTests use, so a station works without a player
 * touching it.
 */
public final class Showcase {
    /** Pad size along x and z. */
    public static final int PAD = 15;
    /** Distance between neighbouring pads. */
    public static final int STEP = PAD + 2;
    /** Pads in a row; the next one starts a new row to the south, so a full build stays a walkable block. */
    public static final int ROW = 5;
    /** Air cleared above the floor. */
    private static final int HEIGHT = 6;
    private static final StoredKey<?> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    /** The areas of every build since the server started, per level, so {@code clear} finds them all. */
    private static final Map<ServerLevel, List<AABB>> BUILDS = Collections.synchronizedMap(new WeakHashMap<>());

    /** Ticks a queued stock waits for its network before it is dropped. */
    private static final int STOCK_PATIENCE = 200;
    /** Ticks a queued task (a foreign network booting, a controller placed later) may take. */
    private static final int TASK_PATIENCE = 600;
    private static final List<Stock> PENDING = new ArrayList<>();
    private static final List<Graphs> PENDING_GRAPHS = new ArrayList<>();
    private static final List<Pending> PENDING_TASKS = new ArrayList<>();

    private Showcase() {
    }

    /** Stock waiting for its network to form; networks are built on the level tick, not when a block is placed. */
    private static final class Stock {
        final ServerLevel level;
        final BlockPos node;
        final StoredKey<?> key;
        final long amount;
        int age;

        Stock(ServerLevel level, BlockPos node, StoredKey<?> key, long amount) {
            this.level = level;
            this.node = node;
            this.key = key;
            this.amount = amount;
        }
    }

    /**
     * Graphs for a Logic Controller, saved once its network has formed and its stock is in, so a graph that acts on its
     * first look (a craft when sticks are short) sees the stock.
     */
    private static final class Graphs {
        final ServerLevel level;
        final BlockPos controller;
        final List<String> names;
        final List<LogicGraph<LogicKey>> graphs;
        int age;

        Graphs(ServerLevel level, BlockPos controller, List<String> names, List<LogicGraph<LogicKey>> graphs) {
            this.level = level;
            this.controller = controller;
            this.names = names;
            this.graphs = graphs;
        }
    }

    /** Work at a spot of a station that waits for later ticks; dropped when its spot is cleared. */
    private static final class Pending {
        final ServerLevel level;
        final BlockPos pos;
        final ShowcaseBridges.Task task;
        int age;

        Pending(ServerLevel level, BlockPos pos, ShowcaseBridges.Task task) {
            this.level = level;
            this.pos = pos.immutable();
            this.task = task;
        }
    }

    /** Whether stock, logic graphs or tasks are still waiting. */
    public static boolean stocking() {
        return !PENDING.isEmpty() || !PENDING_GRAPHS.isEmpty() || !PENDING_TASKS.isEmpty();
    }

    /**
     * Stores queued stock whose network has formed; called at the end of each server tick by the NeoForge glue. Cheap
     * when nothing is queued. Server thread only.
     */
    public static void tick() {
        ShowcaseBoards.tick();
        if (PENDING.isEmpty() && PENDING_GRAPHS.isEmpty() && PENDING_TASKS.isEmpty()) {
            return;
        }
        for (int i = PENDING_TASKS.size() - 1; i >= 0; i--) {
            Pending pending = PENDING_TASKS.get(i);
            if (pending.task.tick() || ++pending.age > TASK_PATIENCE) {
                PENDING_TASKS.remove(i);
            }
        }
        for (int i = PENDING.size() - 1; i >= 0; i--) {
            Stock stock = PENDING.get(i);
            NetworkState network = StorageNetworks.network(stock.level, StorageNetworks.ID, stock.node);
            if (network == null || !network.isPowered()) {
                if (++stock.age > STOCK_PATIENCE) {
                    PENDING.remove(i);
                }
                continue;
            }
            try (Transaction transaction = Transaction.openRoot()) {
                network.insert(stock.key, stock.amount, transaction);
                transaction.commit();
            }
            PENDING.remove(i);
        }
        for (int i = PENDING_GRAPHS.size() - 1; i >= 0; i--) {
            Graphs pending = PENDING_GRAPHS.get(i);
            if (!(pending.level.getBlockEntity(pending.controller) instanceof LogicControllerBlockEntity controller)
                    || ++pending.age > STOCK_PATIENCE) {
                PENDING_GRAPHS.remove(i);
                continue;
            }
            NetworkState network = controller.network();
            if (network == null || !network.isPowered() || stockWaiting(pending.level, network)) {
                continue;
            }
            for (int g = 0; g < pending.graphs.size(); g++) {
                controller.worker().setGraph(g, pending.names.get(g), pending.graphs.get(g));
            }
            PENDING_GRAPHS.remove(i);
        }
    }

    /**
     * Forgets the step walls' boards, the builds and queued tasks; called by the NeoForge glue when the server stops.
     */
    public static void forget() {
        ShowcaseBoards.forget();
        BUILDS.clear();
        PENDING_TASKS.clear();
        ShowcaseScenes.forget();
    }

    /** Runs {@code task} after each server tick until it is done or {@link #TASK_PATIENCE} ticks have passed. */
    static void later(ServerLevel level, BlockPos pos, ShowcaseBridges.Task task) {
        PENDING_TASKS.add(new Pending(level, pos, task));
    }

    /** Saves {@code graphs} into the Logic Controller at {@code controller} once its network has its stock. */
    static void graphsLater(ServerLevel level, BlockPos controller, List<String> names,
            List<LogicGraph<LogicKey>> graphs) {
        PENDING_GRAPHS.add(new Graphs(level, controller.immutable(), names, graphs));
    }

    /** Queues {@code amount} of {@code key} for the network at {@code node}, stored once it has formed. */
    static void stockLater(ServerLevel level, BlockPos node, StoredKey<?> key, long amount) {
        PENDING.add(new Stock(level, node.immutable(), key, amount));
    }

    /** Drops the queued tasks inside {@code bounds}; their blocks are about to be replaced. */
    static void dropTasks(ServerLevel level, AABB bounds) {
        PENDING_TASKS.removeIf(pending -> pending.level.equals(level) && bounds.contains(pending.pos.getCenter()));
    }

    /** Whether stock queued for {@code network} has not arrived yet. */
    static boolean stockPending(ServerLevel level, NetworkState network) {
        return stockWaiting(level, network);
    }

    /**
     * Fills {@code machine}'s energy buffer and inserts {@code inputs}, noting in {@code warnings} what it did not
     * take.
     */
    static void fillMachine(StorageMachineBlockEntity machine, List<String> warnings, ItemStack... inputs) {
        // The handler caps each insert; a generator accepts none and leaves at once.
        for (int i = 0; i < 1_000; i++) {
            try (Transaction transaction = Transaction.openRoot()) {
                int moved = machine.energyHandler().insert(Integer.MAX_VALUE, transaction);
                transaction.commit();
                if (moved == 0) {
                    break;
                }
            }
        }
        for (ItemStack input : inputs) {
            try (Transaction transaction = Transaction.openRoot()) {
                int moved = ResourceHandlerUtil.insertStacking(machine.items(), ItemResource.of(input),
                        input.getCount(), transaction);
                transaction.commit();
                if (moved < input.getCount()) {
                    warnings.add(machine.getBlockState().getBlock().getName().getString() + " took " + moved + " of "
                            + input);
                }
            }
        }
    }

    private static boolean stockWaiting(ServerLevel level, NetworkState network) {
        for (Stock stock : PENDING) {
            if (stock.level.equals(level)
                    && StorageNetworks.network(level, StorageNetworks.ID, stock.node) == network) {
                return true;
            }
        }
        return false;
    }

    /** Sign lines of the bridges station for a mod that is not loaded. */
    static final String BRIDGE_MISSING = "showcase." + MaxtechStorage.MOD_ID + ".bridges.missing";
    static final String BRIDGE_RUN_WITH = "showcase." + MaxtechStorage.MOD_ID + ".bridges.run_with";

    /** Lang lines for the language provider: sign texts, summaries and command messages. */
    public static Map<String, String> translations() {
        Map<String, String> out = new LinkedHashMap<>();
        for (ShowcaseStation station : ShowcaseStation.values()) {
            out.put(station.nameKey(), station.english());
            for (int line = 1; line <= 3; line++) {
                out.put(station.hintKey(line), station.hints().get(line - 1));
            }
            out.put(station.summaryKey(), station.summary());
        }
        out.put(BRIDGE_MISSING, "is not loaded.");
        out.put(BRIDGE_RUN_WITH, "Run the game with");
        out.putAll(ShowcaseExtras.translations());
        out.putAll(ShowcaseMekanism.translations());
        out.put(Messages.BUILT, "Built %s showcase station(s) from %s; all research done for your team.");
        out.put(Messages.STATION, "%s: %s");
        out.put(Messages.LIST, "Showcase stations (click one to build it here):");
        out.put(Messages.GROUP, "Station group %s: /maxtech_storage showcase %s builds all of it.");
        out.put(Messages.CLEARED, "Removed %s showcase build(s).");
        out.put(Messages.NOTHING, "No showcase build to remove in this dimension.");
        out.put(Messages.WARNING, "Showcase: %s");
        out.put(Messages.TICK, "[tick]");
        out.put(Messages.UNTICK, "[untick]");
        out.put(Messages.NO_STEP, "Step %s of this wall is not ticked by hand, or the wall is gone.");
        out.put(Messages.STEPS_RESET, "Opened every step on %s step wall(s) again.");
        out.put(Messages.NO_STEPS, "No showcase step wall in this dimension.");
        out.put(Messages.SHOOT_BUSY, "A shoot run is already going.");
        out.put(Messages.SHOOT_SKIPPED, "Skipped %s: it needs AE2 and Refined Storage (-PwithAe2=true -PwithRs=true).");
        out.put(Messages.SHOOT_START, "Shooting %s station(s); leave the mouse and keys alone until it is done.");
        out.put(Messages.SHOOT_MISSING, "%s shot(s) were not saved; the log says why.");
        out.put(Messages.SHOOT_DONE, "Saved %s scene shot(s):");
        out.put(Messages.SHOOT_SCENES, "Shooting %s scene(s); leave the mouse and keys alone until it is done.");
        out.put(Messages.SCENE_PLACED, "Placed scene %s with its corner at %s, from %s.");
        out.put(Messages.SCENE_FROM_FILE, "its saved file");
        out.put(Messages.SCENE_FROM_DRAFT, "the code draft");
        out.put(Messages.SCENE_SAVED, "Saved scene %s to %s.");
        out.put(Messages.SCENE_SAVE_FAILED, "Could not save scene %s: %s");
        out.put(Messages.SCENE_NO_REPO,
                "No repository checkout above %s; scene files live in <repo>/docs/release/scenes of a dev run.");
        out.put(Messages.SCENE_NOT_PLACED,
                "Scene %s has not been placed since the server started; place it first or give its corner.");
        return out;
    }

    /** Lang keys of the command's messages. */
    public static final class Messages {
        public static final String BUILT = key("built");
        public static final String STATION = key("station");
        public static final String LIST = key("list");
        public static final String GROUP = key("group");
        public static final String CLEARED = key("cleared");
        public static final String NOTHING = key("nothing");
        public static final String WARNING = key("warning");
        public static final String TICK = key("tick");
        public static final String UNTICK = key("untick");
        public static final String NO_STEP = key("no_step");
        public static final String STEPS_RESET = key("steps_reset");
        public static final String NO_STEPS = key("no_steps");
        public static final String SHOOT_BUSY = key("shoot_busy");
        public static final String SHOOT_SKIPPED = key("shoot_skipped");
        public static final String SHOOT_START = key("shoot_start");
        public static final String SHOOT_MISSING = key("shoot_missing");
        public static final String SHOOT_DONE = key("shoot_done");
        public static final String SHOOT_SCENES = key("shoot_scenes");
        public static final String SCENE_PLACED = key("scene_placed");
        public static final String SCENE_FROM_FILE = key("scene_from_file");
        public static final String SCENE_FROM_DRAFT = key("scene_from_draft");
        public static final String SCENE_SAVED = key("scene_saved");
        public static final String SCENE_SAVE_FAILED = key("scene_save_failed");
        public static final String SCENE_NO_REPO = key("scene_no_repo");
        public static final String SCENE_NOT_PLACED = key("scene_not_placed");

        private Messages() {
        }

        private static String key(String path) {
            return "commands." + MaxtechStorage.MOD_ID + ".showcase." + path;
        }
    }

    /**
     * What one build placed: the area, each station's pad corner and the controllers (or, for the machines station, the
     * creative source) the test checks, plus anything that did not set up.
     */
    public record Build(AABB bounds, Map<ShowcaseStation, BlockPos> pads, Map<ShowcaseStation, BlockPos> hubs,
            List<String> warnings) {
    }

    /**
     * Builds {@code stations} in rows of {@link #ROW} along +x, the next row {@link #STEP} blocks south, the first
     * pad's north-west corner at {@code origin} (the floor is one below). Completes all research for {@code player}'s
     * team and makes the controllers theirs. Server thread only.
     */
    public static Build build(ServerLevel level, BlockPos origin, List<ShowcaseStation> stations,
            @Nullable ServerPlayer player) {
        OwnerRecord owner = player == null ? OwnerRecord.UNOWNED : OwnerRecord.of(player);
        if (player != null) {
            completeResearch(player);
        }
        int columns = Math.min(stations.size(), ROW);
        int rows = (stations.size() + ROW - 1) / ROW;
        AABB bounds = new AABB(origin.getX(), origin.getY() - 1, origin.getZ(),
                origin.getX() + (columns - 1) * STEP + PAD, origin.getY() + HEIGHT,
                origin.getZ() + (rows - 1) * STEP + PAD);
        // Boards and tasks of an older build here would write over the new stations.
        ShowcaseBoards.remove(level, bounds);
        PENDING_TASKS.removeIf(pending -> pending.level.equals(level) && bounds.contains(pending.pos.getCenter()));
        Map<ShowcaseStation, BlockPos> pads = new LinkedHashMap<>();
        Map<ShowcaseStation, BlockPos> hubs = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();
        for (int i = 0; i < stations.size(); i++) {
            ShowcaseStation station = stations.get(i);
            Pad pad = new Pad(level, origin.offset(i % ROW * STEP, 0, i / ROW * STEP), owner, warnings);
            pad.prepare(station);
            BlockPos hub = switch (station) {
                case CORE -> core(pad);
                case ACCESS -> access(pad);
                case CHESTS -> chests(pad);
                case PRIORITY -> priority(pad);
                case PORTS -> ports(pad);
                case P2P -> p2p(pad);
                case DISPLAY -> display(pad);
                case WORLD -> world(pad);
                case CABLES -> cables(pad);
                case CHANNELS -> channels(pad);
                case HUBS -> hubs(pad);
                case CONTROLLERS -> controllers(pad);
                case SUBNET -> subnet(pad);
                case ANTENNAS -> antennas(pad);
                case BRIDGES -> bridges(pad);
                case MACHINES -> machines(pad);
                case ENERGY -> energy(pad);
                case CPUS -> cpus(pad);
                case CRAFTING -> crafting(pad);
                case KEEPER -> keeper(pad);
                case CARD -> card(pad);
                case TOOLS -> tools(pad);
                case LOGIC -> logic(pad);
                case SCRIPT -> ShowcaseExtras.script(pad);
                case PROGRESS -> ShowcaseExtras.progress(pad);
                case CREATE -> ShowcaseExtras.create(pad);
                case BUILDERS -> ShowcaseExtras.builders(pad);
                case MEKANISM_CELLS, MEKANISM_SEPARATOR, MEKANISM_BUS, MEKANISM_TERMINAL, MEKANISM_CRAFTING,
                        MEKANISM_DISPLAY, MEKANISM_RADIOACTIVE, MEKANISM_ORE, MEKANISM_FUEL, MEKANISM_UNIVERSAL ->
                    ShowcaseMekanism.build(station, pad);
            };
            pads.put(station, pad.origin);
            hubs.put(station, hub);
            if (!ShowcaseBoards.start(level, station, pad.origin, hub)) {
                warnings.add("no step wall for " + station.id());
            }
        }
        List<AABB> builds = BUILDS.computeIfAbsent(level, key -> new ArrayList<>());
        builds.removeIf(bounds::equals);
        builds.add(bounds);
        return new Build(bounds, pads, hubs, warnings);
    }

    /**
     * Removes the blocks of every build in {@code level} since the server started (rows and single stations alike)
     * above their floors, without drops. Returns how many builds there were.
     */
    public static int clear(ServerLevel level) {
        List<AABB> builds = BUILDS.remove(level);
        if (builds == null) {
            return 0;
        }
        for (AABB bounds : builds) {
            clear(level, bounds);
        }
        return builds.size();
    }

    /**
     * Removes the blocks inside {@code bounds} above its bottom layer (the floor), without drops, and forgets a build
     * with exactly these bounds and the queued tasks inside them.
     */
    public static void clear(ServerLevel level, AABB bounds) {
        List<AABB> builds = BUILDS.get(level);
        if (builds != null) {
            builds.removeIf(bounds::equals);
        }
        PENDING_TASKS.removeIf(pending -> pending.level.equals(level) && bounds.contains(pending.pos.getCenter()));
        ShowcaseBoards.remove(level, bounds);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        // Twice: parts and cables first notice their neighbours leaving, then whatever they left behind goes.
        for (int pass = 0; pass < 2; pass++) {
            for (int x = (int) bounds.minX; x < (int) bounds.maxX; x++) {
                for (int z = (int) bounds.minZ; z < (int) bounds.maxZ; z++) {
                    for (int y = (int) bounds.minY + 1; y < (int) bounds.maxY; y++) {
                        pos.set(x, y, z);
                        if (level.getBlockEntity(pos) instanceof Container container) {
                            container.clearContent();
                        }
                        {
                            BlockPos portPos = pos;
                            PortSaving.withoutSideEffects(() -> level.setBlock(portPos, Blocks.AIR.defaultBlockState(),
                                    Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS));
                        }
                    }
                }
            }
        }
        // Devices that spill their contents on removal (drives, parts) and the placer's work.
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, bounds.inflate(1))) {
            item.discard();
        }
    }

    /** The cards the core station's controller gets (M7R item 2): two amplifiers, an efficiency core, a regulator. */
    public static final List<CardKind> CORE_CARDS = List.of(CardKind.BATCH_AMPLIFIER, CardKind.BATCH_AMPLIFIER,
            CardKind.EFFICIENCY_CORE, CardKind.SURGE_REGULATOR);

    /**
     * Puts {@link #CORE_CARDS} into the slots of the controller at {@code controller} once its fill has opened them (a
     * block tick after placing). Cards no slot takes are not made.
     */
    private static void installCards(ServerLevel level, BlockPos controller) {
        PENDING_TASKS.add(new Pending(level, controller, () -> {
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
        }));
    }

    /** Completes every research node for the player's team; a node waits until its prerequisites are done. */
    static void completeResearch(ServerPlayer player) {
        var server = player.serverLevel().getServer();
        ResearchState team = StorageResearch.team(player);
        boolean progress = true;
        while (progress) {
            progress = false;
            for (ResearchTree.Entry entry : StorageResearch.tree(server).entries()) {
                if (Research.isComplete(team, entry)) {
                    continue;
                }
                if (team.tokens() <= 0) {
                    Research.addToken(team);
                }
                if (Research.useToken(team, entry.id()) == Research.Result.DONE) {
                    progress = true;
                }
            }
        }
    }

    /*
     * The stations share one layout rule so a player can tell the parts apart: the cable spine runs along x at z =
     * SPINE, the devices stand north of it in a row at z = DEVICES with their screens to the north (so a player walking
     * in from the gap sees every front) at x = 3, 6, 9, 12, and each one's label is a small display on top of the cable
     * right behind it. A label is two blocks wide and the slots are three apart, so labels never touch and merge into
     * one wall. Whatever a device serves (chest, furnace, lamp) stands in front of it, further north.
     */

    /** The cable spine's z, the devices' z and the label height of a station on the common layout. */
    static final int SPINE = 7;
    static final int DEVICES = SPINE - 1;

    /**
     * The core station: the multiblock controller, two drives, a terminal and a security module, each with its label.
     */
    private static BlockPos core(Pad pad) {
        BlockPos controller = pad.hub(13);
        // The multiblock controller (M7R): a second block on top, and upgrade cards once its fill opened the slots.
        pad.owned(pad.place(1, 1, SPINE + 1, ControllerContent.CONTROLLER.get(), null));
        installCards(pad.level, controller);
        pad.labelAt(1, 2, SPINE + 1, 2, "Controller", "two blocks, cards");
        pad.drive(3, DEVICES, cell(CellCasing.SMALL, CellContent.ITEM_TYPE.id()),
                cell(CellCasing.MEDIUM, CellContent.ITEM_TYPE.id()), cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()),
                cell(CellCasing.BULK, CellContent.ITEM_TYPE.id()));
        pad.label(3, 2, "Drive", "four cell tiers");
        pad.drive(6, DEVICES, cell(CellCasing.MEDIUM, CellContent.FLUID_TYPE.id()),
                cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        pad.label(6, 2, "Drive", "fluid and item cell");
        pad.place(9, 0, DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(9, 2, "Terminal", "all items and fluids");
        // A network device (M7R item 4), away from the controller.
        pad.place(12, 0, DEVICES, ExpansionContent.SECURITY_MODULE.get(), Direction.NORTH);
        pad.label(12, 2, "Security module", "guards the network");
        pad.stock(controller, COBBLE, 2_000);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.IRON_INGOT)), 256);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.OAK_PLANKS)), 512);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.REDSTONE)), 300);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.DIAMOND)), 40);
        pad.stock(controller, StorageKeys.of(FluidKey.of(Fluids.WATER)), 16_000);
        pad.stock(controller, StorageKeys.of(FluidKey.of(Fluids.LAVA)), 8_000);
        return controller;
    }

    /** The three terminals, with a drive to hold what they show. */
    private static BlockPos access(Pad pad) {
        BlockPos controller = pad.hub(13);
        pad.drive(3, DEVICES, cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        pad.label(3, 2, "Drive", "holds the items");
        pad.place(6, 0, DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(6, 2, "Terminal", "browse and take");
        pad.place(12, 0, DEVICES, CraftingTerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(12, 2, "Crafting terminal", "craft from the net");
        pad.stock(controller, COBBLE, 500);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.OAK_PLANKS)), 128);
        ShowcaseExtras.emiSign(pad);
        return controller;
    }

    /** The network chest, which feeds the network, and the storage chest, which keeps its own items. */
    private static BlockPos chests(Pad pad) {
        BlockPos controller = pad.hub(13);
        pad.drive(3, DEVICES, cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        pad.label(3, 2, "Drive", "holds the items");
        pad.place(6, 0, DEVICES, WorldContent.NETWORK_CHEST.get(), Direction.NORTH);
        pad.label(6, 2, "Network chest", "items go to the net");
        pad.place(9, 0, DEVICES, StorageChestContent.STORAGE_CHEST.get(), Direction.NORTH);
        pad.label(9, 2, "Storage chest", "keeps its own items");
        pad.place(12, 0, DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(12, 2, "Terminal", "lists the network");
        pad.stock(controller, COBBLE, 500);
        return controller;
    }

    /** Block port, port part and interface, each with the chest it works on in front of it. */
    private static BlockPos ports(Pad pad) {
        BlockPos controller = pad.hub(13);
        pad.stock(controller, COBBLE, 500);
        // Block port importing from the chest in front of it.
        PortBlockEntity port = pad.entity(pad.place(3, 0, DEVICES, PortContent.PORT.get(), Direction.NORTH),
                PortBlockEntity.class);
        if (port != null) {
            port.setMode(PortMode.IMPORT);
        }
        pad.chest(3, 0, DEVICES - 1, new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.ANDESITE, 64));
        pad.label(3, 2, "Import port", "block, pulls from chest");
        // Port part on the cable's north face, importing from the chest in front of it.
        pad.part(6, 0, SPINE, Direction.NORTH, PortContent.PORT_PART, new ItemStack(PortContent.PORT_PART_ITEM.get()));
        pad.chest(6, 0, DEVICES, new ItemStack(Items.IRON_INGOT, 32));
        pad.label(6, 2, "Port part", "on the cable, same job");
        // The interface faces the cable; the chest on its other side takes what it stocks.
        InterfaceBlockEntity iface = pad.entity(
                pad.place(9, 0, DEVICES, InterfaceContent.INTERFACE.get(), Direction.SOUTH),
                InterfaceBlockEntity.class);
        if (iface != null) {
            iface.worker().config().setItem(0, new ItemStack(Items.COBBLESTONE, 16));
        }
        pad.chest(9, 0, DEVICES - 1);
        pad.label(9, 2, "Interface", "keeps 16 cobblestone");
        pad.drive(12, DEVICES, cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        pad.label(12, 2, "Drive", "holds the items");
        return controller;
    }

    /**
     * The P2P station: an item P2P pair. A hopper under a chest feeds the input through its front (the only side that
     * takes items), the output fills the chest in front of it.
     */
    private static BlockPos p2p(Pad pad) {
        BlockPos controller = pad.hub(10);
        P2PBlockEntity in = pad.entity(pad.place(3, 0, DEVICES, P2PContent.block(P2PKind.ITEM).get(), Direction.NORTH),
                P2PBlockEntity.class);
        P2PBlockEntity out = pad.entity(pad.place(9, 0, DEVICES, P2PContent.block(P2PKind.ITEM).get(), Direction.NORTH),
                P2PBlockEntity.class);
        if (in != null && out != null) {
            in.endpoint().link(new P2PSettings(P2PRole.INPUT, 4242));
            out.endpoint().link(new P2PSettings(P2PRole.OUTPUT, 4242));
        }
        pad.set(3, 0, DEVICES - 1,
                Blocks.HOPPER.defaultBlockState().setValue(BlockStateProperties.FACING_HOPPER, Direction.SOUTH));
        pad.chest(3, 1, DEVICES - 1, new ItemStack(Items.OAK_LOG, 64));
        pad.chest(9, 0, DEVICES - 1);
        pad.label(3, 2, "P2P input", "a hopper feeds it");
        pad.label(9, 2, "P2P output", "items arrive here");
        return controller;
    }

    /** A display wall graphing cobblestone, and a condition switch that lights a lamp over 64 of it. */
    private static BlockPos display(Pad pad) {
        BlockPos controller = pad.hub(10);
        pad.drive(3, DEVICES, cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        pad.label(3, 2, "Drive", "holds the cobblestone");
        pad.stock(controller, COBBLE, 500);
        for (int x = 6; x <= 7; x++) {
            pad.place(x, 0, DEVICES, DisplayContent.PANEL.get(), Direction.NORTH);
        }
        DisplayPanelBlockEntity panel = pad.entity(pad.pos(6, 0, DEVICES), DisplayPanelBlockEntity.class);
        if (panel != null) {
            panel.applyToWall(DisplaySettings.DEFAULT.withMode(DisplayMode.LINE)
                    .withSource(DisplaySourceKind.ITEM_COUNT).withItem(COBBLE).withWindow(60));
        }
        pad.label(6, 2, "Display wall", "graphs the cobblestone");
        ConditionSwitchBlockEntity condition = pad.entity(pad.place(9, 0, DEVICES, ConditionContent.SWITCH.get(), null),
                ConditionSwitchBlockEntity.class);
        if (condition != null) {
            condition.worker().setSettings(ConditionSettings.DEFAULT
                    .withItem(Optional.of(ItemKey.of(Items.COBBLESTONE))).withAbove(true).withThreshold(64));
        }
        pad.set(9, 0, DEVICES - 1, Blocks.REDSTONE_LAMP.defaultBlockState());
        pad.label(9, 2, "Condition switch", "lamp over 64 cobble");
        return controller;
    }

    /**
     * Placer and breaker in continuous mode (1; in pulse mode (0) they wait for a redstone edge nothing here gives),
     * each acting on the block in front of it, and a collector next to the breaker.
     */
    private static BlockPos world(Pad pad) {
        BlockPos controller = pad.hub(13);
        pad.drive(3, DEVICES, cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        pad.label(3, 2, "Drive", "holds the cobblestone");
        pad.stock(controller, COBBLE, 200);
        WorldDeviceBlockEntity placer = pad.entity(pad.place(6, 0, DEVICES, WorldContent.PLACER.get(), Direction.NORTH),
                WorldDeviceBlockEntity.class);
        if (placer != null) {
            placer.worker().filter().setItem(0, new ItemStack(Items.COBBLESTONE));
            placer.worker().setMode(1);
        }
        pad.label(6, 2, "Placer", "places cobblestone");
        WorldDeviceBlockEntity breaker = pad.entity(
                pad.place(9, 0, DEVICES, WorldContent.BREAKER.get(), Direction.NORTH), WorldDeviceBlockEntity.class);
        if (breaker != null) {
            breaker.worker().setMode(1);
        }
        pad.set(9, 0, DEVICES - 1, Blocks.STONE.defaultBlockState());
        pad.place(10, 0, DEVICES, WorldContent.COLLECTOR.get(), Direction.NORTH);
        pad.label(9, 3, "Breaker and collector", "break stone, take drops");
        return controller;
    }

    /** Every cable look in tiers 1 to 4, one row per look, a red cable and a cable under a stone brick facade. */
    private static BlockPos cables(Pad pad) {
        BlockPos controller = pad.place(1, 0, 6, ControllerContent.CONTROLLER.get(), null);
        pad.owned(controller);
        pad.place(1, 0, 5, CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(), null);
        // The spine joins the rows; a row's label sits at its end, on the same cable.
        for (int z = 3; z <= 13; z++) {
            pad.cable(2, 0, z, CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        }
        int row = 0;
        for (CableLook look : CableLook.values()) {
            if (!look.listed()) {
                continue;
            }
            int z = 3 + 2 * row;
            for (int tier = 1; tier <= 4; tier++) {
                pad.cable(2 + tier, 0, z, CableContent.cable(look, tier).type().get(), null);
            }
            pad.labelAt(7, 0, z, 2, switch (look) {
                case PLAIN -> "Plain cable";
                case COVERED -> "Covered cable";
                case SMART -> "Smart cable";
                case FIBER -> "Fiber cable";
                default -> look.name();
            }, "tiers 1 to 4");
            row++;
        }
        pad.cable(3, 0, 11, CableContent.STORAGE_CABLE_TIER_1.type().get(), DyeColor.RED);
        pad.labelAt(4, 0, 11, 2, "Red cable", "any dye colour");
        pad.cable(3, 0, 13, CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        pad.facade(3, 0, 13, Blocks.STONE_BRICKS.defaultBlockState());
        pad.labelAt(4, 0, 13, 2, "Facade", "hides the cable");
        return controller;
    }

    /**
     * A tier-1 cable (8 channels) from the controller with a terminal on each of its ten blocks: the two that joined
     * last are offline and name the full cable.
     */
    private static BlockPos channels(Pad pad) {
        BlockPos controller = pad.place(1, 0, SPINE, ControllerContent.CONTROLLER.get(), null);
        pad.owned(controller);
        pad.place(2, 0, SPINE + 1, CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(), null);
        pad.cable(2, 0, SPINE, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
        for (int x = 3; x <= 12; x++) {
            pad.cable(x, 0, SPINE, CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
            pad.place(x, 0, DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        }
        pad.label(3, 7, "Tier-1 cable: 8 channels", "these terminals are online");
        pad.label(11, 2, "Offline", "the cable is full");
        return controller;
    }

    /**
     * A tier-3, a tier-2 and a tier-1 hub (64, 32 and 16 channels) on one branch joined by tier-4 cable, so each hub
     * sits behind the one before it, with three terminals around each.
     */
    private static BlockPos hubs(Pad pad) {
        BlockPos controller = pad.place(1, 0, SPINE + 1, ControllerContent.CONTROLLER.get(), null);
        pad.owned(controller);
        pad.place(1, 0, SPINE - 1, CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(), null);
        for (int x : new int[]{1, 2, 4, 5, 6, 8, 9, 10}) {
            pad.cable(x, 0, SPINE, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
        }
        pad.place(3, 0, SPINE, HubContent.TIER_3.get(), null);
        pad.place(7, 0, SPINE, HubContent.TIER_2.get(), null);
        pad.place(11, 0, SPINE, HubContent.TIER_1.get(), null);
        String[] details = {"64 channels", "32 channels", "16 channels"};
        for (int i = 0; i < 3; i++) {
            int x = 3 + 4 * i;
            pad.place(x, 0, SPINE - 1, TerminalContent.TERMINAL.get(), Direction.NORTH);
            pad.place(x, 0, SPINE + 1, TerminalContent.TERMINAL.get(), Direction.SOUTH);
            pad.place(x, 1, SPINE, TerminalContent.TERMINAL.get(), Direction.NORTH);
            pad.labelAt(x, 2, SPINE, 2, "Hub tier " + (3 - i), details[i]);
        }
        return controller;
    }

    /**
     * Two controllers on one network (the one placed a tick later goes on standby and takes over when the first is
     * broken), and a network without a controller that holds 8 channels in all.
     */
    private static BlockPos controllers(Pad pad) {
        for (int x = 1; x <= 9; x++) {
            pad.cable(x, 0, 5, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
        }
        BlockPos controller = pad.place(1, 0, 6, ControllerContent.CONTROLLER.get(), null);
        pad.owned(controller);
        pad.place(1, 0, 4, CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(), null);
        pad.place(5, 0, 4, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.labelAt(1, 1, 5, 2, "Controller", "placed first, in charge");
        pad.labelAt(4, 1, 5, 2, "Terminal", "online");
        pad.labelAt(8, 1, 5, 2, "Standby controller", "takes over");
        // Controllers placed in the same tick tie on their placing time; a tick later this one is the newer.
        BlockPos standby = pad.pos(9, 0, 6);
        ServerLevel level = pad.level;
        OwnerRecord owner = pad.owner;
        PENDING_TASKS.add(new Pending(level, standby, () -> {
            if (!level.getBlockState(controller).is(ControllerContent.CONTROLLER.get())) {
                // Cleared or rebuilt meanwhile.
                return true;
            }
            level.setBlockAndUpdate(standby, ControllerContent.CONTROLLER.get().defaultBlockState());
            if (level.getBlockEntity(standby) instanceof ControllerBlockEntity entity) {
                entity.setOwner(owner);
            }
            return true;
        }));
        // No controller: a creative source (no channel) and a tier-2 cable with ten terminals for its 8 channels.
        pad.place(1, 0, 11, CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(), null);
        for (int x = 2; x <= 12; x++) {
            pad.cable(x, 0, 11, CableContent.STORAGE_CABLE_TIER_2.type().get(), null);
        }
        for (int x = 3; x <= 12; x++) {
            pad.place(x, 0, 10, TerminalContent.TERMINAL.get(), Direction.NORTH);
        }
        pad.labelAt(3, 1, 11, 7, "No controller: 8 channels in all", "these terminals are online");
        pad.labelAt(11, 1, 11, 2, "Turned away", "no room");
        return controller;
    }

    /**
     * A subnet controller in merged mode at the end of the main network's cable, with its own drive and terminal.
     */
    private static BlockPos subnet(Pad pad) {
        BlockPos controller = pad.hub(6);
        pad.drive(2, DEVICES, cell(CellCasing.MEDIUM, CellContent.ITEM_TYPE.id()));
        pad.label(2, 2, "Main drive", "the main network");
        pad.stock(controller, COBBLE, 300);
        pad.label(5, 2, "Subnet controller", "merged, east of here");
        SubnetBlockEntity subnet = pad.entity(pad.place(7, 0, SPINE, SubnetContent.SUBNET.get(), Direction.WEST),
                SubnetBlockEntity.class);
        if (subnet != null) {
            subnet.setMode(SubnetMode.MERGED);
            subnet.setOwner(pad.owner);
        }
        for (int x = 8; x <= 13; x++) {
            pad.cable(x, 0, SPINE, CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        }
        pad.drive(9, DEVICES, cell(CellCasing.SMALL, CellContent.ITEM_TYPE.id()));
        pad.label(9, 2, "Subnet drive", "only the subnet");
        pad.place(12, 0, DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(12, 2, "Subnet terminal", "lists both networks");
        return controller;
    }

    /**
     * Two service devices (wireless access and antenna mount), an antenna pair with a terminal on the far end, and a
     * bound, charged wireless terminal in a chest.
     */
    private static BlockPos antennas(Pad pad) {
        BlockPos controller = pad.hub(13);
        pad.drive(3, DEVICES, cell(CellCasing.MEDIUM, CellContent.ITEM_TYPE.id()));
        pad.label(3, 2, "Drive", "holds the items");
        pad.stock(controller, COBBLE, 300);
        pad.place(6, 0, DEVICES, ExpansionContent.WIRELESS_ACCESS_MOUNT.get(), Direction.NORTH);
        pad.label(6, 2, "Wireless access", "for wireless terminals");
        pad.place(9, 0, DEVICES, ExpansionContent.ANTENNA_MOUNT.get(), Direction.NORTH);
        pad.label(9, 2, "Antenna mount", "joins an antenna");
        BlockPos near = pad.place(12, 0, DEVICES, SignalContent.ANTENNA_TIER_1.get(), null);
        pad.label(12, 2, "Antenna", "paired with the far one");
        BlockPos far = pad.place(12, 0, 12, SignalContent.ANTENNA_TIER_1.get(), null);
        pad.place(11, 0, 12, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.labelAt(11, 1, 12, 2, "Far antenna", "terminal over the pair");
        String refused = AntennaLinking.pair(pad.level, near, far);
        if (refused != null) {
            pad.warnings.add("antennas not paired: " + refused);
        }
        ItemStack terminal = new ItemStack(SignalContent.WIRELESS_TERMINAL.get());
        terminal.set(ModDataComponents.WIRELESS_LINK.get(), GlobalPos.of(pad.level.dimension(), controller));
        ItemEnergy.setInt(terminal, ModDataComponents.WIRELESS_ENERGY.get(), WirelessTerminalItem.capacity());
        pad.chest(6, 0, DEVICES - 1, terminal);
        pad.labelOwn(6, 1, DEVICES - 1, 2, "Wireless terminal", "bound and charged");
        return controller;
    }

    /**
     * The bridges station: the Storage network along the spine and, south of it, a bridge spot for each foreign mod
     * facing south (AE2 at x 3, Refined Storage at x 9). A mod's compat builds its network in the three by two blocks
     * in front ({@link ShowcaseBridges.Site}) and places the bridge once that network is up and stocked; a mod that is
     * not loaded gets a sign there instead.
     */
    private static BlockPos bridges(Pad pad) {
        BlockPos controller = pad.hub(13);
        pad.drive(6, DEVICES, cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        pad.label(6, 2, "Drive", "holds the items");
        pad.place(12, 0, DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(12, 2, "Terminal", "lists all three");
        pad.stock(controller, COBBLE, 500);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.IRON_INGOT)), 64);
        for (Foreign foreign : Foreign.values()) {
            int x = foreign == Foreign.AE2 ? 3 : 9;
            pad.label(x, 2, foreign.english() + " bridge", "joins the net south");
            Optional<ShowcaseBridges.Builder> builder = ShowcaseBridges.builder(foreign);
            if (builder.isPresent()) {
                ShowcaseBridges.Site site = new ShowcaseBridges.Site(pad.level, pad.pos(x, 0, SPINE + 1),
                        Direction.SOUTH, Direction.EAST, pad.warnings);
                PENDING_TASKS.add(new Pending(pad.level, pad.pos(x, 0, SPINE + 1), builder.get().build(site)));
            } else {
                pad.sign(x, SPINE + 2, Component.literal(foreign.english()), Component.translatable(BRIDGE_MISSING),
                        Component.translatable(BRIDGE_RUN_WITH), Component.literal(foreign.flag()));
            }
        }
        return controller;
    }

    /**
     * Storage's machines take MU pushed into them, and the creative source only gives energy to whoever pulls: each
     * machine stands next to its own fuel generator, which starts with coal, and each starts with a full buffer. They
     * touch no cable, so their labels are not on a network: each has a controller and a creative source on top.
     */
    private static BlockPos machines(Pad pad) {
        BlockPos generator = pad.machine(2, 0, 8, MachineContent.FUEL_GENERATOR.get(), new ItemStack(Items.COAL, 64));
        pad.machine(3, 0, 8, MachineContent.LITHOGRAPH.get(), new ItemStack(MaterialContent.SILICON.get(), 16));
        pad.labelOwn(2, 1, 8, 2, "Lithograph", "generator on its left");
        pad.machine(6, 0, 8, MachineContent.FUEL_GENERATOR.get(), new ItemStack(Items.COAL, 64));
        pad.machine(7, 0, 8, MachineContent.FABRICATOR.get(), new ItemStack(Items.COPPER_INGOT, 16));
        pad.labelOwn(6, 1, 8, 2, "Fabricator", "generator on its left");
        pad.machine(10, 0, 8, MachineContent.FUEL_GENERATOR.get(), new ItemStack(Items.COAL, 64));
        pad.machine(11, 0, 8, MachineContent.ASSEMBLER.get(), new ItemStack(MaterialContent.LOGIC_DIE.get(), 4),
                new ItemStack(MaterialContent.INSULATED_COPPER_WIRE.get(), 8),
                new ItemStack(MaterialContent.OSCILLATOR.get(), 4),
                new ItemStack(MaterialContent.CIRCUIT_BOARD.get(), 4));
        pad.labelOwn(10, 1, 8, 2, "Assembler", "generator on its left");
        pad.chest(7, 0, 4, new ItemStack(Items.COAL, 64), new ItemStack(MaterialContent.SILICON.get(), 64),
                new ItemStack(Items.COPPER_INGOT, 64));
        pad.labelOwn(7, 1, 4, 2, "Spare inputs", "coal, silicon, copper");
        return generator;
    }

    /**
     * MaxTech energy (MLE): a network with no creative source, run by a fuel generator that touches the cable and which
     * like the cells uses no channel. The pass fills the controller's buffer first; the energy cells take leftovers
     * once it is full.
     */
    private static BlockPos energy(Pad pad) {
        for (int x = 1; x <= 13; x++) {
            pad.cable(x, 0, SPINE, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
        }
        BlockPos controller = pad.place(1, 0, SPINE + 1, ControllerContent.CONTROLLER.get(), null);
        pad.owned(controller);
        // Touching only the cable: its MU reaches the buffers through the network's pass.
        pad.machine(3, 0, DEVICES, MachineContent.FUEL_GENERATOR.get(), new ItemStack(Items.COAL, 64));
        pad.label(3, 2, "Fuel generator", "feeds the controller first");
        pad.place(6, 0, DEVICES, EnergyContent.TIER_1.get(), null);
        pad.label(6, 2, "Energy cell 1", "takes what is left");
        pad.place(9, 0, DEVICES, EnergyContent.TIER_2.get(), null);
        pad.label(9, 2, "Energy cell 2", "takes what is left");
        pad.place(12, 0, DEVICES, EnergyContent.TIER_3.get(), null);
        pad.label(12, 2, "Energy cell 3", "takes what is left");
        pad.chest(9, 0, SPINE + 2, new ItemStack(ProbeContent.SIGNAL_PROBE.get()),
                new ItemStack(NetworkContent.NETWORK_ANALYZER.get()), new ItemStack(Items.COAL, 64));
        pad.labelOwn(9, 1, SPINE + 2, 2, "Probe and analyzer", "read the supply");
        return controller;
    }

    /**
     * CPU clusters of tiers 1 to 3, each core with its storage behind it, a lane beside it and a co-processor of the
     * same rank (basic, advanced, elite) on the storage.
     */
    private static BlockPos cpus(Pad pad) {
        BlockPos controller = pad.hub(10);
        for (int i = 0; i < 3; i++) {
            int x = 3 + 3 * i;
            pad.place(x, 0, DEVICES,
                    i == 0 ? CpuContent.CORE_1.get() : i == 1 ? CpuContent.CORE_2.get() : CpuContent.CORE_3.get(),
                    null);
            pad.place(x, 0, DEVICES - 1, CpuContent.STORAGE.get(), null);
            pad.place(x + 1, 0, DEVICES, CpuContent.LANE.get(), null);
            pad.place(x, 1, DEVICES - 1,
                    i == 0
                            ? CpuContent.CO_PROCESSOR_BASIC.get()
                            : i == 1 ? CpuContent.CO_PROCESSOR_ADVANCED.get() : CpuContent.CO_PROCESSOR_ELITE.get(),
                    null);
            pad.label(x, 2, "CPU tier " + (i + 1),
                    i == 1 ? "storage, lane, cache, co-processor" : "storage, lane, co-processor");
        }
        pad.place(6, 0, DEVICES - 2, CpuContent.CACHE.get(), null);
        return controller;
    }

    /** A terminal to ask for sticks, a CPU, and a Crafter, which crafts them from the network's Recipe Book. */
    private static BlockPos crafting(Pad pad) {
        BlockPos controller = pad.hub(13);
        pad.drive(3, DEVICES, cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        pad.label(3, 2, "Drive", "holds the planks");
        pad.cpu(6);
        pad.label(6, 2, "CPU", "runs the jobs");
        pad.place(9, 0, DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(9, 2, "Terminal", "request sticks here");
        pad.bookCrafter(12, DEVICES, 13);
        pad.label(12, 2, "Crafter", "planks to sticks");
        pad.limitJobs(controller);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.OAK_PLANKS)), 256);
        return controller;
    }

    /** A stock keeper that keeps 32 sticks, crafted by a Crafter from the network's Recipe Book. */
    private static BlockPos keeper(Pad pad) {
        BlockPos controller = pad.hub(13);
        pad.drive(3, DEVICES, cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        pad.label(3, 2, "Drive", "holds the planks");
        pad.cpu(6);
        pad.label(6, 2, "CPU", "runs the jobs");
        pad.bookCrafter(9, DEVICES, 10);
        pad.label(9, 2, "Crafter", "planks to sticks");
        StockKeeperBlockEntity keeper = pad.entity(pad.place(12, 0, DEVICES, StockKeeperContent.KEEPER.get(), null),
                StockKeeperBlockEntity.class);
        if (keeper != null) {
            keeper.worker().setRule(0, StockRule.EMPTY.withKey(ItemKey.of(Items.STICK)).withKeep(32).withBatch(16));
        }
        pad.label(12, 2, "Stock keeper", "keeps 32 sticks");
        pad.limitJobs(controller);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.OAK_PLANKS)), 256);
        return controller;
    }

    /**
     * An export port with a crafting card: it smelts iron ingots into its chest through an interface and a furnace,
     * with the furnace's detected recipe in the station's Recipe Book.
     */
    private static BlockPos card(Pad pad) {
        BlockPos controller = pad.hub(13);
        pad.drive(3, DEVICES, cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        pad.label(3, 2, "Drive", "holds the raw iron");
        pad.cpu(6);
        pad.label(6, 2, "CPU", "runs the jobs");
        pad.worker(9, 0, DEVICES);
        pad.set(9, 0, DEVICES - 1,
                Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        if (pad.level.getBlockEntity(pad.pos(9, 0, DEVICES - 1)) instanceof Container furnace) {
            furnace.setItem(1, new ItemStack(Items.COAL, 64));
        }
        pad.label(9, 2, "Interface", "raw iron to ingots");
        PortBlockEntity export = pad.entity(pad.place(12, 0, DEVICES, PortContent.PORT.get(), Direction.NORTH),
                PortBlockEntity.class);
        if (export != null) {
            export.setMode(PortMode.EXPORT);
            // The port exports all it sees, so a filter keeps the raw iron in the network; the furnace is slow enough
            // to keep it.
            export.filter().setItem(0, new ItemStack(Items.IRON_INGOT));
            export.worker().cards().setItem(0, new ItemStack(PortContent.CRAFTING_CARD.get()));
        }
        pad.chest(12, 0, DEVICES - 1);
        pad.label(12, 2, "Export port", "crafting card: ingots");
        pad.library(13, DEVICES, () -> pad.smelting());
        pad.limitJobs(controller);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.RAW_IRON)), 256);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.COAL)), 64);
        return controller;
    }

    private static BlockPos tools(Pad pad) {
        BlockPos controller = pad.hub(13);
        pad.drive(3, DEVICES, cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        pad.label(3, 2, "Drive", "holds the items");
        pad.place(6, 0, DEVICES, BulkContent.BULK_DRIVE.get(), Direction.NORTH);
        pad.label(6, 2, "Bulk drive", "one type, huge");
        pad.place(9, 0, DEVICES, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.label(9, 2, "Terminal", "lists the network");
        pad.place(12, 0, DEVICES, ExpansionContent.WIRELESS_ACCESS_MOUNT.get(), Direction.NORTH);
        pad.label(12, 2, "Wireless access", "for the wireless tools");
        pad.stock(controller, COBBLE, 1_000);
        GlobalPos link = GlobalPos.of(pad.level.dimension(), controller);
        ItemStack uplink = bound(UplinkContent.POCKET_UPLINK.get(), link);
        ItemStack belt = bound(BeltContent.RESTOCK_BELT.get(), link);
        ItemStack layer = bound(ConduitLayerContent.CONDUIT_LAYER.get(), link);
        ItemEnergy.setInt(layer, LayerContent.ENERGY.get(), EnergyLayerCost.capacity());
        ConduitLayerItem.pick(layer, CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        ItemStack tablet = bound(CraftingTabletContent.TABLET.get(), link);
        ItemEnergy.setInt(tablet, ModDataComponents.WIRELESS_ENERGY.get(), CraftingTabletItem.capacity());
        ItemStack terminal = bound(SignalContent.WIRELESS_TERMINAL.get(), link);
        ItemEnergy.setInt(terminal, ModDataComponents.WIRELESS_ENERGY.get(), WirelessTerminalItem.capacity());
        ItemStack goggles = new ItemStack(GogglesContent.NETWORK_GOGGLES.get());
        ItemEnergy.setInt(goggles, ModDataComponents.GOGGLES_ENERGY.get(), NetworkGogglesItem.capacity());
        pad.chest(3, 0, 4, new ItemStack(WrenchContent.WRENCH.get()), new ItemStack(BlueprintContent.CARD.get()),
                goggles, new ItemStack(TracePenContent.TRACE_PEN.get()),
                new ItemStack(ZonePainterContent.ZONE_PAINTER.get()), uplink, belt,
                new ItemStack(ProbeContent.SIGNAL_PROBE.get()), new ItemStack(CartridgeContent.PUZZLE_CARTRIDGE.get()),
                new ItemStack(UsageContent.USAGE_REPORT_BOOK.get()),
                new ItemStack(QuarantineContent.QUARANTINE_TAG.get(), 8), layer,
                new ItemStack(CableContent.STORAGE_CABLE_TIER_1.item().get(), 64), tablet, terminal,
                new ItemStack(NetworkContent.NETWORK_ANALYZER.get()));
        pad.labelOwn(3, 1, 4, 2, "Tools", "bound to this network");
        pad.chest(9, 0, 4, new ItemStack(BulkContent.BULK_DRIVE.get(), 2),
                cell(CellCasing.BULK, CellContent.ITEM_TYPE.id()),
                new ItemStack(VoidCrystalContent.VOID_CRYSTAL.get(), 32),
                new ItemStack(VoidCrystalContent.VOID_LATTICE.get(), 16),
                new ItemStack(ModuleContent.VOID_MODULE.get()),
                new ItemStack(CellContent.VOID_OVERFLOW_ADDON.get(), 2));
        pad.labelOwn(9, 1, 4, 2, "Bulk and void items", "cells, crystals, modules");
        return controller;
    }

    /**
     * The logic station on two spines joined by a cable up the east side: spine one at z 5 (controller south of its
     * west end) has north of it the ports "outbox" (button in front) and "intake", the sensor "chest sensor" on a
     * chest, and a display wall on logic notices, with the condition switches "lamp" and "latch lamp" and their lamps
     * on top and a lever hanging over the sensor part "lever sensor"; spine two at z 10 has the Logic Controller (lever
     * on top), the drive "bank", a CPU and the provider for sticks. The graphs are saved once the network has stock
     * (see {@link Graphs}).
     */
    private static BlockPos logic(Pad pad) {
        for (int x = 1; x <= 13; x++) {
            pad.cable(x, 0, 5, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
            pad.cable(x, 0, 10, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
        }
        for (int z = 6; z <= 9; z++) {
            pad.cable(13, 0, z, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
        }
        BlockPos controller = pad.place(1, 0, 6, ControllerContent.CONTROLLER.get(), null);
        pad.owned(controller);
        pad.place(1, 0, 4, CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(), null);
        // An export port with an empty filter moves nothing on its own: only the move graph uses it.
        PortBlockEntity outbox = pad.entity(pad.place(3, 0, 4, PortContent.PORT.get(), Direction.NORTH),
                PortBlockEntity.class);
        if (outbox != null) {
            outbox.setMode(PortMode.EXPORT);
            outbox.setLabel(DeviceLabel.of("outbox", DyeColor.ORANGE));
        }
        pad.chest(3, 0, 3);
        pad.attached(3, 1, 4, Blocks.STONE_BUTTON, AttachFace.FLOOR);
        pad.labelAt(3, 1, 5, 2, "Outbox port", "button moves 16 out");
        PortBlockEntity intake = pad.entity(pad.place(6, 0, 4, PortContent.PORT.get(), Direction.NORTH),
                PortBlockEntity.class);
        if (intake != null) {
            intake.setMode(PortMode.IMPORT);
            intake.setLabel(DeviceLabel.of("intake", DyeColor.LIME));
            // Off from the start, as its graph keeps it while the lever is off, so the chest stays full until then.
            intake.setSwitchedOff(true);
        }
        pad.chest(6, 0, 3, new ItemStack(Items.COBBLESTONE, 64));
        pad.labelAt(6, 1, 5, 2, "Intake port", "on while the lever is");
        BlockEntity sensor = pad.level.getBlockEntity(pad.place(9, 0, 4, SensorContent.SENSOR.get(), Direction.NORTH));
        if (sensor instanceof NetworkDevice device) {
            device.setLabel(DeviceLabel.of("chest sensor", DyeColor.LIGHT_BLUE));
        } else {
            pad.warnings.add("no sensor at " + pad.pos(9, 0, 4).toShortString());
        }
        pad.chest(9, 0, 3, new ItemStack(Items.COBBLESTONE, 20));
        pad.labelAt(9, 1, 5, 2, "Chest sensor", "reads the chest");
        for (int x = 12; x <= 13; x++) {
            pad.place(x, 0, 4, DisplayContent.PANEL.get(), Direction.NORTH);
        }
        DisplayPanelBlockEntity panel = pad.entity(pad.pos(12, 0, 4), DisplayPanelBlockEntity.class);
        if (panel != null) {
            panel.applyToWall(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.LOGIC_NOTICES));
        }
        pad.labelAt(12, 1, 5, 2, "Notice wall", "logic notices");
        pad.logicSwitch(5, 1, 5, "lamp", DyeColor.YELLOW);
        pad.logicSwitch(8, 1, 5, "latch lamp", DyeColor.RED);
        pad.labelOwn(4, 3, 5, 2, "Lamp", "over 100 cobblestone");
        pad.labelOwn(8, 3, 5, 2, "Latch lamp", "after three flips");
        // A lever hanging from a block over the cable; the sensor part on the cable's top face reads it.
        pad.set(2, 2, 5, Blocks.POLISHED_ANDESITE.defaultBlockState());
        pad.attached(2, 1, 5, Blocks.LEVER, AttachFace.CEILING);
        pad.part(2, 0, 5, Direction.UP, SensorContent.SENSOR_PART, new ItemStack(SensorContent.SENSOR_PART_ITEM.get()));
        CableParts parts = StorageCableBlock.parts(pad.level, pad.pos(2, 0, 5));
        CablePart part = parts == null ? null : parts.part(Direction.UP);
        if (part != null) {
            part.setLabel(DeviceLabel.of("lever sensor", DyeColor.CYAN));
        }
        pad.labelOwn(1, 4, 5, 2, "Lever sensor", "counts the flips");
        // The terminal sits on the east cable.
        pad.place(12, 0, 7, TerminalContent.TERMINAL.get(), Direction.NORTH);
        pad.labelAt(11, 1, 7, 2, "Terminal", "lists the network");
        // Spine two.
        LogicControllerBlockEntity logic = pad.entity(
                pad.place(3, 0, 9, LogicContent.CONTROLLER.get(), Direction.NORTH), LogicControllerBlockEntity.class);
        if (logic != null) {
            logic.setOwner(pad.owner);
        }
        pad.attached(3, 1, 9, Blocks.LEVER, AttachFace.FLOOR);
        pad.labelAt(3, 1, 10, 2, "Logic controller", "the lever drives it");
        DriveBlockEntity bank = pad.drive(6, 9, cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        if (bank != null) {
            bank.setLabel(DeviceLabel.of("bank", DyeColor.PURPLE));
        }
        pad.labelAt(6, 1, 10, 2, "Drive", "priority follows lever");
        pad.cpu(9, 9);
        pad.labelAt(9, 1, 10, 2, "CPU", "runs the sticks job");
        pad.bookCrafter(12, 9, 11);
        pad.labelAt(12, 1, 10, 2, "Crafter", "planks to sticks");
        pad.stock(controller, COBBLE, 50);
        pad.stock(controller, StorageKeys.of(ItemKey.of(Items.OAK_PLANKS)), 256);
        if (logic != null) {
            PENDING_GRAPHS.add(new Graphs(pad.level, logic.getBlockPos(), LogicExamples.NAMES, LogicExamples.graphs()));
        }
        return controller;
    }

    /**
     * The priority station: three drives (the highest priority, a bulk drive at 0 and -100) and an import port fed by a
     * chest with a hopper on top: new items go to the highest priority with room, and a kind already stored goes where
     * it is first.
     */
    private static BlockPos priority(Pad pad) {
        BlockPos controller = pad.hub(13);
        DriveBlockEntity first = pad.drive(3, DEVICES, cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        if (first != null) {
            first.setPriority(Integer.MAX_VALUE);
            first.setLabel(DeviceLabel.of("priority max", DyeColor.LIME));
        }
        pad.label(3, 2, "Drive", "priority max");
        BulkDriveBlockEntity bulk = pad.entity(pad.place(6, 0, DEVICES, BulkContent.BULK_DRIVE.get(), Direction.NORTH),
                BulkDriveBlockEntity.class);
        if (bulk != null) {
            bulk.setPriority(0);
            bulk.setLabel(DeviceLabel.of("priority 0", DyeColor.YELLOW));
        }
        pad.label(6, 2, "Bulk drive", "priority 0");
        DriveBlockEntity last = pad.drive(9, DEVICES, cell(CellCasing.LARGE, CellContent.ITEM_TYPE.id()));
        if (last != null) {
            last.setPriority(-100);
            last.setLabel(DeviceLabel.of("priority -100", DyeColor.RED));
        }
        pad.label(9, 2, "Drive", "priority -100");
        PortBlockEntity port = pad.entity(pad.place(12, 0, DEVICES, PortContent.PORT.get(), Direction.NORTH),
                PortBlockEntity.class);
        if (port != null) {
            port.setMode(PortMode.IMPORT);
        }
        pad.chest(12, 0, DEVICES - 1, new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.ANDESITE, 64));
        pad.set(12, 1, DEVICES - 1,
                Blocks.HOPPER.defaultBlockState().setValue(BlockStateProperties.FACING_HOPPER, Direction.DOWN));
        pad.label(12, 2, "Import port", "chest, drop into the hopper");
        return controller;
    }

    static ItemStack bound(Item item, GlobalPos link) {
        ItemStack stack = new ItemStack(item);
        stack.set(ModDataComponents.WIRELESS_LINK.get(), link);
        return stack;
    }

    /** Two oak planks to four sticks for any Crafter, as the crafting stations' Recipe Book holds it. */
    static final Recipe STICKS = new Recipe(UUID.nameUUIDFromBytes("showcase sticks".getBytes(UTF_8)),
            Recipe.Mode.CRAFTING,
            List.of(new PatternInput(new PatternIngredient.Exact(StorageKeys.of(ItemKey.of(Items.OAK_PLANKS))), 2,
                    Optional.empty(), false)),
            List.of(StorageKeys.of(ItemKey.of(Items.OAK_PLANKS))),
            List.of(new PatternOutput(StorageKeys.of(ItemKey.of(Items.STICK)), 4, 1f)),
            Optional.of(ResourceLocation.withDefaultNamespace("crafting")),
            Optional.of(ResourceLocation.withDefaultNamespace("stick")), WorkerType.crafter(), 0, true,
            Recipe.Source.MANUAL, Recipe.Substitutes.NONE, Map.of());

    /**
     * A one-input pattern. A crafting pattern names its vanilla {@code recipe}: without it a Crafter lays the inputs
     * out row by row, which matches no shaped recipe such as sticks.
     */
    static CraftingPattern pattern(CraftingPattern.Kind kind, Item input, long in, Item output, long out,
            @Nullable String recipe) {
        return new CraftingPattern(kind,
                List.of(new PatternInput(new PatternIngredient.Exact(StorageKeys.of(ItemKey.of(input))), in,
                        Optional.empty(), false)),
                List.of(new PatternOutput(StorageKeys.of(ItemKey.of(output)), out, 1f)),
                recipe == null ? Optional.empty() : Optional.of(ResourceLocation.withDefaultNamespace("crafting")),
                Optional.ofNullable(recipe).map(ResourceLocation::withDefaultNamespace));
    }

    /** A cell of {@code casing} for {@code type} with as many memory modules of the casing's own tier as fit. */
    static ItemStack cell(CellCasing casing, ResourceLocation type) {
        StorageCellItem item = CellContent.cellItem(casing);
        Item module = switch (casing) {
            case SMALL, PORTABLE -> CellContent.MEMORY_MODULE_1.get();
            case MEDIUM -> CellContent.MEMORY_MODULE_2.get();
            case LARGE -> CellContent.MEMORY_MODULE_3.get();
            case BULK -> CellContent.MEMORY_MODULE_4.get();
        };
        ItemStack stack = new ItemStack(item);
        stack.set(ModDataComponents.CELL.get(), CellData.of(type, Collections.nCopies(casing.memorySlots(), module)));
        return stack;
    }

    /** One pad being built: local coordinates are relative to its north-west corner, y 0 is the first air layer. */
    static final class Pad {
        final ServerLevel level;
        final BlockPos origin;
        final OwnerRecord owner;
        final List<String> warnings;

        Pad(ServerLevel level, BlockPos origin, OwnerRecord owner, List<String> warnings) {
            this.level = level;
            this.origin = origin;
            this.owner = owner;
            this.warnings = warnings;
        }

        BlockPos pos(int x, int y, int z) {
            return origin.offset(x, y, z);
        }

        /** Floor, air, a fence with a gap at the middle of the north side, and the station's sign. */
        void prepare(ShowcaseStation station) {
            for (int x = 0; x < PAD; x++) {
                for (int z = 0; z < PAD; z++) {
                    set(x, -1, z, Blocks.SMOOTH_STONE.defaultBlockState());
                    for (int y = 0; y < HEIGHT; y++) {
                        set(x, y, z, Blocks.AIR.defaultBlockState());
                    }
                    boolean edge = x == 0 || z == 0 || x == PAD - 1 || z == PAD - 1;
                    boolean wall = z == 0 && x >= ShowcaseBoards.WALL_X
                            && x < ShowcaseBoards.WALL_X + ShowcaseBoards.WALL_WIDTH;
                    if (edge && !wall && !(z == 0 && x == PAD / 2)) {
                        set(x, 0, z, Blocks.OAK_FENCE.defaultBlockState());
                    }
                }
            }
            stepWall();
            // Fences placed without neighbour shapes: let each one connect to the next.
            for (int x = 0; x < PAD; x++) {
                for (int z = 0; z < PAD; z++) {
                    BlockPos pos = pos(x, 0, z);
                    BlockState state = level.getBlockState(pos);
                    if (state.is(Blocks.OAK_FENCE)) {
                        level.setBlock(pos, Block.updateFromNeighbourShapes(state, level, pos), Block.UPDATE_CLIENTS);
                    }
                }
            }
            sign(PAD / 2 - 1, 1, Component.translatable(station.nameKey()), Component.translatable(station.hintKey(1)),
                    Component.translatable(station.hintKey(2)), Component.translatable(station.hintKey(3)));
        }

        /** A waxed standing sign on the floor at ({@code x}, {@code z}) with four lines, facing north. */
        void sign(int x, int z, Component line1, Component line2, Component line3, Component line4) {
            // Rotation 8 faces north, towards a player walking up to the gap.
            set(x, 0, z, Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 8));
            if (level.getBlockEntity(pos(x, 0, z)) instanceof SignBlockEntity sign) {
                SignText text = new SignText().setMessage(0, line1).setMessage(1, line2).setMessage(2, line3)
                        .setMessage(3, line4);
                sign.setText(text, true);
                sign.setWaxed(true);
            } else {
                warnings.add("no sign at " + pos(x, 0, z).toShortString());
            }
        }

        /**
         * The step wall ({@link ShowcaseBoards}) on the fence line east of the gap, facing north towards a player
         * walking up, on a network of its own: a controller and a creative source behind it, a block up so they touch
         * nothing of the station's.
         */
        void stepWall() {
            for (int x = 0; x < ShowcaseBoards.WALL_WIDTH; x++) {
                for (int y = 0; y < ShowcaseBoards.WALL_HEIGHT; y++) {
                    place(ShowcaseBoards.WALL_X + x, y, 0, DisplayContent.PANEL.get(), Direction.NORTH);
                    // Panels link through their back: a cable behind each, around the controller and the source.
                    if (y != 1 || x > 1) {
                        cable(ShowcaseBoards.WALL_X + x, y, 1, CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
                    }
                }
            }
            owned(place(ShowcaseBoards.WALL_X + 1, 1, 1, ControllerContent.CONTROLLER.get(), null));
            place(ShowcaseBoards.WALL_X, 1, 1, CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(), null);
        }

        void set(int x, int y, int z, BlockState state) {
            level.setBlock(pos(x, y, z), state, Block.UPDATE_ALL);
        }

        /** Places {@code block} facing {@code facing} where it has a facing property; returns the world position. */
        BlockPos place(int x, int y, int z, Block block, @Nullable Direction facing) {
            BlockState state = block.defaultBlockState();
            if (facing != null) {
                if (state.hasProperty(BlockStateProperties.FACING)) {
                    state = state.setValue(BlockStateProperties.FACING, facing);
                } else if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                        && facing.getAxis().isHorizontal()) {
                    state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
                }
            }
            BlockPos pos = pos(x, y, z);
            level.setBlockAndUpdate(pos, state);
            return pos;
        }

        <T> @Nullable T entity(BlockPos pos, Class<T> type) {
            BlockEntity entity = level.getBlockEntity(pos);
            if (type.isInstance(entity)) {
                return type.cast(entity);
            }
            warnings.add("no " + type.getSimpleName() + " at " + pos.toShortString());
            return null;
        }

        /**
         * A tier-4 cable spine along x at z = {@link Showcase#SPINE} from x = 1 to {@code end}, whose 64 channels carry
         * every device of a station (M7N), with the controller south of its first block and a creative source north of
         * it. Returns the controller.
         */
        BlockPos hub(int end) {
            for (int x = 1; x <= end; x++) {
                cable(x, 0, SPINE, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
            }
            BlockPos controller = place(1, 0, SPINE + 1, ControllerContent.CONTROLLER.get(), null);
            owned(controller);
            place(1, 0, SPINE - 1, CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(), null);
            return controller;
        }

        /**
         * A label on top of the spine, {@code width} blocks wide from {@code x}: a display on the cable, so it is on
         * the station's network and powered with it.
         */
        void label(int x, int width, String title, String detail) {
            labelAt(x, 1, SPINE, width, title, detail);
        }

        /**
         * A label of {@code width} full-block displays from ({@code x}, {@code y}, {@code z}) facing north, showing
         * {@code title} and a line under it. It reads "offline" unless a network cable or device touches one of its
         * five sides other than the screen (a panel would need its back touched); keep it a block clear of other
         * labels, or the two merge into one wall.
         */
        void labelAt(int x, int y, int z, int width, String title, String detail) {
            for (int i = 0; i < width; i++) {
                place(x + i, y, z, DisplayContent.FULL.get(), Direction.NORTH);
            }
            DisplayPanelBlockEntity panel = entity(pos(x, y, z), DisplayPanelBlockEntity.class);
            if (panel != null) {
                panel.showText("<center><small><aqua>" + title + "\n<center><small><white>" + detail);
            }
        }

        /**
         * A label for something that touches no network (a chest, a machine): its own network of a controller and a
         * creative source sits on top of the first two panels. Keep it clear of network blocks.
         */
        void labelOwn(int x, int y, int z, int width, String title, String detail) {
            labelAt(x, y, z, width, title, detail);
            owned(place(x, y + 1, z, ControllerContent.CONTROLLER.get(), null));
            place(x + 1, y + 1, z, CreativeEnergyContent.CREATIVE_ENERGY_SOURCE.get(), null);
        }

        /** A tier-1 CPU core at ({@code x}, {@link Showcase#DEVICES}) with its storage behind and a lane beside it. */
        void cpu(int x) {
            cpu(x, DEVICES);
        }

        void cpu(int x, int z) {
            place(x, 0, z, CpuContent.CORE_1.get(), null);
            place(x, 0, z - 1, CpuContent.STORAGE.get(), null);
            place(x + 1, 0, z, CpuContent.LANE.get(), null);
        }

        /**
         * Background crafts of four at a time: the card asks for crafting.cardMaxRequest (64) ingots at once, and a job
         * hands its ingots over only when it ends, so at ten seconds an ingot the chest would stay empty for over ten
         * minutes. Automated jobs of 4 fill it within a minute; the stock keeper's sticks come in jobs of 4 too.
         */
        void limitJobs(BlockPos controller) {
            ControllerBlockEntity core = entity(controller, ControllerBlockEntity.class);
            if (core != null) {
                core.setCraftLimits(new CraftLimits(4, CraftLimits.FOLLOW_CONFIG));
            }
        }

        void owned(BlockPos controller) {
            ControllerBlockEntity entity = entity(controller, ControllerBlockEntity.class);
            if (entity != null) {
                entity.setOwner(owner);
            }
        }

        void cable(int x, int y, int z, ConduitType type, @Nullable DyeColor colour) {
            if (!ConduitBlock.placeConduit(level, pos(x, y, z), type, colour)) {
                warnings.add("cable not placed at " + pos(x, y, z).toShortString());
            }
        }

        void facade(int x, int y, int z, BlockState facade) {
            BlockPos pos = pos(x, y, z);
            ConduitBlockEntity cable = entity(pos, ConduitBlockEntity.class);
            if (cable != null && !Facades.set(level, pos, cable, facade)) {
                warnings.add("facade refused at " + pos.toShortString());
            }
        }

        void part(int x, int y, int z, Direction side, PartType type, ItemStack stack) {
            CableParts parts = StorageCableBlock.parts(level, pos(x, y, z));
            if (parts == null || !parts.place(side, type, null, stack)) {
                warnings.add("part not placed at " + pos(x, y, z).toShortString());
            }
        }

        @Nullable
        DriveBlockEntity drive(int x, int z, ItemStack... cells) {
            return drive(x, 0, z, Direction.NORTH, cells);
        }

        @Nullable
        DriveBlockEntity drive(int x, int y, int z, Direction facing, ItemStack... cells) {
            DriveBlockEntity drive = entity(place(x, y, z, DriveContent.DRIVE.get(), facing), DriveBlockEntity.class);
            if (drive == null) {
                return null;
            }
            for (ItemStack cell : cells) {
                if (!drive.insertCell(cell)) {
                    warnings.add("drive refused " + cell.getHoverName().getString());
                }
            }
            return drive;
        }

        /** A lever or button on the floor or ceiling, facing north; the block it hangs on must be there first. */
        void attached(int x, int y, int z, Block block, AttachFace face) {
            BlockState state = block.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, face)
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
            set(x, y, z, state);
        }

        /** A condition switch in "driven by logic" mode with {@code label}, and a redstone lamp on top. */
        void logicSwitch(int x, int y, int z, String label, DyeColor colour) {
            ConditionSwitchBlockEntity entity = entity(place(x, y, z, ConditionContent.SWITCH.get(), null),
                    ConditionSwitchBlockEntity.class);
            if (entity != null) {
                entity.worker().setSettings(ConditionSettings.DEFAULT.withType(ConditionType.LOGIC));
                entity.setLabel(DeviceLabel.of(label, colour));
            }
            set(x, y + 1, z, Blocks.REDSTONE_LAMP.defaultBlockState());
        }

        /**
         * A Crafter at ({@code x}, {@code z}) and the Recipe Library at ({@code libraryX}, {@code z}) whose book gets
         * the sticks recipe ({@link #library}). Both must touch the station's cable.
         */
        void bookCrafter(int x, int z, int libraryX) {
            place(x, 0, z, CrafterContent.CRAFTER.get(), Direction.NORTH);
            library(libraryX, z, () -> List.of(STICKS));
        }

        /**
         * A Recipe Library core at ({@code x}, {@code z}) with a shelf north of it holding recipe memory; once the
         * library works, its book gets {@code recipes}, asked for only then so detected recipes can be read. The core
         * must touch the station's cable.
         */
        void library(int x, int z, Supplier<List<Recipe>> recipes) {
            library(x, 0, z, Direction.NORTH, recipes);
        }

        /** {@link #library(int, int, Supplier)} at height {@code y}, with the shelf on side {@code shelfSide}. */
        void library(int x, int y, int z, Direction shelfSide, Supplier<List<Recipe>> recipes) {
            BlockPos core = place(x, y, z, LibraryContent.CORE.get(), null);
            LibraryShelfBlockEntity shelf = entity(place(x + shelfSide.getStepX(), y + shelfSide.getStepY(),
                    z + shelfSide.getStepZ(), LibraryContent.SHELF.get(), null), LibraryShelfBlockEntity.class);
            if (shelf != null) {
                shelf.insert(new ItemStack(LibraryContent.MEMORY_1.get()));
            }
            later(level, core, () -> {
                if (!(level.getBlockEntity(core) instanceof LibraryCoreBlockEntity library)) {
                    // Cleared or rebuilt meanwhile.
                    return true;
                }
                if (!library.formed() || !library.inCharge() || library.capacity() == 0) {
                    return false;
                }
                for (Recipe recipe : recipes.get()) {
                    library.add(recipe);
                }
                return true;
            });
        }

        /** An interface block, which works the machines beside it for the network's Recipe Book. */
        void worker(int x, int y, int z) {
            place(x, y, z, InterfaceContent.INTERFACE.get(), null);
        }

        /**
         * The detected recipe of {@code machine} that makes {@code output} from {@code input} (any input when null), as
         * the Recipe Book enables it for that block; empty, with a warning, when the game has none.
         */
        List<Recipe> detected(Block machine, StoredKey<?> output, @Nullable StoredKey<?> input) {
            ResourceLocation block = BuiltInRegistries.BLOCK.getKey(machine);
            WorkerRecipeIndex index = WorkerRecipeIndex.of(level.getServer());
            for (ResourceLocation type : WorkerRecipeTypes.types(block)) {
                for (DetectedRecipe recipe : index.type(type).recipes()) {
                    if (recipe.outputs().getFirst().key().equals(output)
                            && (input == null || recipe.picked().contains(input))) {
                        Optional<Recipe> found = recipe.toRecipe(recipe.worker(block));
                        if (found.isPresent()) {
                            return List.of(found.get());
                        }
                    }
                }
            }
            warnings.add("no detected " + block + " recipe makes " + output);
            return List.of();
        }

        /** The furnace's detected raw iron to iron ingot recipe. */
        List<Recipe> smelting() {
            return detected(Blocks.FURNACE, StorageKeys.of(ItemKey.of(Items.IRON_INGOT)),
                    StorageKeys.of(ItemKey.of(Items.RAW_IRON)));
        }

        void chest(int x, int y, int z, ItemStack... stacks) {
            set(x, y, z, Blocks.CHEST.defaultBlockState());
            if (level.getBlockEntity(pos(x, y, z)) instanceof Container chest) {
                for (int i = 0; i < stacks.length && i < chest.getContainerSize(); i++) {
                    chest.setItem(i, stacks[i]);
                }
            }
        }

        BlockPos machine(int x, int y, int z, Block block, ItemStack... inputs) {
            return machine(x, y, z, Direction.NORTH, block, inputs);
        }

        BlockPos machine(int x, int y, int z, Direction facing, Block block, ItemStack... inputs) {
            BlockPos pos = place(x, y, z, block, facing);
            StorageMachineBlockEntity machine = entity(pos, StorageMachineBlockEntity.class);
            if (machine != null) {
                fillMachine(machine, warnings, inputs);
            }
            return pos;
        }

        /** Fills the box between the two corners, both included, with {@code state}. */
        void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
            for (int x = x0; x <= x1; x++) {
                for (int y = y0; y <= y1; y++) {
                    for (int z = z0; z <= z1; z++) {
                        set(x, y, z, state);
                    }
                }
            }
        }

        /** Queues {@code amount} of {@code key} for the network at {@code node}, stored once it has formed. */
        void stock(BlockPos node, StoredKey<?> key, long amount) {
            PENDING.add(new Stock(level, node.immutable(), key, amount));
        }
    }
}
