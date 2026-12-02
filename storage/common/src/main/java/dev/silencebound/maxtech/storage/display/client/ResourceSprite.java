package dev.silencebound.maxtech.storage.display.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.silencebound.maxtech.lib.api.client.resource.ResourceLook;
import dev.silencebound.maxtech.lib.api.client.resource.ResourceLooks;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.shim.render.SubmitNodeCollector;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.jspecify.annotations.Nullable;

/**
 * The icon of a key of a type other than items in the world (a display's or a smart label's): its look's still sprite,
 * tinted, as one full-bright square quad facing the viewer with y up. One instance per icon, set once per key and
 * reused every frame, so drawing allocates nothing. Render thread only.
 */
public final class ResourceSprite implements SubmitNodeCollector.CustomGeometryRenderer {
    private @Nullable TextureAtlasSprite sprite;
    private int tint;
    private float x0;
    private float y0;
    private float x1;
    private float y1;
    private float z;
    private int light;

    /** Takes {@code key}'s sprite and tint; false (and nothing to draw) when its type has no look. */
    public <K> boolean set(StoredKey<K> key) {
        ResourceLook<K> look = ResourceLooks.getOrNull(key.type());
        sprite = look == null ? null : look.sprite(key.key());
        tint = look == null ? 0 : 0xFF000000 | look.tint(key.key());
        return sprite != null;
    }

    /** Draws the sprite {@code size} square with its lower left corner at ({@code x}, {@code y}), {@code z} out. */
    public void submit(PoseStack pose, SubmitNodeCollector collector, float x, float y, float size, float z,
            int light) {
        TextureAtlasSprite shown = sprite;
        if (shown == null) {
            return;
        }
        x0 = x;
        y0 = y;
        x1 = x + size;
        y1 = y + size;
        this.z = z;
        this.light = light;
        collector.submitCustomGeometry(pose, RenderType.text(shown.atlasLocation()), this);
    }

    @Override
    public void render(PoseStack.Pose pose, VertexConsumer buffer) {
        TextureAtlasSprite shown = sprite;
        if (shown == null) {
            return;
        }
        // Counter-clockwise as the viewer sees it (y up); the sprite's top row at the top.
        buffer.addVertex(pose, x0, y0, z).setColor(tint).setUv(shown.getU0(), shown.getV1()).setLight(light);
        buffer.addVertex(pose, x1, y0, z).setColor(tint).setUv(shown.getU1(), shown.getV1()).setLight(light);
        buffer.addVertex(pose, x1, y1, z).setColor(tint).setUv(shown.getU1(), shown.getV0()).setLight(light);
        buffer.addVertex(pose, x0, y1, z).setColor(tint).setUv(shown.getU0(), shown.getV0()).setLight(light);
    }
}
