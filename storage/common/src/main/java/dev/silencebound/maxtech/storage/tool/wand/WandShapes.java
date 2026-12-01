package dev.silencebound.maxtech.storage.tool.wand;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;

/**
 * The positions a network builder's wand acts on. Two-corner shapes are pure: a line steps along its longest axis, a
 * wall is that line on the ground raised from the lower to the higher corner, a floor is the rectangle at the first
 * corner's height and a box (also the area {@link WandMode#REPLACE} works in) is everything between the corners. Shapes
 * are listed bottom layer first, so falling blocks land on what was placed before them. {@link #surface} reads the
 * level, on either side. Called on clicks and when the preview's target changes, never per tick.
 */
public final class WandShapes {
    private WandShapes() {
    }

    /** How many positions {@code mode}'s shape between {@code a} and {@code b} has; {@link WandMode#EXTEND}: 0. */
    public static long size(WandMode mode, BlockPos a, BlockPos b) {
        long dx = Math.abs(b.getX() - a.getX()) + 1L;
        long dy = Math.abs(b.getY() - a.getY()) + 1L;
        long dz = Math.abs(b.getZ() - a.getZ()) + 1L;
        return switch (mode) {
            case LINE -> Math.max(dx, Math.max(dy, dz));
            case WALL -> Math.max(dx, dz) * dy;
            case FLOOR -> dx * dz;
            case BOX, REPLACE -> dx * dy * dz;
            case EXTEND -> 0;
        };
    }

    /**
     * The positions of {@code mode}'s shape between {@code a} and {@code b}, each once; call only with a {@link #size}
     * the caller accepts. Empty for {@link WandMode#EXTEND}.
     */
    public static List<BlockPos> positions(WandMode mode, BlockPos a, BlockPos b) {
        List<BlockPos> out = new ArrayList<>((int) Math.min(size(mode, a, b), 4096));
        switch (mode) {
            case LINE -> line(a, b, out);
            case WALL -> {
                BlockPos groundA = new BlockPos(a.getX(), 0, a.getZ());
                BlockPos groundB = new BlockPos(b.getX(), 0, b.getZ());
                List<BlockPos> run = new ArrayList<>();
                line(groundA, groundB, run);
                for (int y = Math.min(a.getY(), b.getY()); y <= Math.max(a.getY(), b.getY()); y++) {
                    for (BlockPos ground : run) {
                        out.add(new BlockPos(ground.getX(), y, ground.getZ()));
                    }
                }
            }
            case FLOOR -> box(a, new BlockPos(b.getX(), a.getY(), b.getZ()), out);
            case BOX, REPLACE -> box(a, b, out);
            case EXTEND -> {
            }
        }
        return out;
    }

    /** The line from {@code a} to {@code b}, one position per step along the longest axis, both ends included. */
    private static void line(BlockPos a, BlockPos b, List<BlockPos> out) {
        int dx = b.getX() - a.getX();
        int dy = b.getY() - a.getY();
        int dz = b.getZ() - a.getZ();
        int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        if (steps == 0) {
            out.add(a);
            return;
        }
        for (int i = 0; i <= steps; i++) {
            out.add(new BlockPos(a.getX() + Math.round((float) dx * i / steps),
                    a.getY() + Math.round((float) dy * i / steps), a.getZ() + Math.round((float) dz * i / steps)));
        }
    }

    private static void box(BlockPos a, BlockPos b, List<BlockPos> out) {
        int minX = Math.min(a.getX(), b.getX());
        int minZ = Math.min(a.getZ(), b.getZ());
        int maxX = Math.max(a.getX(), b.getX());
        int maxZ = Math.max(a.getZ(), b.getZ());
        for (int y = Math.min(a.getY(), b.getY()); y <= Math.max(a.getY(), b.getY()); y++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    out.add(new BlockPos(x, y, z));
                }
            }
        }
    }

    /**
     * The positions one more layer on the surface clicked at {@code clicked} through {@code face} fills: the clicked
     * block and the blocks of the same kind joined to it side by side in the plane of the face, each with a replaceable
     * position in front of it, at most {@code max}, nearest first. Positions in unloaded chunks end the surface there.
     * Empty when the position in front of the clicked block is taken.
     */
    public static List<BlockPos> surface(LevelReader level, BlockPos clicked, Direction face, int max) {
        List<BlockPos> out = new ArrayList<>();
        Block block = level.getBlockState(clicked).getBlock();
        if (max <= 0 || !front(level, clicked, face, block)) {
            return out;
        }
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        seen.add(clicked);
        queue.add(clicked);
        while (!queue.isEmpty() && out.size() < max) {
            BlockPos pos = queue.poll();
            out.add(pos.relative(face));
            for (Direction side : Direction.values()) {
                if (side.getAxis() == face.getAxis()) {
                    continue;
                }
                BlockPos next = pos.relative(side);
                if (seen.add(next) && front(level, next, face, block)) {
                    queue.add(next);
                }
            }
        }
        return out;
    }

    private static boolean front(LevelReader level, BlockPos pos, Direction face, Block block) {
        BlockPos ahead = pos.relative(face);
        return level.hasChunkAt(pos) && level.hasChunkAt(ahead) && level.getBlockState(pos).is(block)
                && level.getBlockState(ahead).canBeReplaced();
    }
}
