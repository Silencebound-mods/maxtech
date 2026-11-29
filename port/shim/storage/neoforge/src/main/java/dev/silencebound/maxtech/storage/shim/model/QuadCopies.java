package dev.silencebound.maxtech.storage.shim.model;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.neoforged.neoforge.client.model.IQuadTransformer;

/**
 * 26.1 builds a quad's copy from its corners, packed UVs and material; 1.21.1 quads are vertex arrays. Copies a quad
 * with the same corners, colours, light and normals onto another sprite. Any thread; allocates the copy.
 */
public final class QuadCopies {
    private QuadCopies() {
    }

    /** Where a corner's UV, as a fraction of the source sprite, lands as a fraction of the target sprite. */
    @FunctionalInterface
    public interface UvMove {
        /** Index 0 of the result is u, 1 is v. */
        float[] move(float u, float v);
    }

    /** {@code quad} drawn with {@code target}, each corner's UV moved by {@code move}. */
    public static BakedQuad copy(BakedQuad quad, TextureAtlasSprite target, UvMove move) {
        TextureAtlasSprite source = quad.getSprite();
        int[] vertices = quad.getVertices().clone();
        for (int vertex = 0; vertex < 4; vertex++) {
            int at = vertex * IQuadTransformer.STRIDE + IQuadTransformer.UV0;
            float u = (Float.intBitsToFloat(vertices[at]) - source.getU0()) / (source.getU1() - source.getU0());
            float v = (Float.intBitsToFloat(vertices[at + 1]) - source.getV0()) / (source.getV1() - source.getV0());
            float[] moved = move.move(u, v);
            vertices[at] = Float.floatToRawIntBits(target.getU0() + moved[0] * (target.getU1() - target.getU0()));
            vertices[at + 1] = Float.floatToRawIntBits(target.getV0() + moved[1] * (target.getV1() - target.getV0()));
        }
        return new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), target, quad.isShade(),
                quad.hasAmbientOcclusion());
    }
}
