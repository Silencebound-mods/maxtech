package dev.silencebound.maxtech.storage.display;

import dev.silencebound.maxtech.storage.display.alarm.AlarmFeed;
import dev.silencebound.maxtech.storage.display.crafting.CraftingDetail;
import dev.silencebound.maxtech.storage.display.crafting.CraftingDetailFeed;
import dev.silencebound.maxtech.storage.display.crafting.CpuFeed;
import dev.silencebound.maxtech.storage.display.crafting.CraftingFeed;
import dev.silencebound.maxtech.storage.display.material.MaterialFeed;
import dev.silencebound.maxtech.storage.display.production.ProductionFeed;
import dev.silencebound.maxtech.storage.display.task.TaskFeed;
import org.jspecify.annotations.Nullable;

/** Makes the {@link RowFeed} of a list screen's source; the one place a list source is added. Server thread. */
public final class RowFeeds {
    private RowFeeds() {
    }

    /** A new feed for a screen showing {@code source}, or null when the source is no list. */
    static @Nullable RowFeed create(DisplaySourceKind source, RowFeed.Screen screen) {
        return switch (source) {
            case TASK_BOARD -> new TaskFeed(screen);
            case ALARMS -> new AlarmFeed(screen);
            case MATERIAL_LIST -> new MaterialFeed(screen);
            case PRODUCTION -> new ProductionFeed(screen);
            case CRAFTING_STATUS -> new CraftingFeed(screen);
            case CRAFTING_BLOCKERS -> new CraftingDetailFeed(screen, CraftingDetail.View.BLOCKERS,
                    screen.host().settings().item().orElse(null));
            case CRAFTING_STEPS ->
                new CraftingDetailFeed(screen, CraftingDetail.View.STEPS, screen.host().settings().item().orElse(null));
            case CRAFTING_CPUS -> new CpuFeed(screen, screen.host().settings().mode() == DisplayMode.CPU_LIST);
            default -> null;
        };
    }
}
