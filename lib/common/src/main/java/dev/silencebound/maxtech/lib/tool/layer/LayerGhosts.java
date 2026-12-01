package dev.silencebound.maxtech.lib.tool.layer;

import dev.silencebound.maxtech.lib.client.ghost.GhostSet;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/**
 * The ghosts of a planned run: a filled cell per conduit to come, coloured by what happens there (free space, dug,
 * covered), an outline on conduits that stay or are picked up, and a red cell where the run is stuck. Pure; any thread.
 */
public final class LayerGhosts {
    static final int PLACE = 0x4046B2BD;
    static final int DIG = 0x40E08A2E;
    static final int COVER = 0x4058C060;
    static final int KEEP = 0xFF9A9A9A;
    static final int REMOVE = 0xFFD04040;
    static final int STUCK = 0x60E04040;
    static final int START = 0xFF46B2BD;

    private LayerGhosts() {
    }

    /** The ghosts of {@code plan}. */
    public static GhostSet of(LayerPlan plan) {
        GhostSet.Builder ghosts = GhostSet.builder();
        for (LayerPlan.Cell cell : plan.cells()) {
            switch (cell.step()) {
                case PLACE -> ghosts.add(cell.pos(), PLACE, GhostSet.Style.FILLED);
                case DIG -> ghosts.add(cell.pos(), DIG, GhostSet.Style.FILLED);
                case COVER -> ghosts.add(cell.pos(), COVER, GhostSet.Style.FILLED);
                case KEEP -> ghosts.add(cell.pos(), KEEP, GhostSet.Style.OUTLINE);
                case REMOVE -> ghosts.add(cell.pos(), REMOVE, GhostSet.Style.OUTLINE);
            }
        }
        BlockPos at = plan.at();
        if (at != null) {
            ghosts.add(at, STUCK, GhostSet.Style.FILLED);
        }
        return ghosts.build();
    }

    /** The ghost of a start with no end yet. */
    public static GhostSet start(@Nullable BlockPos start) {
        return start == null ? GhostSet.EMPTY : GhostSet.builder().add(start, START, GhostSet.Style.OUTLINE).build();
    }
}
