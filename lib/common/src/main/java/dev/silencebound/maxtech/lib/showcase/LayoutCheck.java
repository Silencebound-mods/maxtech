package dev.silencebound.maxtech.lib.showcase;

import dev.silencebound.maxtech.lib.api.showcase.PadTemplate;
import dev.silencebound.maxtech.lib.api.showcase.PadZone;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Checks a freshly built station against the pad template ({@link PadTemplate}): nothing outside the pad or above
 * {@link PadTemplate#HEIGHT}, the walkway around it free, a floor under the whole pad, the sign with the station's
 * title and the checklist post in place, and every floor marker on the pad, on its zone's floor, with a step the
 * checklist has and its text display there. Server thread.
 */
final class LayoutCheck {
    /** Layers above the pad's height that must stay empty. */
    private static final int ABOVE = 3;

    private LayoutCheck() {
    }

    static List<String> check(Showroom.Hall hall, ShowcaseStation station) {
        List<String> problems = new ArrayList<>();
        Showroom.Built built = Showroom.build(hall, station, null);
        if (built.error() != null) {
            problems.add("the build failed: " + built.error().getMessage());
        }
        ServerLevel level = hall.level();
        BlockPos origin = built.pad().origin();
        int size = PadTemplate.SIZE;
        int walkway = PadTemplate.WALKWAY;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = -walkway; x < size + walkway; x++) {
            for (int z = -walkway; z < size + walkway; z++) {
                boolean onPad = x >= 0 && x < size && z >= 0 && z < size;
                if (onPad) {
                    pos.set(origin.getX() + x, origin.getY() - 1, origin.getZ() + z);
                    if (level.getBlockState(pos).isAir()) {
                        problems.add("no floor at pad (" + x + ", -1, " + z + ")");
                    }
                    for (int y = PadTemplate.HEIGHT; y < PadTemplate.HEIGHT + ABOVE; y++) {
                        pos.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
                        if (!level.getBlockState(pos).isAir()) {
                            problems.add("a block above the pad's height at pad (" + x + ", " + y + ", " + z + ")");
                        }
                    }
                    continue;
                }
                pos.set(origin.getX() + x, origin.getY() - 1, origin.getZ() + z);
                BlockState floor = level.getBlockState(pos);
                if (!floor.isAir() && !floor.is(Blocks.STONE_BRICKS)) {
                    problems.add("the walkway floor is changed at pad (" + x + ", -1, " + z + ")");
                }
                for (int y = 0; y < PadTemplate.HEIGHT; y++) {
                    pos.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
                    BlockState state = level.getBlockState(pos);
                    if (!state.isAir() && !(y == 0 && isHeader(hall, pos) && state.is(Blocks.OAK_SIGN))) {
                        problems.add("a block on the walkway at pad (" + x + ", " + y + ", " + z + ")");
                    }
                }
            }
        }
        BlockPos signPos = origin.offset(PadTemplate.SIGN_X, 0, 0);
        if (!(level.getBlockEntity(signPos) instanceof SignBlockEntity sign)
                || !sign.getFrontText().getMessage(0, false).getString().equals(station.title().getString())) {
            problems.add("the sign with the title is not at pad (" + PadTemplate.SIGN_X + ", 0, 0)");
        }
        if (!level.getBlockState(origin.offset(PadTemplate.POST_X, 0, 0)).is(Blocks.LECTERN)) {
            problems.add("the checklist post is not at pad (" + PadTemplate.POST_X + ", 0, 0)");
        }
        for (HallData.Marker marker : built.pad().markers) {
            BlockPos at = marker.pos();
            boolean inside = at.getX() >= 1 && at.getX() < size - 1 && at.getZ() >= 1 && at.getZ() < size - 1;
            boolean onFloor = at.getY() == 0 || (at.getY() == PadZone.MACHINERY.y() && inMachinery(at));
            if (!inside || !onFloor) {
                problems.add("marker " + marker.step() + " is not on the pad's floor at pad " + at.toShortString());
            }
            if (marker.step() < 1 || marker.step() > station.steps().size()) {
                problems.add("marker " + marker.step() + " names no checklist step");
            }
            BlockPos world = origin.offset(at);
            if (level.getEntities(EntityType.TEXT_DISPLAY, new AABB(world),
                    entity -> entity.getTags().contains(Pads.TAG)).isEmpty()) {
                problems.add("marker " + marker.step() + " has no text display at pad " + at.toShortString());
            }
        }
        AABB pad = Pads.bounds(origin);
        AABB around = pad.inflate(walkway, 0, walkway).expandTowards(0, ABOVE, 0);
        for (Entity entity : level.getEntities((Entity) null, around, entity -> !(entity instanceof Player))) {
            if (!pad.contains(entity.position())) {
                problems.add("a " + entity.getType().toShortString() + " outside the pad at "
                        + entity.blockPosition().subtract(origin).toShortString());
            }
        }
        return problems;
    }

    private static boolean inMachinery(BlockPos local) {
        PadZone zone = PadZone.MACHINERY;
        return zone.contains(local.getX() - zone.x(), 0, local.getZ() - zone.z());
    }

    private static boolean isHeader(Showroom.Hall hall, BlockPos pos) {
        for (HallData.Row row : hall.data().rows()) {
            if (hall.origin().offset(HallLayout.header(row.side(), row.index())).equals(pos)) {
                return true;
            }
        }
        return false;
    }
}
