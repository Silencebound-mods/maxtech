package dev.silencebound.maxtech.lib.api.client.hologram;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.IdentityHashMap;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.Nullable;

/**
 * Hands out the buffers of a {@link MultiBufferSource} with every render type switched to not write depth. Panels are
 * translucent; written depth would make the translucent terrain drawn after them (a vat's glass) fail its depth test
 * wherever a panel overlaps it. Panels are drawn last, against the solid level's depth ({@link Holograms#flush}),
 * farthest first, so they need no depth of their own, and Lib puts the level's depth back after them. The depth test
 * itself stays on, so walls still hide panels. One instance is reused, the wrapper types are made once per vanilla
 * type. Client render thread only.
 */
final class NoDepthWrite implements MultiBufferSource {
    static final NoDepthWrite INSTANCE = new NoDepthWrite();

    private final IdentityHashMap<RenderType, RenderType> wrapped = new IdentityHashMap<>();
    private @Nullable MultiBufferSource source;

    private NoDepthWrite() {
    }

    /** The wrapper over {@code buffers}; valid until the next call. */
    static MultiBufferSource over(MultiBufferSource buffers) {
        if (buffers == INSTANCE) {
            return buffers;
        }
        INSTANCE.source = buffers;
        return INSTANCE;
    }

    @Override
    public com.mojang.blaze3d.vertex.VertexConsumer getBuffer(RenderType type) {
        MultiBufferSource buffers = source;
        if (buffers == null) {
            throw new IllegalStateException("not wrapping a buffer source");
        }
        RenderType noDepth = wrapped.get(type);
        if (noDepth == null) {
            noDepth = new Wrapper(type);
            wrapped.put(type, noDepth);
        }
        return buffers.getBuffer(noDepth);
    }

    /** {@code delegate} with the depth mask off while it draws. */
    private static final class Wrapper extends RenderType {
        private final RenderType delegate;

        Wrapper(RenderType delegate) {
            super("maxtech_lib_no_depth_write_" + delegate, delegate.format(), delegate.mode(), delegate.bufferSize(),
                    delegate.affectsCrumbling(), delegate.sortOnUpload(), () -> {
                        delegate.setupRenderState();
                        RenderSystem.depthMask(false);
                    }, () -> {
                        delegate.clearRenderState();
                        RenderSystem.depthMask(true);
                    });
            this.delegate = delegate;
        }

        @Override
        public boolean canConsolidateConsecutiveGeometry() {
            return delegate.canConsolidateConsecutiveGeometry();
        }
    }
}
