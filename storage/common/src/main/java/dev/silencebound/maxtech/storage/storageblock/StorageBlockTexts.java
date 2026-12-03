package dev.silencebound.maxtech.storage.storageblock;

import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** The storage block's lang keys and the lines its item, info and screen share. */
public final class StorageBlockTexts {
    private static final String PREFIX = "tooltip." + MaxtechStorage.MOD_ID + ".storage_block.";
    public static final String BYTES = PREFIX + "bytes";
    public static final String KINDS = PREFIX + "kinds";
    public static final String KEPT = PREFIX + "kept";
    public static final String PRIORITY = PREFIX + "priority";
    public static final String HOLDS = PREFIX + "holds";
    public static final String INACTIVE = PREFIX + "inactive";
    /** The bar's percent, on the screen. */
    public static final String PERCENT = "gui." + MaxtechStorage.MOD_ID + ".storage_block.percent";
    /** An icon's tooltip: the kind's name and its exact amount. */
    public static final String TOP_ENTRY = "gui." + MaxtechStorage.MOD_ID + ".storage_block.top_entry";

    private StorageBlockTexts() {
    }

    /** "1,024 / 4,096 bytes used"; {@code total} 0 shows as "?". */
    public static MutableComponent bytes(long used, long total) {
        return Component.translatable(BYTES, InfoFormat.number(used), total > 0 ? InfoFormat.number(total) : "?");
    }

    /** "12 types". */
    public static MutableComponent kinds(int kinds) {
        return Component.translatable(KINDS, InfoFormat.number(kinds));
    }

    /** "Priority: 5" or "Priority: insert 5, extract 3" for {@code value} from {@code StoragePriority.value()}. */
    public static MutableComponent priority(Component value) {
        return Component.translatable(PRIORITY, value);
    }
}
