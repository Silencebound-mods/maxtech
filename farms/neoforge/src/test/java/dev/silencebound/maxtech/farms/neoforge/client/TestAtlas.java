package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.silencebound.maxtech.lib.neoforge.testing.RecordingBuffers;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.testing.Faces;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Stand-ins for the client's block atlas and font in renderer tests, which run without a window: sprites side by side
 * in a 16-sprite-wide atlas, each named for {@link RecordingBuffers}, and a font that measures every glyph as the
 * missing one and draws no text.
 */
final class TestAtlas {
    private static final int SIZE = 16;
    private static final int COLUMNS = 16;

    private final Map<ResourceLocation, TextureAtlasSprite> sprites = new HashMap<>();
    private final RecordingBuffers.Regions regions = RecordingBuffers.SpriteLookup.regions();

    /** The sprite {@code id}, placed in the atlas the first time it is asked for. */
    TextureAtlasSprite sprite(ResourceLocation id) {
        TextureAtlasSprite known = sprites.get(id);
        if (known != null) {
            return known;
        }
        int index = sprites.size();
        SpriteContents contents = new SpriteContents(id, new FrameSize(SIZE, SIZE), new NativeImage(SIZE, SIZE, false),
                ResourceMetadata.EMPTY);
        TextureAtlasSprite sprite = new TextureAtlasSprite(id, contents, SIZE * COLUMNS, SIZE * COLUMNS,
                index % COLUMNS * SIZE, index / COLUMNS * SIZE) {
        };
        sprites.put(id, sprite);
        regions.add(id.toString(), sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1());
        return sprite;
    }

    /** Buffers that key faces by these sprites. */
    RecordingBuffers buffers() {
        return new RecordingBuffers(regions);
    }

    /** A font without glyphs: every character is as wide as the missing glyph, and nothing is drawn. */
    static Font font() {
        TextureManager textures = new TextureManager(ResourceManager.Empty.INSTANCE);
        return new Font(name -> new FontSet(textures, name), false) {
            @Override
            public int drawInBatch(FormattedCharSequence text, float x, float y, int colour, boolean shadow,
                    Matrix4f pose, MultiBufferSource buffers, Font.DisplayMode mode, int background, int light) {
                return 0;
            }
        };
    }

    /** A renderer context with only {@code font}; renderers that need more than the font cannot be made with it. */
    static BlockEntityRendererProvider.Context context(Font font) {
        return new BlockEntityRendererProvider.Context(null, null, null, null, null, font);
    }

    /** Farms' generated resources, from a test's working directory (build/test-work, maxtech.java). */
    static Path generated() {
        return Path.of("").toAbsolutePath().resolve("../../../common/src/generated/resources").normalize();
    }

    /**
     * {@code faces} (a block model's, in blocks) moved by {@code pose}, which may only scale and move, as a renderer
     * that draws the model through it puts them; each face's label starts with {@code prefix}.
     */
    static List<Faces.Face> posed(List<Faces.Face> faces, PoseStack.Pose pose, String prefix) {
        Matrix4f matrix = pose.pose();
        List<Faces.Face> out = new ArrayList<>(faces.size());
        for (Faces.Face face : faces) {
            int axis = switch (face.facing().getAxis()) {
                case X -> 0;
                case Y -> 1;
                case Z -> 2;
            };
            int u = axis == 0 ? 1 : 0;
            int v = axis == 2 ? 1 : 2;
            float[] min = new float[3];
            float[] max = new float[3];
            min[axis] = (float) face.depth();
            max[axis] = (float) face.depth();
            min[u] = (float) face.minU();
            max[u] = (float) face.maxU();
            min[v] = (float) face.minV();
            max[v] = (float) face.maxV();
            Vector3f a = matrix.transformPosition(min[0], min[1], min[2], new Vector3f());
            Vector3f b = matrix.transformPosition(max[0], max[1], max[2], new Vector3f());
            out.add(Faces.Face.ofBox(prefix + " " + face.where(), face.facing(), Math.min(a.x, b.x), Math.min(a.y, b.y),
                    Math.min(a.z, b.z), Math.max(a.x, b.x), Math.max(a.y, b.y), Math.max(a.z, b.z), face.key(),
                    face.twoSided()));
        }
        return out;
    }

    /** The six faces of the box {@code min..max}, all keyed {@code key}. */
    static List<Faces.Face> cube(String where, String key, float minX, float minY, float minZ, float maxX, float maxY,
            float maxZ) {
        List<Faces.Face> out = new ArrayList<>(6);
        for (Direction side : Direction.values()) {
            out.add(Faces.Face.ofBox(where + " " + side.getName(), side, minX, minY, minZ, maxX, maxY, maxZ, key));
        }
        return out;
    }

    /**
     * Fails when a face of {@code drawn} would z-fight one of {@code model}: what a renderer adds must not fight the
     * block it is drawn in. Overlaps within either list are left to their own checks.
     */
    static void assertNoOverlapsBetween(String what, List<Faces.Face> drawn, List<Faces.Face> model) {
        List<String> found = new ArrayList<>();
        for (Faces.Face a : drawn) {
            for (Faces.Face b : model) {
                if (Faces.fight(a, b, 1.0E-4)) {
                    found.add(new Faces.Overlap(a, b).toString());
                }
            }
        }
        if (!found.isEmpty()) {
            throw new AssertionError(
                    what + ": " + found.size() + " overlapping faces would z-fight\n  " + String.join("\n  ", found));
        }
    }
}
