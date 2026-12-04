package dev.silencebound.maxtech.storage.tool.settings;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.resources.ResourceLocation;

/**
 * One device's settings for the settings card ({@link SettingsCopyable}): its kind, which a paste must match, how to
 * write the settings as item components (the same components the device's item carries) and how to apply such
 * components to the live device, saving it and waking its work. A paste only ever sees components its own kind's
 * {@code copy} wrote. Server thread.
 *
 * @param kind
 *            what the settings fit; the card pastes only onto devices of the same kind
 * @param copy
 *            the settings as components, leaving out defaults like the device's item does
 * @param paste
 *            applies settings components; a missing component means that setting's default
 */
public record DeviceSettings(ResourceLocation kind, Supplier<DataComponentMap> copy,
        Consumer<DataComponentHolder> paste) {
    /** The lang key of a kind's name, {@code settings_card.<namespace>.<path>}. */
    public static String storedKey(ResourceLocation kind) {
        return "settings_card." + kind.getNamespace() + "." + kind.getPath().replace('/', '.');
    }

    /** A kind in Storage's namespace. */
    public static ResourceLocation kind(String path) {
        return MaxtechStorage.id(path);
    }
}
