package dev.silencebound.maxtech.storage.tool.wheel.client;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.terminal.client.EntryMenu;
import dev.silencebound.maxtech.storage.tool.wheel.RequestWheel;
import dev.silencebound.maxtech.storage.tool.wheel.WheelContent;
import net.minecraft.network.chat.Component;

/**
 * The terminal entry menu's "Add to request wheel" row, shown for items: it asks the server to pin the entry in the
 * wheel's first free slot ({@link RequestWheel#pinNext}), which answers with a message. Client only.
 */
public final class WheelEntryRow {
    /** After the built-in rows. */
    public static final int ORDER = EntryMenu.ORDER_LOCATE + 100;

    private WheelEntryRow() {
    }

    /** Adds the row; called once during client setup. */
    public static void register() {
        EntryMenu.register(new EntryMenu.Row(MaxtechStorage.id("add_to_wheel"), ORDER,
                target -> target.key().key() instanceof ItemKey,
                target -> Component.translatable(WheelContent.ADD_ENTRY_KEY), WheelEntryRow::add));
    }

    private static void add(EntryMenu.Target target) {
        if (target.key().key() instanceof ItemKey item) {
            Platform.get().network().sendToServer(new RequestWheel.AddPin(item));
        }
    }
}
