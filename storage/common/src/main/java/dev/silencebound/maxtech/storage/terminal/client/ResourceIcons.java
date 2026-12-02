package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.lib.api.client.resource.ResourceLook;
import dev.silencebound.maxtech.lib.api.client.resource.ResourceLooks;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.RenderPipelines;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.ResourceDescriptions;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Screens' names and icons for keys of types other than items and fluids, through the type's {@link ResourceLook}: its
 * still sprite tinted, 16 pixels square, and its name; a type without a look is named by {@link ResourceDescriptions}
 * and drawn as nothing. Client thread only; allocates nothing to draw.
 */
public final class ResourceIcons {
    private ResourceIcons() {
    }

    /** {@code key}'s name as the type's look gives it. */
    public static Component name(StoredKey<?> key) {
        Component name = lookName(key);
        return name != null ? name : ResourceDescriptions.name(key);
    }

    private static <K> @Nullable Component lookName(StoredKey<K> key) {
        ResourceLook<K> look = ResourceLooks.getOrNull(key.type());
        return look == null ? null : look.name(key.key());
    }

    /**
     * Draws {@code key} over a filter slot at {@code x}, {@code y} when the slot shows it as a ghost: a key of a type
     * other than items and fluids (a {@code ResourceGhostItem}); items and fluids draw as their own stacks.
     */
    public static void drawGhost(GuiGraphicsExtractor graphics, StoredKey<?> key, int x, int y) {
        if (!StorageKeys.movable(key) && StorageKeys.storable(key)) {
            draw(graphics, key, x, y);
        }
    }

    /** Draws {@code key}'s sprite, tinted, as a 16 by 16 icon at {@code x}, {@code y}. */
    public static <K> void draw(GuiGraphicsExtractor graphics, StoredKey<K> key, int x, int y) {
        ResourceLook<K> look = ResourceLooks.getOrNull(key.type());
        if (look != null) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, look.sprite(key.key()), x, y, 16, 16,
                    look.tint(key.key()));
        }
    }
}
