package dev.silencebound.maxtech.storage.showcase;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageNetworks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

/**
 * Work a showcase build leaves for later ticks: stock waiting for its network to form (networks are built on the level
 * tick, not when a block is placed), Logic Controller graphs saved once that stock is in, and tasks such as filling a
 * Recipe Library once it formed. The stations and the dev scenes queue it; Storage's NeoForge glue calls {@link #tick}
 * after each server tick, which costs three empty checks when nothing waits. A rebuild drops the work queued inside its
 * area first ({@link #drop}). Server thread only.
 */
public final class Later {
    /** Ticks queued stock waits for its network before it is dropped. */
    private static final int STOCK_PATIENCE = 200;
    /** Ticks a queued task (a foreign network booting, a controller placed later) may take. */
    private static final int TASK_PATIENCE = 600;
    private static final List<Stock> STOCK = new ArrayList<>();
    private static final List<Graphs> GRAPHS = new ArrayList<>();
    private static final List<Pending> TASKS = new ArrayList<>();

    private Later() {
    }

    /** Work a station finishes over later ticks. */
    @FunctionalInterface
    public interface Task {
        /** One try; true once done. Server thread, after the server tick. */
        boolean tick();
    }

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

    private static final class Pending {
        final ServerLevel level;
        final BlockPos pos;
        final Task task;
        int age;

        Pending(ServerLevel level, BlockPos pos, Task task) {
            this.level = level;
            this.pos = pos;
            this.task = task;
        }
    }

    /**
     * Queues {@code amount} of {@code key} for the network at {@code node}, stored once it has formed and is powered.
     */
    public static void stock(ServerLevel level, BlockPos node, StoredKey<?> key, long amount) {
        STOCK.add(new Stock(level, node.immutable(), key, amount));
    }

    /** Runs {@code task} after each server tick until it is done or {@link #TASK_PATIENCE} ticks have passed. */
    public static void task(ServerLevel level, BlockPos pos, Task task) {
        TASKS.add(new Pending(level, pos.immutable(), task));
    }

    /** Saves {@code graphs} into the Logic Controller at {@code controller} once its network has its stock. */
    public static void graphs(ServerLevel level, BlockPos controller, List<String> names,
            List<LogicGraph<LogicKey>> graphs) {
        GRAPHS.add(new Graphs(level, controller.immutable(), names, graphs));
    }

    /** Whether stock queued for {@code network} has not arrived yet. */
    public static boolean stockPending(ServerLevel level, NetworkState network) {
        for (Stock stock : STOCK) {
            if (stock.level.equals(level)
                    && StorageNetworks.network(level, StorageNetworks.ID, stock.node) == network) {
                return true;
            }
        }
        return false;
    }

    /** Whether a task queued for {@code pos} has not finished (nor run out of patience) yet. */
    public static boolean taskPending(ServerLevel level, BlockPos pos) {
        for (Pending pending : TASKS) {
            if (pending.level.equals(level) && pending.pos.equals(pos)) {
                return true;
            }
        }
        return false;
    }

    /** Whether any stock, graphs or task still waits. */
    public static boolean busy() {
        return !STOCK.isEmpty() || !GRAPHS.isEmpty() || !TASKS.isEmpty();
    }

    /** Drops the work queued inside {@code bounds}; its blocks are about to be replaced. */
    public static void drop(ServerLevel level, AABB bounds) {
        TASKS.removeIf(pending -> pending.level.equals(level) && bounds.contains(pending.pos.getCenter()));
        STOCK.removeIf(stock -> stock.level.equals(level) && bounds.contains(stock.node.getCenter()));
        GRAPHS.removeIf(graphs -> graphs.level.equals(level) && bounds.contains(graphs.controller.getCenter()));
    }

    /** Forgets everything; the server stopped. */
    public static void forget() {
        STOCK.clear();
        GRAPHS.clear();
        TASKS.clear();
    }

    /** Runs the queued work; after each server tick. */
    public static void tick() {
        if (STOCK.isEmpty() && GRAPHS.isEmpty() && TASKS.isEmpty()) {
            return;
        }
        for (int i = TASKS.size() - 1; i >= 0; i--) {
            Pending pending = TASKS.get(i);
            if (pending.task.tick() || ++pending.age > TASK_PATIENCE) {
                TASKS.remove(i);
            }
        }
        for (int i = STOCK.size() - 1; i >= 0; i--) {
            Stock stock = STOCK.get(i);
            NetworkState network = StorageNetworks.network(stock.level, StorageNetworks.ID, stock.node);
            if (network == null || !network.isPowered()) {
                if (++stock.age > STOCK_PATIENCE) {
                    STOCK.remove(i);
                }
                continue;
            }
            try (Transaction transaction = Transaction.openRoot()) {
                network.insert(stock.key, stock.amount, transaction);
                transaction.commit();
            }
            STOCK.remove(i);
        }
        for (int i = GRAPHS.size() - 1; i >= 0; i--) {
            Graphs pending = GRAPHS.get(i);
            if (!(pending.level.getBlockEntity(pending.controller) instanceof LogicControllerBlockEntity controller)
                    || ++pending.age > STOCK_PATIENCE) {
                GRAPHS.remove(i);
                continue;
            }
            NetworkState network = controller.network();
            if (network == null || !network.isPowered() || stockPending(pending.level, network)) {
                continue;
            }
            for (int g = 0; g < pending.graphs.size(); g++) {
                controller.worker().setGraph(g, pending.names.get(g), pending.graphs.get(g));
            }
            GRAPHS.remove(i);
        }
    }
}
