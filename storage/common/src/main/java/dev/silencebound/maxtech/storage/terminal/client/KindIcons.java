package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.lib.api.client.resource.ResourceLook;
import dev.silencebound.maxtech.lib.api.client.resource.ResourceLooks;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.RenderPipelines;
import dev.silencebound.maxtech.storage.terminal.KindDescriptions;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Screens' names and icons for keys of kinds other than items and fluids, through the kind's {@link ResourceLook}: its
 * still sprite tinted, 16 pixels square, and its name; a kind without a look is named by {@link KindDescriptions} and
 * drawn as nothing. Client thread only; allocates nothing to draw.
 */
public final class KindIcons {
    private KindIcons() {
    }

    /** {@code key}'s name as the kind's look gives it. */
    public static Component name(KindKey<?> key) {
        Component name = lookName(key);
        return name != null ? name : KindDescriptions.name(key);
    }

    private static <K> @Nullable Component lookName(KindKey<K> key) {
        ResourceLook<K> look = ResourceLooks.getOrNull(key.kind());
        return look == null ? null : look.name(key.key());
    }

    /** Draws {@code key}'s sprite, tinted, as a 16 by 16 icon at {@code x}, {@code y}. */
    public static <K> void draw(GuiGraphicsExtractor graphics, KindKey<K> key, int x, int y) {
        ResourceLook<K> look = ResourceLooks.getOrNull(key.kind());
        if (look != null) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, look.sprite(key.key()), x, y, 16, 16,
                    look.tint(key.key()));
        }
    }
}
