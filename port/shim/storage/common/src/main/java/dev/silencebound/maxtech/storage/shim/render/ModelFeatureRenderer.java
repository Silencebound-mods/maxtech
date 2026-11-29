package dev.silencebound.maxtech.storage.shim.render;

/** 26.1's {@code ModelFeatureRenderer}, for its block breaking overlay type; 1.21.1 passes none to renderers. */
public final class ModelFeatureRenderer {
    private ModelFeatureRenderer() {
    }

    /** 26.1's breaking progress of a block; never made on 1.21.1. */
    public static final class CrumblingOverlay {
        private CrumblingOverlay() {
        }
    }
}
