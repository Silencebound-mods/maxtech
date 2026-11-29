package dev.silencebound.maxtech.storage.shim.model;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/**
 * 26.1's {@code QuadCollection}: quads by culling side, here also by chunk layer. Immutable; any thread.
 */
public final class QuadCollection {
    private static final int SIDES = 7;
    /** By layer * SIDES + side ({@code Direction} ordinal, 6 for the unculled ones). */
    private final List<BakedQuad>[] byLayer;
    /** By side, every layer. */
    private final List<BakedQuad>[] all;
    private final int layers;

    private QuadCollection(List<BakedQuad>[] byLayer, List<BakedQuad>[] all, int layers) {
        this.byLayer = byLayer;
        this.all = all;
        this.layers = layers;
    }

    private static int side(@Nullable Direction side) {
        return side == null ? SIDES - 1 : side.ordinal();
    }

    public List<BakedQuad> getQuads(@Nullable Direction side) {
        return all[side(side)];
    }

    public List<BakedQuad> getQuads(@Nullable Direction side, int layer) {
        return byLayer[layer * SIDES + side(side)];
    }

    public int layers() {
        return layers;
    }

    /** Collects quads; the layer of a quad added without one comes from its sprite ({@link Layers#of}). */
    public static final class Builder {
        private final List<List<BakedQuad>> byLayer = new ArrayList<>();
        private int layers;

        public Builder() {
            for (int i = 0; i < Layers.COUNT * SIDES; i++) {
                byLayer.add(new ArrayList<>());
            }
        }

        public Builder addCulledFace(Direction side, BakedQuad quad) {
            return add(side, quad, Layers.of(quad.getSprite(), false));
        }

        public Builder addUnculledFace(BakedQuad quad) {
            return add(null, quad, Layers.of(quad.getSprite(), false));
        }

        /** Port addition: a quad in a given layer. */
        public Builder add(@Nullable Direction side, BakedQuad quad, int layer) {
            byLayer.get(layer * SIDES + side(side)).add(quad);
            layers |= 1 << layer;
            return this;
        }

        @SuppressWarnings("unchecked")
        public QuadCollection build() {
            List<BakedQuad>[] lists = new List[Layers.COUNT * SIDES];
            List<BakedQuad>[] all = new List[SIDES];
            for (int side = 0; side < SIDES; side++) {
                List<BakedQuad> every = new ArrayList<>();
                for (int layer = 0; layer < Layers.COUNT; layer++) {
                    List<BakedQuad> quads = byLayer.get(layer * SIDES + side);
                    lists[layer * SIDES + side] = List.copyOf(quads);
                    every.addAll(quads);
                }
                all[side] = List.copyOf(every);
            }
            return new QuadCollection(lists, all, layers);
        }
    }
}
