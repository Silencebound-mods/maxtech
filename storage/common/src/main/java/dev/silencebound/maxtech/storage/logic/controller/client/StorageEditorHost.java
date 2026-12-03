package dev.silencebound.maxtech.storage.logic.controller.client;

import dev.silencebound.maxtech.lib.client.logic.EditorHost;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.crafting.client.KeyDisplay;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.ResourcePicks;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Storage as the node editor's host: device labels, key display and resource search. Client thread only. */
public final class StorageEditorHost implements EditorHost {
    @Override
    public String cleanLabel(String raw) {
        return DeviceLabel.clean(raw);
    }

    @Override
    public String labelKey(String raw) {
        return DeviceLabel.key(raw);
    }

    @Override
    public ItemStack icon(StoredKey<?> key) {
        return KeyDisplay.icon(key);
    }

    @Override
    public Component name(StoredKey<?> key) {
        return KeyDisplay.name(key);
    }

    @Override
    public void draw(GuiGraphicsExtractor graphics, StoredKey<?> key, int x, int y) {
        KeyDisplay.draw(graphics, key, x, y);
    }

    @Override
    public boolean movable(StoredKey<?> key) {
        return StorageKeys.movable(key);
    }

    @Override
    public boolean storable(StoredKey<?> key) {
        return StorageKeys.storable(key);
    }

    @Override
    public StoredKey<FluidKey> fluid(FluidKey key) {
        return StorageKeys.of(key);
    }

    @Override
    public void searchOthers(String query, Predicate<StoredKey<?>> named, int max, List<StoredKey<?>> into) {
        ResourcePicks.search(query, named, max, into);
    }
}
