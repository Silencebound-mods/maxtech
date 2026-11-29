package dev.silencebound.maxtech.storage.display.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayView;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The item icon of an item count screen: the stack and its render state, made once per item and kept in the view, drawn
 * by {@link ScreenPainter#item}. The item id is in the settings, so nothing extra travels from the server.
 */
final class ScreenIcon {
    private final ItemKey key;
    private final ItemStack stack;
    private final ItemStackRenderState model = new ItemStackRenderState();

    private ScreenIcon(ItemKey key) {
        this.key = key;
        this.stack = key.toStack(1);
    }

    /**
     * The icon for {@code settings}, or null when the source is not an item count, no item is set or it is a fluid (a
     * tag has no single icon). Allocates only when the item changed.
     */
    static @Nullable ScreenIcon of(DisplayView view, DisplaySettings settings) {
        if (settings.source() != DisplaySourceKind.ITEM_COUNT) {
            return null;
        }
        StackKey set = settings.item().orElse(null);
        if (!(set instanceof ItemKey item)) {
            return null;
        }
        if (view.cachedIcon() instanceof ScreenIcon cached && cached.key.equals(item)) {
            return cached;
        }
        ScreenIcon icon = new ScreenIcon(item);
        if (icon.stack.isEmpty()) {
            return null;
        }
        view.cacheIcon(icon);
        return icon;
    }

    void draw(PoseStack pose, SubmitNodeCollector collector, float x, float y, float size) {
        ScreenPainter.item(pose, collector, stack, model, x, y, size);
    }
}
