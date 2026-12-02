package dev.silencebound.maxtech.storage.neoforge.client;

import dev.silencebound.maxtech.lib.shim.client.render.CuboidFace;
import dev.silencebound.maxtech.lib.shim.client.render.Quadrant;
import dev.silencebound.maxtech.storage.controller.ControllerBlock;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.controller.ControllerFace;
import dev.silencebound.maxtech.storage.controller.ControllerStatus;
import dev.silencebound.maxtech.storage.shim.model.BlockStateModel;
import dev.silencebound.maxtech.storage.shim.model.BlockStateModelPart;
import dev.silencebound.maxtech.storage.shim.model.DynamicBlockStateModel;
import dev.silencebound.maxtech.storage.shim.render.Material;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * The storage controller's model (M7R item 7, design "Runic sigil" on plate B): the same face on all six sides of every
 * controller block, with connected textures and a glow that rolls outward through the multiblock. No block entity
 * renderer, nothing ticks; all parts are baked once when models bake.
 *
 * <p>
 * Each face is two layers. The plate ({@code controller/face/plate}, cutout) is the block's datagen model, Lib's
 * connected-texture model: its grooves are cut out and its 1 px frame drawn only on the multiblock's outer edges and
 * inner corners, from the connections Lib keeps in the block states. Behind it, {@link #GLOW_INSET} pixels into the
 * block, lies the glow plane ({@code glow_<status>_<phase>}), opaque and full-bright, seen through the grooves; it is
 * never coplanar with the plate. The glow sprites are vanilla texture animations that all run on the block atlas's one
 * clock; each status has {@link ControllerFace#PHASES} copies started at different frames, and every face takes the
 * copy for its distance from the multiblock's centre ({@link ControllerFace#phase}, from the block entity's synced
 * {@link ControllerBlockEntity#GLOW_CENTRE}), so faces further out light up later and the waves travel outward block by
 * block. Off has one still, unlit glow plane.
 */
final class ControllerFaceModel implements DynamicBlockStateModel {
    /** How far the glow plane lies behind the plate, in pixels. */
    static final float GLOW_INSET = 0.25F;
    private static final CuboidFace.UVs WHOLE = new CuboidFace.UVs(0, 0, 16, 16);
    private static final Direction[] FACES = Direction.values();
    private static final int FULL_BRIGHT = 15;

    private final BlockStateModel plate;
    private final Glow glow;

    /**
     * {@code plate} is the state's baked datagen model (Lib's connected-texture model); {@code glow} the glow planes.
     */
    ControllerFaceModel(BlockStateModel plate, Glow glow) {
        this.plate = plate;
        this.glow = glow;
    }

    /** The glow planes, baked once for every controller state: per status, by face * phases + phase. */
    static final class Glow {
        private final EnumMap<ControllerStatus, BlockStateModelPart[]> parts = new EnumMap<>(ControllerStatus.class);

        /** {@code sprites} holds the glow sprites per status: one per phase for an animated status, one for off. */
        Glow(Map<ControllerStatus, List<Material.Baked>> sprites, Material.Baked particle) {
            for (ControllerStatus status : ControllerStatus.values()) {
                List<Material.Baked> list = sprites.get(status);
                if (list == null) {
                    throw new IllegalArgumentException("No glow sprites for " + status);
                }
                int emission = status == ControllerStatus.OFF ? 0 : FULL_BRIGHT;
                BlockStateModelPart[] baked = new BlockStateModelPart[FACES.length * list.size()];
                for (Direction face : FACES) {
                    for (int phase = 0; phase < list.size(); phase++) {
                        baked[face.get3DDataValue() * list.size() + phase] = QuadBaking
                                .part(List.of(new QuadBaking.Face(inset(face), face, list.get(phase), WHOLE,
                                        Quadrant.R0, -1, true, emission)), particle);
                    }
                }
                parts.put(status, baked);
            }
        }
    }

    /** The full block with {@code face}'s side moved {@link #GLOW_INSET} pixels inwards. */
    static AABB inset(Direction face) {
        return switch (face) {
            case DOWN -> new AABB(0, GLOW_INSET, 0, 16, 16, 16);
            case UP -> new AABB(0, 0, 0, 16, 16 - GLOW_INSET, 16);
            case NORTH -> new AABB(0, 0, GLOW_INSET, 16, 16, 16);
            case SOUTH -> new AABB(0, 0, 0, 16, 16, 16 - GLOW_INSET);
            case WEST -> new AABB(GLOW_INSET, 0, 0, 16, 16, 16);
            case EAST -> new AABB(0, 0, 0, 16 - GLOW_INSET, 16, 16);
        };
    }

    @Override
    public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
            List<BlockStateModelPart> output) {
        plate.collectParts(level, pos, state, random, output);
        Integer packed = level.getModelData(pos).get(ControllerBlockEntity.GLOW_CENTRE);
        int centre = packed == null ? 0 : packed;
        ControllerStatus status = state.hasProperty(ControllerBlock.STATUS)
                ? state.getValue(ControllerBlock.STATUS)
                : ControllerStatus.OFF;
        BlockStateModelPart[] parts = glow.parts.get(status);
        if (parts == null) {
            return;
        }
        int phases = parts.length / FACES.length;
        for (Direction face : FACES) {
            int phase = phases == 1 ? 0 : ControllerFace.phase(centre, face);
            output.add(parts[face.get3DDataValue() * phases + phase]);
        }
    }

    @Override
    public Material.Baked particleMaterial() {
        return plate.particleMaterial();
    }

    @Override
    public int materialFlags() {
        // The glow strips are animated.
        return BlockStateModel.FLAG_ANIMATED;
    }
}
