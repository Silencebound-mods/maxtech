package dev.silencebound.maxtech.storage.shim.model;

import dev.silencebound.maxtech.lib.shim.client.render.Transparency;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import org.jspecify.annotations.Nullable;

/**
 * The chunk layers a part's quads land in, by index: solid (0), cutout (1), translucent (2), as Lib's conduit model
 * keeps them. A quad's layer is the one its sprite's pixels call for (26.1's {@code ChunkSectionLayer.byTransparency}).
 */
public final class Layers {
    public static final int COUNT = 3;
    public static final int SOLID = 0;
    public static final int CUTOUT = 1;
    public static final int TRANSLUCENT = 2;

    private Layers() {
    }

    /** {@code sprite}'s layer; {@code forceTranslucent} for a material that asks for the translucent one. */
    public static int of(TextureAtlasSprite sprite, boolean forceTranslucent) {
        if (forceTranslucent) {
            return TRANSLUCENT;
        }
        Transparency transparency = Transparency.of(sprite);
        return transparency.hasTranslucent() ? TRANSLUCENT : transparency.hasTransparent() ? CUTOUT : SOLID;
    }

    /** The layer index of {@code type}, or -1 for a type that is none of the three (all quads then). */
    public static int index(@Nullable RenderType type) {
        if (type == null) {
            return -1;
        }
        RenderType[] types = Holder.TYPES;
        for (int i = 0; i < types.length; i++) {
            if (types[i] == type) {
                return i;
            }
        }
        return type == RenderType.cutoutMipped() ? CUTOUT : -1;
    }

    /** The render type set of the layers in {@code mask}; allocates nothing. */
    public static ChunkRenderTypeSet set(int mask) {
        return Holder.SETS[mask & ((1 << COUNT) - 1)];
    }

    /** The mask of {@code types}, mapped to the three layers. */
    public static int mask(ChunkRenderTypeSet types) {
        int mask = 0;
        for (RenderType type : types) {
            int index = index(type);
            mask |= index < 0 ? 1 << SOLID : 1 << index;
        }
        return mask;
    }

    /** The render type of layer {@code index}. */
    public static RenderType type(int index) {
        return Holder.TYPES[index];
    }

    // Held apart so the class loads without render state.
    private static final class Holder {
        static final RenderType[] TYPES = {RenderType.solid(), RenderType.cutout(), RenderType.translucent()};
        static final ChunkRenderTypeSet[] SETS = new ChunkRenderTypeSet[1 << COUNT];

        static {
            for (int mask = 0; mask < SETS.length; mask++) {
                List<RenderType> types = new ArrayList<>();
                for (int i = 0; i < COUNT; i++) {
                    if ((mask & (1 << i)) != 0) {
                        types.add(TYPES[i]);
                    }
                }
                SETS[mask] = ChunkRenderTypeSet.of(types);
            }
        }
    }
}
