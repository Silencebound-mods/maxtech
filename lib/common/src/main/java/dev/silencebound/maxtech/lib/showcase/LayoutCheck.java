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
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.phys.AABB;

/**
 * Checks a freshly built station against the pad template ({@link PadTemplate}): nothing below the pad's floor or above
 * {@link PadTemplate#HEIGHT}, the walkway around it free at every height, a floor under the whole pad and no hole in
 * the machinery platform, the sign with the station's title and the checklist post in place, and every floor marker on
 * the pad, on its zone's floor, with a step the checklist has and its text display there. Server thread.
 */
final class LayoutCheck {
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
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                pos.set(origin.getX() + x, origin.getY() - 1, origin.getZ() + z);
                if (level.getBlockState(pos).isAir()) {
                    problems.add("no floor at pad (" + x + ", -1, " + z + ")");
                }
            }
        }
        PadZone platform = PadZone.PLATFORM;
        for (int x = platform.x(); x < platform.x() + platform.width(); x++) {
            for (int z = platform.z(); z < platform.z() + platform.depth(); z++) {
                pos.set(origin.getX() + x, origin.getY() + platform.y(), origin.getZ() + z);
                if (level.getBlockState(pos).isAir()) {
                    problems.add(
                            "a hole in the machinery platform at pad (" + x + ", " + platform.y() + ", " + z + ")");
                }
            }
        }
        Pads.forEachBlock(level, origin, (at, onPad, y, state) -> {
            String where = "at pad (" + (at.getX() - origin.getX()) + ", " + y + ", " + (at.getZ() - origin.getZ())
                    + ")";
            if (onPad) {
                if (y < -1) {
                    problems.add("a block below the pad's floor " + where);
                } else if (y >= PadTemplate.HEIGHT) {
                    problems.add("a block above the pad's height " + where);
                }
            } else if (y == -1) {
                if (!state.is(Blocks.STONE_BRICKS)) {
                    problems.add("the walkway floor is changed " + where);
                }
            } else if (!(y == 0 && state.is(Blocks.OAK_SIGN) && hall.isHeader(at))) {
                problems.add("a block on the walkway " + where);
            }
        });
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
            // A chunk whose entities are not loaded yet (a far pad nobody stands at) shows none; its marker is not
            // checked there.
            if (level.areEntitiesLoaded(ChunkPos.asLong(world)) && level.getEntities(EntityType.TEXT_DISPLAY,
                    new AABB(world), entity -> entity.getTags().contains(Pads.TAG)).isEmpty()) {
                problems.add("marker " + marker.step() + " has no text display at pad " + at.toShortString());
            }
        }
        AABB pad = Pads.bounds(origin);
        for (Entity entity : level.getEntities((Entity) null, Pads.volume(level, origin),
                entity -> !(entity instanceof Player))) {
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
}
