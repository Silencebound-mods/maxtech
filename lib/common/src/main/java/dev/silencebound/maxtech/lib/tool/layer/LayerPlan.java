package dev.silencebound.maxtech.lib.tool.layer;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * One planned conduit layer run, worked out by {@link LayerPlanner} from the world as it is: every cell in laying order
 * with what happens there, and why the run cannot go ahead, if it cannot. The client draws it as ghosts and the server
 * lays it, both from the same planner. Immutable; any thread.
 *
 * @param cells
 *            the run's cells, from the start to the end; empty when no path was found
 * @param problem
 *            why the run cannot go ahead, or {@link Problem#NONE}
 * @param at
 *            where the problem is, when it is at one cell
 */
public record LayerPlan(List<Cell> cells, Problem problem, @Nullable BlockPos at) {
    /** Why a run cannot go ahead. */
    public enum Problem {
        NONE,
        /** No conduit picked to lay yet. */
        NO_CONDUIT,
        /** The run has more cells than {@code tools.conduitLayer.maxLength}. */
        TOO_LONG,
        /** No path between the ends within reach of the search. */
        NO_PATH,
        /** A cell the run must take is in the way: protected, a block entity, unbreakable or another conduit. */
        BLOCKED,
        /** A cell of the run is not loaded. */
        UNLOADED,
        /** Picking up: an end is not a conduit. */
        NOT_A_CONDUIT,
        /** Picking up: the ends are not connected through linked conduits. */
        NOT_CONNECTED
    }

    /** What the layer does at one cell. */
    public enum Step {
        /** The cell is free (air, plants, water): a conduit goes in. */
        PLACE,
        /** A block is dug out and drops as mined; a conduit goes in. */
        DIG,
        /** A block is replaced by a conduit wearing it as its facade. */
        COVER,
        /** The cell already holds a conduit of the run's type; it stays. */
        KEEP,
        /** Picking up: the conduit here comes out. */
        REMOVE
    }

    /** One cell: where, what happens and what was there. */
    public record Cell(BlockPos pos, Step step, BlockState before) {
    }

    public LayerPlan {
        cells = List.copyOf(cells);
    }

    static LayerPlan failed(Problem problem, @Nullable BlockPos at) {
        return new LayerPlan(List.of(), problem, at);
    }

    public boolean ok() {
        return problem == Problem.NONE;
    }

    /** Conduit pieces the run takes (laying) or gives back (picking up). */
    public int pieces() {
        int count = 0;
        for (Cell cell : cells) {
            if (cell.step() != Step.KEEP) {
                count++;
            }
        }
        return count;
    }

    /** Blocks the run digs out or covers. */
    public int dug() {
        int count = 0;
        for (Cell cell : cells) {
            if (cell.step() == Step.DIG || cell.step() == Step.COVER) {
                count++;
            }
        }
        return count;
    }
}
