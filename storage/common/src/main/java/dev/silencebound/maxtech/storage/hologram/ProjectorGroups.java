package dev.silencebound.maxtech.storage.hologram;

import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplayWalls;
import dev.silencebound.maxtech.storage.display.WallLayout;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Merges projectors into one screen (owner 2026-12-03, mockup b): projectors that touch side by side or stacked, face
 * the same way and are not set to stand alone form a group, which {@link WallLayout} cuts into rectangles of at most
 * {@link #MAX_SIDE} projectors a side. Each rectangle is one screen whose bottom-left projector (as the viewer sees it)
 * leads: it projects the panel, runs its screen and pays its energy. The panel may be as wide as the projectors of the
 * bottom row project together and as tall as those of the left column ({@link #capacity}). Recomputed only when a
 * projector is placed, broken or set to stand alone, never per tick. Server thread.
 */
public final class ProjectorGroups {
    /** Most projectors along one side of a group. */
    public static final int MAX_SIDE = 8;
    /** A performance bound on one re-form, not a balance value. */
    private static final int MAX_GROUP = 256;

    private ProjectorGroups() {
    }

    /**
     * How large a panel the projectors along one side of a group project together: the sum of their own largest sizes
     * ({@code sizes}, one per projector), at most {@link ProjectorSettings#MAX_SIZE}. Pure.
     */
    public static int capacity(int... sizes) {
        int sum = 0;
        for (int size : sizes) {
            sum += size;
        }
        return Math.clamp(sum, 1, ProjectorSettings.MAX_SIZE);
    }

    /** Re-forms the groups of the projectors that touch the one at {@code start}. */
    static void reform(ServerLevel level, BlockPos start) {
        if (!(level.getBlockEntity(start) instanceof HologramProjectorBlockEntity first) || first.isRemoved()) {
            return;
        }
        Direction facing = first.facing();
        if (first.projector().standalone()) {
            first.setGroup(start, 1, 1, first.ownMaxSize(), first.ownMaxSize());
            return;
        }
        Direction right = DisplayWalls.right(facing);
        Direction up = Direction.UP;
        Long2ObjectOpenHashMap<HologramProjectorBlockEntity> group = new Long2ObjectOpenHashMap<>();
        ArrayDeque<HologramProjectorBlockEntity> open = new ArrayDeque<>();
        group.put(cell(start, right), first);
        open.add(first);
        Direction[] steps = {right, right.getOpposite(), up, up.getOpposite()};
        while (!open.isEmpty() && group.size() < MAX_GROUP) {
            BlockPos pos = open.poll().getBlockPos();
            for (Direction step : steps) {
                BlockPos next = pos.relative(step);
                long cell = cell(next, right);
                HologramProjectorBlockEntity projector = group.containsKey(cell) ? null : member(level, next, facing);
                if (projector != null) {
                    group.put(cell, projector);
                    open.add(projector);
                }
            }
        }
        List<WallLayout.Rect> rects = WallLayout.partition(group.keySet(), MAX_SIDE, MAX_SIDE);
        for (WallLayout.Rect rect : rects) {
            HologramProjectorBlockEntity lead = group.get(WallLayout.pack(rect.u(), rect.v()));
            int[] row = new int[rect.width()];
            for (int du = 0; du < rect.width(); du++) {
                row[du] = group.get(WallLayout.pack(rect.u() + du, rect.v())).ownMaxSize();
            }
            int[] column = new int[rect.height()];
            for (int dv = 0; dv < rect.height(); dv++) {
                column[dv] = group.get(WallLayout.pack(rect.u(), rect.v() + dv)).ownMaxSize();
            }
            DisplaySettings shown = shown(group, rect, lead);
            for (int dv = 0; dv < rect.height(); dv++) {
                for (int du = 0; du < rect.width(); du++) {
                    HologramProjectorBlockEntity member = group.get(WallLayout.pack(rect.u() + du, rect.v() + dv));
                    member.setDisplay(shown);
                    member.setGroup(lead.getBlockPos(), rect.width(), rect.height(), capacity(row), capacity(column));
                }
            }
        }
    }

    /**
     * What a re-formed group shows: the lead's display settings unless they are the defaults and another member's are
     * not (set before the group formed), then the first such member's, bottom row first, left to right.
     */
    private static DisplaySettings shown(Long2ObjectOpenHashMap<HologramProjectorBlockEntity> group,
            WallLayout.Rect rect, HologramProjectorBlockEntity lead) {
        if (!lead.settings().equals(DisplaySettings.DEFAULT)) {
            return lead.settings();
        }
        for (int dv = 0; dv < rect.height(); dv++) {
            for (int du = 0; du < rect.width(); du++) {
                DisplaySettings settings = group.get(WallLayout.pack(rect.u() + du, rect.v() + dv)).settings();
                if (!settings.equals(DisplaySettings.DEFAULT)) {
                    return settings;
                }
            }
        }
        return DisplaySettings.DEFAULT;
    }

    private static long cell(BlockPos pos, Direction right) {
        return WallLayout.pack(pos.getX() * right.getStepX() + pos.getZ() * right.getStepZ(), pos.getY());
    }

    /** A projector at {@code pos} facing {@code facing} that joins groups, if its chunk is loaded; never loads one. */
    static @Nullable HologramProjectorBlockEntity member(Level level, BlockPos pos, Direction facing) {
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof HologramProjectorBlockEntity projector
                && !projector.isRemoved() && projector.facing() == facing && !projector.projector().standalone()
                        ? projector
                        : null;
    }

    /** The projectors a removed or now standalone one at {@code pos} touched re-form, on their next block tick. */
    static void removed(ServerLevel level, BlockPos pos, Direction facing) {
        Direction right = DisplayWalls.right(facing);
        for (Direction step : new Direction[]{right, right.getOpposite(), Direction.UP, Direction.DOWN}) {
            BlockPos next = pos.relative(step);
            HologramProjectorBlockEntity projector = member(level, next, facing);
            if (projector != null) {
                level.scheduleTick(next, projector.getBlockState().getBlock(), 1);
            }
        }
    }
}
