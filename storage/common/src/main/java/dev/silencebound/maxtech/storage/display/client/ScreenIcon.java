package dev.silencebound.maxtech.storage.display.client;

import net.minecraft.client.renderer.LightTexture;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.shim.render.ItemStackRenderState;
import dev.silencebound.maxtech.storage.shim.render.SubmitNodeCollector;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The item icon of an item or tag count screen: the stacks and their render states, made once per item (or per list of
 * held tag members) and kept in the view, drawn by {@link ScreenPainter#item}. An item count shows its item, which is
 * in the settings, so nothing extra travels from the server. A tag count cycles through the tag's items the network
 * holds ({@link DisplayView#held}), one every {@link #CYCLE_TICKS} ticks, or shows the settings' item when the style
 * pins it. The cycling is the clock only: nothing is allocated per frame.
 */
final class ScreenIcon {
    /** Ticks each tag member is shown. */
    static final int CYCLE_TICKS = 20;

    /** What the icon was made for: an {@link ItemKey}, a key of another kind, or the list of held items. */
    private final Object basis;
    /** The sprite of a key of another kind than items; null for items. */
    private final @Nullable ResourceSprite sprite;
    private final ItemStack[] stacks;
    private final ItemStackRenderState[] models;
    private int shown;

    private ScreenIcon(Object basis, ItemStack[] stacks, @Nullable ResourceSprite sprite) {
        this.basis = basis;
        this.sprite = sprite;
        this.stacks = stacks;
        this.models = new ItemStackRenderState[stacks.length];
        for (int i = 0; i < models.length; i++) {
            models[i] = new ItemStackRenderState();
        }
    }

    /** The index of the item shown at {@code time} ticks among {@code count}; 0 for none. */
    static int index(float time, int count) {
        return count <= 1 ? 0 : (int) (Math.max(0F, time) / CYCLE_TICKS) % count;
    }

    /**
     * The icon for {@code settings} at {@code time}, or null when there is none to show: another source, no key set or
     * one of a kind without a look, an item tag the network holds nothing of. A key of another kind than items (also a
     * tag count of one) shows its sprite. Allocates only when the key or the held list changed.
     */
    static @Nullable ScreenIcon of(DisplayView view, DisplaySettings settings, float time) {
        Object basis;
        if (settings.source() == DisplaySourceKind.ITEM_COUNT
                || (settings.source() == DisplaySourceKind.TAG_COUNT && settings.style().pinIcon())) {
            StoredKey<?> set = settings.item().orElse(null);
            if (set == null || (!(set.key() instanceof ItemKey) && !StorageKeys.storable(set))) {
                return null;
            }
            basis = set.key() instanceof ItemKey item ? item : set;
        } else if (settings.source() == DisplaySourceKind.TAG_COUNT && settings.item().isPresent()
                && !(settings.item().get().key() instanceof ItemKey)) {
            // A tag of another kind shows the counted key: held members are items only.
            if (!StorageKeys.storable(settings.item().get())) {
                return null;
            }
            basis = settings.item().get();
        } else if (settings.source() == DisplaySourceKind.TAG_COUNT) {
            basis = view.held();
            if (view.held().isEmpty()) {
                return null;
            }
        } else {
            return null;
        }
        ScreenIcon icon;
        if (view.cachedIcon() instanceof ScreenIcon cached && cached.basis.equals(basis)) {
            icon = cached;
        } else {
            icon = make(basis);
            if (icon == null) {
                return null;
            }
            view.cacheIcon(icon);
        }
        icon.shown = index(time, icon.stacks.length);
        return icon;
    }

    private static @Nullable ScreenIcon make(Object basis) {
        if (basis instanceof ItemKey key) {
            ItemStack stack = key.toStack(1);
            return stack.isEmpty() ? null : new ScreenIcon(basis, new ItemStack[]{stack}, null);
        }
        if (basis instanceof StoredKey<?> key) {
            ResourceSprite sprite = new ResourceSprite();
            return sprite.set(key) ? new ScreenIcon(basis, new ItemStack[]{ItemStack.EMPTY}, sprite) : null;
        }
        List<?> held = (List<?>) basis;
        ItemStack[] stacks = new ItemStack[held.size()];
        for (int i = 0; i < stacks.length; i++) {
            stacks[i] = new ItemStack((Item) held.get(i));
        }
        return new ScreenIcon(basis, stacks, null);
    }

    void draw(PoseStack pose, SubmitNodeCollector collector, float x, float y, float size) {
        ResourceSprite other = sprite;
        if (other != null) {
            other.submit(pose, collector, x, y, size, 0.01F, LightTexture.FULL_BRIGHT);
            return;
        }
        ScreenPainter.item(pose, collector, stacks[shown], models[shown], x, y, size);
    }
}
