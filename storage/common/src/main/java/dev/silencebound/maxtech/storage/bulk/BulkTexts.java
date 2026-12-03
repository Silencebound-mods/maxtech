package dev.silencebound.maxtech.storage.bulk;

import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** The bulk drive's lang keys and the lines its item, info and screen share. */
public final class BulkTexts {
    private static final String PREFIX = "tooltip." + MaxtechStorage.MOD_ID + ".bulk_drive.";
    public static final String HOLDS = PREFIX + "holds";
    public static final String EMPTY = PREFIX + "empty";
    public static final String PRIORITY = PREFIX + "priority";
    public static final String CAPACITY = PREFIX + "capacity";
    public static final String HELP = PREFIX + "help";
    /** The screen's count line when a limit applies: "1,024 of 4,096". */
    public static final String OF_MAX = "gui." + MaxtechStorage.MOD_ID + ".bulk_drive.of_max";
    /** The screen's count line without a limit. */
    public static final String NO_LIMIT = "gui." + MaxtechStorage.MOD_ID + ".bulk_drive.no_limit";
    public static final String NEEDS_RESEARCH = "message." + MaxtechStorage.MOD_ID + ".bulk_drive.needs_research";

    private BulkTexts() {
    }

    /** "Holds 1,234 Cobblestone", or the empty line without contents. */
    public static Component contents(@Nullable BulkContents contents) {
        if (contents == null) {
            return Component.translatable(EMPTY);
        }
        return Component.translatable(HOLDS, InfoFormat.number(contents.count()),
                contents.key().toStack(1).getHoverName());
    }

    /** "Priority: 5" or "Priority: insert 5, extract 3" for {@code value} from {@code StoragePriority.value()}. */
    public static Component priority(Component value) {
        return Component.translatable(PRIORITY, value);
    }
}
