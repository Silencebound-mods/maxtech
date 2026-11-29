package dev.silencebound.maxtech.storage.neoforge.client;

import dev.silencebound.maxtech.lib.shim.client.render.Transparency;
import dev.silencebound.maxtech.storage.network.LinkLook;
import dev.silencebound.maxtech.storage.shim.model.BlockStateModel;
import dev.silencebound.maxtech.storage.shim.model.BlockStateModelPart;
import dev.silencebound.maxtech.storage.shim.model.DynamicBlockStateModel;
import dev.silencebound.maxtech.storage.shim.model.PortLevels;
import dev.silencebound.maxtech.storage.shim.model.QuadCollection;
import dev.silencebound.maxtech.storage.shim.model.QuadCopies;
import dev.silencebound.maxtech.storage.shim.model.SimpleModelWrapper;
import dev.silencebound.maxtech.storage.shim.render.Material;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A device block's model with the line on its front in the device's {@link LinkLook} (MTX, owner 2026-10-17). The front
 * textures ({@link LinkLook#FRONT_TEXTURES}) carry the online line, so online draws the block's own model unchanged and
 * items show it. For no channel and offline, every front quad gets a copy on top: the same four corners, so the same
 * depth, light and ambient occlusion, drawn with the look's line overlay (transparent but for the line, so in the
 * cutout layer, which draws after the solid one and wins at equal depth, as vanilla's grass overlay does). The copies
 * are made once per block state when models bake; meshing only adds a cached part. No block entity renderer.
 */
final class LinkLineModel implements DynamicBlockStateModel {
    private static final Direction[] SIDES = Direction.values();

    private final BlockStateModel base;
    private final BlockStateModelPart overlay;
    private final LinkLook look;

    /** The geometry key while the base model gives one: the overlay changes the geometry. */
    private record Key(Object base, LinkLook look) {
    }

    private LinkLineModel(BlockStateModel base, BlockStateModelPart overlay, LinkLook look) {
        this.base = base;
        this.overlay = overlay;
        this.look = look;
    }

    /**
     * {@code state}'s model: {@code base} with the line of the state's {@link LinkLook#PROPERTY} on its fronts, drawn
     * from {@code lines} (one overlay per look but online). Returns {@code base} itself for online and for a model that
     * draws no front texture.
     */
    static BlockStateModel wrap(BlockStateModel base, BlockState state, Map<LinkLook, Material.Baked> lines) {
        LinkLook look = state.getValue(LinkLook.PROPERTY);
        Material.Baked line = lines.get(look);
        if (line == null) {
            return base;
        }
        List<BlockStateModelPart> parts = new ArrayList<>();
        base.collectParts(PortLevels.EMPTY, BlockPos.ZERO, state, RandomSource.create(42L), parts);
        BlockStateModelPart overlay = overlay(parts, line);
        return overlay == null ? base : new LinkLineModel(base, overlay, look);
    }

    /** The line copies of every front quad in {@code parts}, drawn with {@code line}; null when there is none. */
    static @Nullable BlockStateModelPart overlay(List<BlockStateModelPart> parts, Material.Baked line) {
        QuadCollection.Builder quads = new QuadCollection.Builder();
        boolean any = false;
        for (BlockStateModelPart part : parts) {
            for (Direction side : SIDES) {
                for (BakedQuad quad : part.getQuads(side)) {
                    if (front(quad)) {
                        quads.addCulledFace(side, copy(quad, line));
                        any = true;
                    }
                }
            }
            for (BakedQuad quad : part.getQuads(null)) {
                if (front(quad)) {
                    quads.addUnculledFace(copy(quad, line));
                    any = true;
                }
            }
        }
        return any ? new SimpleModelWrapper(quads.build(), true, line) : null;
    }

    private static boolean front(BakedQuad quad) {
        return LinkLook.isFront(quad.getSprite().contents().name());
    }

    /**
     * {@code quad} drawn with {@code line} instead of its own sprite: the same corners, normals, colours, light and
     * shading, each corner's UV moved to the same spot of the line's sprite, in the layer the line's pixels ask for.
     */
    static BakedQuad copy(BakedQuad quad, Material.Baked line) {
        return QuadCopies.copy(quad, line.sprite(), (u, v) -> new float[]{u, v});
    }

    @Override
    public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
            List<BlockStateModelPart> output) {
        base.collectParts(level, pos, state, random, output);
        output.add(overlay);
    }

    @Override
    public @Nullable Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state,
            RandomSource random) {
        Object key = base.createGeometryKey(level, pos, state, random);
        return key == null ? null : new Key(key, look);
    }

    @Override
    public Material.Baked particleMaterial() {
        return base.particleMaterial();
    }

    @Override
    public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return base.particleMaterial(level, pos, state);
    }

    @Override
    public int materialFlags() {
        return base.materialFlags();
    }

    @Override
    public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return base.materialFlags(level, pos, state);
    }
}
