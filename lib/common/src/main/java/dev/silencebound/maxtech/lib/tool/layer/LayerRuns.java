package dev.silencebound.maxtech.lib.tool.layer;

import dev.silencebound.maxtech.lib.api.conduit.ConduitType;
import dev.silencebound.maxtech.lib.api.conduit.layer.ConduitLayers;
import dev.silencebound.maxtech.lib.api.conduit.layer.LayerCost;
import dev.silencebound.maxtech.lib.api.conduit.layer.LayerStore;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.lib.conduit.ConduitBlockEntity;
import dev.silencebound.maxtech.lib.conduit.ConduitItem;
import dev.silencebound.maxtech.lib.facade.Facades;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Carries out conduit layer runs on the server: laying a {@link LayerPlan}, taking the last run back and picking a run
 * up. Every piece and every dug block goes through a {@link LayerStore} counting only what really moved, and what a
 * store does not take goes to the player's inventory, so nothing is made or lost. Blocks are placed as the player
 * places them ({@link ItemStack#useOn}, which fires the loader's place event) and taken out only after the loader's
 * break event for the player ({@link LayerWorld}), so claims and protection apply. Server thread.
 */
public final class LayerRuns {
    private LayerRuns() {
    }

    /** How a run, undo or pick-up ended. */
    public enum Outcome {
        /** Everything was done. */
        DONE,
        /** The world refused a cell at {@link Result#at()} (protection, an entity, a changed block); the rest stays. */
        BLOCKED,
        /** The plan has a problem ({@link Result#problem()}); nothing changed. */
        PLAN,
        /** The layer's linked source is out of reach; nothing changed. */
        NO_SOURCE,
        /** The source holds fewer pieces than the run needs ({@link Result#count()} needed); nothing changed. */
        SHORT,
        /** A {@link LayerCost} refused ({@link Result#reason()}); nothing changed. */
        COST,
        /** There is no last run to take back. */
        NO_RUN,
        /** The last run is in another dimension. */
        OTHER_LEVEL
    }

    /**
     * What a call did: its outcome, how many cells it changed (or, for {@link Outcome#SHORT}, how many pieces the run
     * needs), where it stopped, the plan's problem and a cost's reason.
     */
    public record Result(Outcome outcome, int count, @Nullable BlockPos at, LayerPlan.Problem problem,
            @Nullable Component reason) {
        static Result of(Outcome outcome, int count, @Nullable BlockPos at) {
            return new Result(outcome, count, at, LayerPlan.Problem.NONE, null);
        }
    }

    /**
     * Lays {@code plan} with {@code layer}'s conduit for {@code player}, who holds the layer in {@code hand}, in
     * {@code colour} (null for uncoloured). Refuses without changing anything when the plan has a problem, the source
     * is out of reach or short of pieces, or a cost refuses; otherwise takes every piece in one go, works through the
     * cells and stops at the first one the world refuses, returning the pieces it did not use. Pays the costs for what
     * it did and keeps it on the layer as its last run.
     */
    public static Result lay(ServerPlayer player, ItemStack layer, InteractionHand hand, LayerPlan plan,
            ConduitItem conduit, @Nullable DyeColor colour) {
        if (!plan.ok()) {
            return new Result(Outcome.PLAN, 0, plan.at(), plan.problem(), null);
        }
        LayerStore store = LayerStores.resolve(player, layer);
        if (store == null) {
            return Result.of(Outcome.NO_SOURCE, 0, null);
        }
        int pieces = plan.pieces();
        ItemKey piece = ItemKey.of(conduit);
        if (store.count(piece) < pieces) {
            return Result.of(Outcome.SHORT, pieces, null);
        }
        for (LayerCost cost : ConduitLayers.costs()) {
            Optional<Component> refusal = cost.refusal(player, layer, pieces, plan.dug());
            if (refusal.isPresent()) {
                return new Result(Outcome.COST, 0, null, LayerPlan.Problem.NONE, refusal.get());
            }
        }
        int taken = store.take(piece, pieces);
        if (taken < pieces) {
            LayerStores.giveAll(store, player, piece, taken);
            return Result.of(Outcome.SHORT, pieces, null);
        }
        ServerLevel level = player.serverLevel();
        List<LastRun.Cell> done = new ArrayList<>();
        int dug = 0;
        BlockPos stop = null;
        for (LayerPlan.Cell cell : plan.cells()) {
            LayerPlan.Step step = cell.step();
            if (step == LayerPlan.Step.KEEP) {
                continue;
            }
            BlockPos pos = cell.pos();
            BlockState before = level.getBlockState(pos);
            if (!mayChange(player, level, pos) || !before.equals(cell.before())) {
                stop = pos;
                break;
            }
            if (step != LayerPlan.Step.PLACE) {
                if (!LayerWorld.get().mayBreak(level, pos, before, player)) {
                    stop = pos;
                    break;
                }
                level.removeBlock(pos, false);
            }
            if (!place(player, hand, conduit, pos, colour)) {
                if (step != LayerPlan.Step.PLACE) {
                    level.setBlock(pos, before, Block.UPDATE_ALL);
                }
                stop = pos;
                break;
            }
            if (step != LayerPlan.Step.PLACE) {
                dug++;
                boolean covered = step == LayerPlan.Step.COVER
                        && level.getBlockEntity(pos) instanceof ConduitBlockEntity placed
                        && Facades.set(level, pos, placed, before);
                if (!covered) {
                    step = LayerPlan.Step.DIG;
                    LayerStores.giveAll(store, player, ItemKey.of(before.getBlock().asItem()), 1);
                }
            }
            done.add(new LastRun.Cell(pos, step, before));
        }
        LayerStores.giveAll(store, player, piece, taken - done.size());
        for (LayerCost cost : ConduitLayers.costs()) {
            cost.pay(player, layer, done.size(), dug);
        }
        if (!done.isEmpty()) {
            layer.set(ConduitLayerContent.LAST_RUN.get(), new LastRun(level.dimension(), conduit, done));
        }
        return Result.of(stop == null ? Outcome.DONE : Outcome.BLOCKED, done.size(), stop);
    }

    /**
     * Takes back {@code layer}'s last run, last cell first: each cell still holding the run's conduit loses it (and any
     * facade the player added) to the source, a covered block comes back from its facade, and a dug block comes back
     * when the source or the player's inventory still has one; otherwise that spot stays empty. Cells the world refuses
     * stay as they are. Clears the last run.
     */
    public static Result undo(ServerPlayer player, ItemStack layer) {
        LastRun run = layer.get(ConduitLayerContent.LAST_RUN.get());
        if (run == null) {
            return Result.of(Outcome.NO_RUN, 0, null);
        }
        ServerLevel level = player.serverLevel();
        if (!run.dimension().equals(level.dimension())) {
            return Result.of(Outcome.OTHER_LEVEL, 0, null);
        }
        LayerStore store = LayerStores.resolve(player, layer);
        if (store == null) {
            return Result.of(Outcome.NO_SOURCE, 0, null);
        }
        if (!(run.conduit() instanceof ConduitItem conduitItem)) {
            layer.remove(ConduitLayerContent.LAST_RUN.get());
            return Result.of(Outcome.NO_RUN, 0, null);
        }
        ConduitType type = conduitItem.conduitType();
        List<LastRun.Cell> cells = run.cells();
        int undone = 0;
        BlockPos refused = null;
        for (int i = cells.size() - 1; i >= 0; i--) {
            LastRun.Cell cell = cells.get(i);
            BlockPos pos = cell.pos();
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof ConduitBlockEntity conduit)
                    || !conduit.type().equals(type)) {
                continue;
            }
            if (!mayChange(player, level, pos)
                    || !LayerWorld.get().mayBreak(level, pos, level.getBlockState(pos), player)) {
                refused = refused == null ? pos : refused;
                continue;
            }
            BlockState facade = Facades.remove(level, pos, conduit);
            if (!ConduitBlock.removeConduit(level, pos, type)) {
                if (facade != null) {
                    LayerStores.giveAll(store, player, ItemKey.of(Facades.stack(facade)), 1);
                }
                continue;
            }
            LayerStores.giveAll(store, player, ItemKey.of(conduitItem), 1);
            boolean restore = false;
            if (cell.step() == LayerPlan.Step.COVER && cell.before().equals(facade)) {
                restore = true;
                facade = null;
            } else if (cell.step() == LayerPlan.Step.DIG) {
                ItemKey block = ItemKey.of(cell.before().getBlock().asItem());
                restore = LayerStores.takeAnywhere(store, player, block, 1) == 1;
            }
            if (facade != null) {
                LayerStores.giveAll(store, player, ItemKey.of(Facades.stack(facade)), 1);
            }
            if (restore) {
                level.setBlock(pos, cell.before(), Block.UPDATE_ALL);
            }
            undone++;
        }
        layer.remove(ConduitLayerContent.LAST_RUN.get());
        return Result.of(refused == null ? Outcome.DONE : Outcome.BLOCKED, undone, refused);
    }

    /**
     * Picks up the conduits of {@code plan} (a {@link LayerPlanner#pickUp} plan): each goes to the source with its
     * facade, if it has one; parts mounted on it drop as when it is broken. Stops at the first conduit the world
     * refuses.
     */
    public static Result pickUp(ServerPlayer player, ItemStack layer, LayerPlan plan) {
        if (!plan.ok()) {
            return new Result(Outcome.PLAN, 0, plan.at(), plan.problem(), null);
        }
        LayerStore store = LayerStores.resolve(player, layer);
        if (store == null) {
            return Result.of(Outcome.NO_SOURCE, 0, null);
        }
        ServerLevel level = player.serverLevel();
        int picked = 0;
        for (LayerPlan.Cell cell : plan.cells()) {
            BlockPos pos = cell.pos();
            if (!(level.getBlockEntity(pos) instanceof ConduitBlockEntity conduit)) {
                continue;
            }
            if (!mayChange(player, level, pos)
                    || !LayerWorld.get().mayBreak(level, pos, level.getBlockState(pos), player)) {
                return Result.of(Outcome.BLOCKED, picked, pos);
            }
            ConduitType type = conduit.type();
            BlockState facade = Facades.remove(level, pos, conduit);
            if (facade != null) {
                LayerStores.giveAll(store, player, ItemKey.of(Facades.stack(facade)), 1);
            }
            if (ConduitBlock.removeConduit(level, pos, type)) {
                LayerStores.giveAll(store, player, ItemKey.of(type.item().asItem()), 1);
                picked++;
            }
        }
        return Result.of(Outcome.DONE, picked, null);
    }

    private static boolean mayChange(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && player.mayBuild() && level.mayInteract(player, pos);
    }

    /** Places one conduit at {@code pos} as {@code player} would; true when it is there afterwards. */
    private static boolean place(ServerPlayer player, InteractionHand hand, ConduitItem conduit, BlockPos pos,
            @Nullable DyeColor colour) {
        ServerLevel level = player.serverLevel();
        ItemStack one = new ItemStack(conduit);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        one.useOn(new UseOnContext(level, player, hand, one, hit));
        if (!(level.getBlockEntity(pos) instanceof ConduitBlockEntity placed)
                || !placed.type().equals(conduit.conduitType())) {
            return false;
        }
        if (colour != null) {
            placed.setColour(colour);
        }
        return true;
    }
}
