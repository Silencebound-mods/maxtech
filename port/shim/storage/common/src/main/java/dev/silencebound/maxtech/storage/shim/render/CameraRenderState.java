package dev.silencebound.maxtech.storage.shim.render;

import net.minecraft.world.phys.Vec3;

/** The part of 26.1's {@code CameraRenderState} Storage reads: the camera's position. Render thread. */
public final class CameraRenderState {
    public Vec3 pos = Vec3.ZERO;
}
