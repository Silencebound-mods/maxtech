package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.lib.sync.SyncedListUpdate;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterBlock;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterBlockEntity;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterContent;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.drive.DriveContent;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.port.PortBlock;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.storage.terminal.TerminalAction;
import dev.silencebound.maxtech.storage.terminal.TerminalBlock;
import dev.silencebound.maxtech.storage.terminal.TerminalBlockEntity;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The soak's stress profile ({@code -Psoak.profile=stress}): wings built onto the first network's site so it becomes
 * one huge network. On a tier-4 cable floor one block below the site: pairs of ports around a barrel (an export port
 * below it pushing four stored kinds in, an import port above it pulling everything back, under a cable ceiling),
 * Crafters with four speed cards, separate tier-2 CPU cores, interfaces each working a furnace above it, terminals with
 * one fake player's menu open each, and extra drives with item and fluid cells. Jobs rotate between sticks, torches,
 * iron bars and smelted iron (crafting from logs through planks and sticks, processing through the furnaces), planned
 * on the planner's worker threads as a player's request is; inputs are topped up and outputs drained once a second.
 * Channels are switched to infinite before building, since a network this size would need hubs and root links.
 *
 * <p>
 * Terminal sync: the fake players have no connection, so each tick the menus' {@code broadcastChanges} runs here (as
 * {@code ServerPlayer.tick} would) and every list update is encoded into a buffer with the payload's codec, which is
 * the server-side cost of a real viewer; sending and the client's work are not measured.
 */
final class SoakStress {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final StoredKey<ItemKey> LOG = key(Items.OAK_LOG);
    private static final StoredKey<ItemKey> PLANKS = key(Items.OAK_PLANKS);
    private static final StoredKey<ItemKey> STICK = key(Items.STICK);
    private static final StoredKey<ItemKey> COAL = key(Items.COAL);
    private static final StoredKey<ItemKey> TORCH = key(Items.TORCH);
    private static final StoredKey<ItemKey> RAW_IRON = key(Items.RAW_IRON);
    private static final StoredKey<ItemKey> IRON = key(Items.IRON_INGOT);
    private static final StoredKey<ItemKey> BARS = key(Items.IRON_BARS);
    /** What the jobs ask for in turn, and how much of it. */
    private static final List<Request> REQUESTS = List.of(new Request(STICK, 6400), new Request(TORCH, 3200),
            new Request(BARS, 320), new Request(IRON, 256));
    /** Ports along a row of the port block. */
    private static final int PORT_COLUMNS = 20;
    /** Devices along one row of the crafting wing, every other block. */
    private static final int ROW = 32;
    /** Kinds each export port exports. */
    private static final int EXPORT_KINDS = 4;

    private record Request(StoredKey<ItemKey> key, long amount) {
    }

    private record Viewer(ServerPlayer player, TerminalMenu menu) {
    }

    private final int pairs = SoakBase.intSetting("ports", 160);
    private final int crafters = SoakBase.intSetting("crafters", 8);
    private final int cpus = SoakBase.intSetting("cpus", 16);
    private final int machines = SoakBase.intSetting("machines", 64);
    private final int viewers = SoakBase.intSetting("viewers", 32);
    private final int drives = SoakBase.intSetting("drives", 6);
    private final List<PortBlockEntity> ports = new ArrayList<>();
    private final List<TerminalBlockEntity> terminals = new ArrayList<>();
    private final List<BlockPos> furnaces = new ArrayList<>();
    private final List<Viewer> open = new ArrayList<>();
    private final Map<Refusal, Long> refusals = new EnumMap<>(Refusal.class);
    private final long[] drained = new long[REQUESTS.size() + 1];
    private @Nullable RegistryFriendlyByteBuf buffer;
    private int pendingPlans;
    private long planned;
    private long syncUpdates;
    private long syncBytes;
    private long syncDumps;
    private int next;
    private int menus;

    /** Why a planned request did not become a job. */
    private enum Refusal {
        POOL_FULL, PLAN_FAILED, INCOMPLETE, EMPTY, CANCELLED, NO_NETWORK
    }

    private static StoredKey<ItemKey> key(Item item) {
        return StorageKeys.of(ItemKey.of(item));
    }

    /** Devices the wings add, for the wait until the network has them all. */
    int devices() {
        return 2 * pairs + crafters + cpus + machines + viewers + drives;
    }

    /** The far corner of the wings from {@code origin}, for force-loading. */
    BlockPos extent(BlockPos origin) {
        int width = Math.max(PORT_COLUMNS + 2, 2 * ROW + 2);
        return origin.offset(width, 4, portRows() + 2 * rows() + 16);
    }

    private int portRows() {
        return (pairs + PORT_COLUMNS - 1) / PORT_COLUMNS;
    }

    private int rows() {
        return rows(crafters) + rows(cpus) + rows(machines) + rows(viewers) + 1;
    }

    private static int rows(int count) {
        return (count + ROW - 1) / ROW;
    }

    /**
     * Builds the wings onto the site at {@code origin} (its row of devices runs east from there): a cable spine one
     * block west of it and one below, then the port block and the crafting rows south of the site.
     */
    void build(ServerLevel level, BlockPos origin, List<Item> items, int kinds) {
        int floor = origin.getY() - 1;
        int west = origin.getX() - 1;
        int z = origin.getZ();
        for (int x = west; x <= origin.getX() + 8; x++) {
            cable(level, new BlockPos(x, floor, z));
        }
        int portStart = z + 4;
        int end = portStart + portRows() + 2 * rows() + 12;
        for (int at = z; at <= end; at++) {
            cable(level, new BlockPos(west, floor, at));
        }
        // The port block: export port, barrel, import port, cable ceiling.
        for (int y = floor + 1; y <= floor + 4; y++) {
            cable(level, new BlockPos(west, y, portStart));
        }
        for (int pair = 0; pair < pairs; pair++) {
            int row = pair / PORT_COLUMNS;
            int column = pair % PORT_COLUMNS;
            BlockPos below = new BlockPos(origin.getX() + 1 + column, floor, portStart + row);
            BlockPos exportAt = below.above();
            BlockPos barrel = below.above(2);
            BlockPos importAt = below.above(3);
            BlockPos ceiling = below.above(4);
            if (column == 0) {
                for (int x = west; x < below.getX(); x++) {
                    cable(level, new BlockPos(x, floor, below.getZ()));
                    cable(level, new BlockPos(x, ceiling.getY(), below.getZ()));
                }
            }
            cable(level, below);
            cable(level, ceiling);
            level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
            PortBlockEntity exporter = port(level, exportAt, Direction.UP, pair);
            exporter.setMode(PortMode.EXPORT);
            for (int k = 0; k < EXPORT_KINDS; k++) {
                // Spread over every stored kind, vanilla and named.
                int index = (int) ((long) (pair * EXPORT_KINDS + k) * 7919 % Math.max(1, kinds));
                exporter.filter().setItem(k, SoakBase.kind(items, index));
            }
            PortBlockEntity importer = port(level, importAt, Direction.DOWN, pair + 1);
            importer.setMode(PortMode.IMPORT);
            ports.add(exporter);
            ports.add(importer);
        }
        int row = portStart + portRows() + 2;
        row = line(level, origin, row, crafters, (at, i) -> {
            level.setBlockAndUpdate(at,
                    CrafterContent.CRAFTER.get().defaultBlockState().setValue(CrafterBlock.FACING, Direction.SOUTH));
            CrafterBlockEntity crafter = (CrafterBlockEntity) SoakBase.entity(level, at);
            for (int card = 0; card < 4; card++) {
                crafter.worker().cards().setItem(card, new ItemStack(PortContent.SPEED_CARD.get()));
            }
        });
        row = line(level, origin, row, cpus, (at, i) -> SoakBase.set(level, at, CpuContent.CORE_2.get()));
        row = line(level, origin, row, machines, (at, i) -> {
            SoakBase.set(level, at, InterfaceContent.INTERFACE.get());
            SoakBase.set(level, at.above(), Blocks.FURNACE);
            furnaces.add(at.above());
        });
        row = line(level, origin, row, viewers, (at, i) -> {
            level.setBlockAndUpdate(at,
                    TerminalContent.TERMINAL.get().defaultBlockState().setValue(TerminalBlock.FACING, Direction.SOUTH));
            terminals.add((TerminalBlockEntity) SoakBase.entity(level, at));
        });
        // Drives side by side; the first cell of each is a fluid cell, the rest item cells.
        for (int x = west; x <= origin.getX() + drives; x++) {
            cable(level, new BlockPos(x, floor, row));
        }
        for (int d = 0; d < drives; d++) {
            BlockPos at = new BlockPos(origin.getX() + 1 + d, floor + 1, row);
            SoakBase.set(level, at, DriveContent.DRIVE.get());
            DriveBlockEntity drive = (DriveBlockEntity) SoakBase.entity(level, at);
            drive.insertCell(SoakBase.cell(CellContent.FLUID_TYPE.id()));
            for (int c = 1; c < DriveBlockEntity.SLOTS; c++) {
                drive.insertCell(SoakBase.cell(CellContent.ITEM_TYPE.id()));
            }
        }
    }

    private interface Placer {
        void place(BlockPos at, int index);
    }

    /** Places {@code count} devices every other block along rows of cable; returns the next free row. */
    private static int line(ServerLevel level, BlockPos origin, int row, int count, Placer placer) {
        int floor = origin.getY() - 1;
        for (int i = 0; i < count; i++) {
            int z = row + 2 * (i / ROW);
            if (i % ROW == 0) {
                for (int x = origin.getX() - 1; x <= origin.getX() + 2 * ROW; x++) {
                    cable(level, new BlockPos(x, floor, z));
                }
            }
            placer.place(new BlockPos(origin.getX() + 1 + 2 * (i % ROW), floor + 1, z), i);
        }
        return row + 2 * rows(count);
    }

    private static void cable(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockState(pos).getBlock() instanceof ConduitBlock)) {
            ConduitBlock.placeConduit(level, pos, CableContent.STORAGE_CABLE_TIER_4.type().get(), null);
        }
    }

    /** A port facing {@code facing}; tiers 1, 2 and 3 in turn. */
    private static PortBlockEntity port(ServerLevel level, BlockPos at, Direction facing, int index) {
        Block block = switch (index % 3) {
            case 0 -> PortContent.PORT.get();
            case 1 -> PortContent.PORT_TIER_2.get();
            default -> PortContent.PORT_TIER_3.get();
        };
        level.setBlockAndUpdate(at, block.defaultBlockState().setValue(PortBlock.FACING, facing));
        return (PortBlockEntity) SoakBase.entity(level, at);
    }

    /** Whether the wings are all on {@code network}. */
    boolean formed(NetworkState network) {
        for (PortBlockEntity port : ports) {
            if (port.network() != network) {
                return false;
            }
        }
        for (TerminalBlockEntity terminal : terminals) {
            if (terminal.network() != network) {
                return false;
            }
        }
        return true;
    }

    /** Once formed: the recipes, the raw materials and the open terminal menus. */
    void fill(ServerLevel level, NetworkState network, LibraryCoreBlockEntity core) {
        List<CraftingPattern> table = List.of(crafting(PLANKS, 4, "oak_planks", in(LOG, 1)),
                crafting(TORCH, 4, "torch", in(COAL, 1), in(STICK, 1)), crafting(BARS, 16, "iron_bars", in(IRON, 6)));
        for (CraftingPattern pattern : table) {
            if (core.add(BookCrafting.recipe(pattern)) == RecipeBook.AddResult.FULL) {
                LOGGER.warn("soak: the recipe book is full");
            }
        }
        // Eight raw iron and the coal that burns for eight, so the furnaces' fuel slots never fill up.
        CraftingPattern smelt = new CraftingPattern(CraftingPattern.Kind.PROCESSING,
                List.of(in(RAW_IRON, 8), in(COAL, 1)), List.of(new PatternOutput(IRON, 8, 1f)), Optional.empty(),
                Optional.empty());
        if (core.add(BookCrafting.machineRecipe(smelt, Blocks.FURNACE)) == RecipeBook.AddResult.FULL) {
            LOGGER.warn("soak: the recipe book is full");
        }
        topUp(network);
        buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        for (int i = 0; i < terminals.size(); i++) {
            ServerPlayer player = NetworkGameTests.player(level, "soak_viewer_" + i);
            TerminalMenu menu = TerminalMenu.server(1, player.getInventory(), terminals.get(i), this::encode);
            player.containerMenu = menu;
            menu.clickMenuButton(player, new TerminalAction(TerminalAction.Kind.REFRESH, -1).buttonId());
            open.add(new Viewer(player, menu));
        }
        menus = open.size();
    }

    private void encode(SyncedListUpdate<StoredKey<?>> update) {
        RegistryFriendlyByteBuf out = buffer;
        if (out == null) {
            return;
        }
        out.clear();
        TerminalContent.LIST.codec().encode(out, update);
        syncUpdates++;
        syncBytes += out.writerIndex();
        if (update.reset()) {
            syncDumps++;
        }
    }

    private static PatternInput in(StoredKey<ItemKey> key, long amount) {
        return new PatternInput(new PatternIngredient.Exact(key), amount, Optional.empty(), false);
    }

    private static CraftingPattern crafting(StoredKey<ItemKey> output, int count, String recipe,
            PatternInput... inputs) {
        return new CraftingPattern(CraftingPattern.Kind.CRAFTING, List.of(inputs),
                List.of(new PatternOutput(output, count, 1f)),
                Optional.of(ResourceLocation.withDefaultNamespace("crafting")),
                Optional.of(ResourceLocation.withDefaultNamespace(recipe)));
    }

    /** Every tick: the open menus' sync, as their players' ticks would run it. */
    void sync() {
        for (int i = 0; i < open.size(); i++) {
            open.get(i).menu().broadcastChanges();
        }
    }

    /**
     * Once a second: queue plans until {@code wanted} jobs are open or planning, top up the inputs and drain the
     * outputs.
     */
    void second(ServerLevel level, NetworkState network, int wanted) {
        int queued = CraftingJobs.get(level).all().size();
        for (int n = 0; n < 50 && queued + pendingPlans < wanted; n++) {
            Request request = REQUESTS.get(next++ % REQUESTS.size());
            long origin = terminals.isEmpty() ? network.nodes().iterator().nextLong() : terminals.get(0).nodePos();
            boolean taken = CraftingPlanner.submit(network, request.key(), request.amount(), result -> {
                pendingPlans--;
                NetworkState now = terminals.isEmpty() ? network : terminals.get(0).network();
                if (now == null) {
                    refused(Refusal.NO_NETWORK);
                    return;
                }
                JobQueue.Submission submission = JobQueue.submit(now, origin, result,
                        JobQueue.Request.player(SoakBase.OWNER));
                if (submission.job().isPresent()) {
                    planned++;
                } else {
                    refused(submission.refusal().map(r -> Refusal.valueOf(r.name())).orElse(Refusal.PLAN_FAILED));
                }
            });
            if (taken) {
                pendingPlans++;
            } else {
                refused(Refusal.POOL_FULL);
                break;
            }
        }
        topUp(network);
        drain(network, 0, STICK, 200_000);
        drain(network, 1, TORCH, 100_000);
        drain(network, 2, BARS, 50_000);
        drain(network, 3, IRON, 100_000);
        drain(network, 4, PLANKS, 200_000);
    }

    private void refused(Refusal why) {
        refusals.merge(why, 1L, Long::sum);
    }

    private static void topUp(NetworkState network) {
        if (network.contents().amount(LOG) < 100_000) {
            NetworkGameTests.insert(network, LOG, 200_000);
        }
        if (network.contents().amount(COAL) < 50_000) {
            NetworkGameTests.insert(network, COAL, 100_000);
        }
        if (network.contents().amount(RAW_IRON) < 50_000) {
            NetworkGameTests.insert(network, RAW_IRON, 100_000);
        }
    }

    /** Takes {@code key} above {@code limit} down to half the limit, so the cells never fill with outputs. */
    private void drain(NetworkState network, int slot, StoredKey<ItemKey> key, long limit) {
        long amount = network.contents().amount(key);
        if (amount > limit) {
            try (Transaction transaction = Transaction.openRoot()) {
                drained[slot] += network.extract(key, amount - limit / 2, transaction);
                transaction.commit();
            }
        }
    }

    /** Closes the menus; a fake player has no connection to return a cursor through, so it is emptied first. */
    void close() {
        for (Viewer viewer : open) {
            viewer.menu().setCarried(ItemStack.EMPTY);
            viewer.menu().removed(viewer.player());
        }
        open.clear();
    }

    void report(ServerLevel level, NetworkState network, StringBuilder out) {
        SoakBase.line(out, "stress_ports", ports.size());
        SoakBase.line(out, "stress_crafters", crafters);
        SoakBase.line(out, "stress_cpus", cpus);
        SoakBase.line(out, "stress_furnaces", machines);
        SoakBase.line(out, "stress_open_menus", menus);
        int lit = 0;
        for (BlockPos at : furnaces) {
            lit += level.getBlockState(at).getValue(AbstractFurnaceBlock.LIT) ? 1 : 0;
        }
        SoakBase.line(out, "stress_furnaces_lit_at_end", lit);
        SoakBase.line(out, "stress_in_network_at_end",
                "sticks " + network.contents().amount(STICK) + ", torches " + network.contents().amount(TORCH)
                        + ", iron bars " + network.contents().amount(BARS) + ", iron ingots "
                        + network.contents().amount(IRON) + ", planks " + network.contents().amount(PLANKS));
        SoakBase.line(out, "stress_drives", drives);
        SoakBase.line(out, "stress_jobs_started", planned);
        SoakBase.line(out, "stress_jobs_refused", refusals);
        SoakBase.line(out, "stress_plans_pending", pendingPlans);
        SoakBase.line(out, "stress_drained", "sticks " + drained[0] + ", torches " + drained[1] + ", iron bars "
                + drained[2] + ", iron ingots " + drained[3] + ", planks " + drained[4]);
        SoakBase.line(out, "sync_updates", syncUpdates);
        SoakBase.line(out, "sync_dumps", syncDumps);
        SoakBase.line(out, "sync_bytes", syncBytes);
    }
}
