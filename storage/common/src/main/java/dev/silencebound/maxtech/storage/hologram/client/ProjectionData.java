package dev.silencebound.maxtech.storage.hologram.client;

import dev.silencebound.maxtech.lib.api.client.hologram.HologramChart;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.top.TopItems;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/**
 * What a spinning render and a 3D chart show of a display's content, read from what the client already has for the
 * screen ({@link DisplayView}), so they need nothing from the server a display does not get. Spinning render: the
 * counted item, else the first of the top items, the held items or the list's rows, with the screen's value or that top
 * item's count. Chart: the top items' counts against the largest, else the newest points of the value's window against
 * its maximum (or the window's peak). Client render thread; nothing allocates.
 */
public final class ProjectionData {
    /** Most points of a value's window the chart shows, the newest. */
    static final int WINDOW_BARS = 12;

    private ProjectionData() {
    }

    /** The item a spinning render shows, or null when the screen shows none. */
    public static @Nullable Item item(DisplaySettings settings, DisplayView view) {
        Optional<StoredKey<?>> counted = settings.item();
        if (counted.isPresent() && counted.get().key() instanceof ItemKey key) {
            return key.item();
        }
        List<TopItems.Entry> top = view.top().entries();
        if (!top.isEmpty()) {
            return top.getFirst().item();
        }
        List<Item> held = view.held();
        if (!held.isEmpty()) {
            return held.getFirst();
        }
        return view.rows().rows().isEmpty() ? null : view.rows().rows().getFirst().icon().orElse(null);
    }

    /** The value under a spinning render: the screen's value, or the first top item's count for a top list. */
    public static long itemValue(DisplaySettings settings, DisplayView view) {
        List<TopItems.Entry> top = view.top().entries();
        return settings.item().isEmpty() && !top.isEmpty() ? top.getFirst().count() : view.value();
    }

    /** Sets {@code chart}'s columns from a rule's values, against the largest of them. */
    public static void chart(List<Long> bars, HologramChart chart) {
        int count = Math.min(bars.size(), HologramChart.MAX_BARS);
        long largest = 1;
        for (int i = 0; i < count; i++) {
            largest = Math.max(largest, bars.get(i));
        }
        chart.count(count);
        for (int i = 0; i < count; i++) {
            chart.set(i, (float) ((double) bars.get(i) / largest));
        }
    }

    /** Sets {@code chart}'s columns from the screen's top items or its value's window. */
    public static void chart(DisplayView view, HologramChart chart) {
        List<TopItems.Entry> top = view.top().entries();
        if (!top.isEmpty()) {
            int count = Math.min(top.size(), HologramChart.MAX_BARS);
            long largest = 1;
            for (int i = 0; i < count; i++) {
                largest = Math.max(largest, top.get(i).count());
            }
            chart.count(count);
            for (int i = 0; i < count; i++) {
                chart.set(i, (float) ((double) top.get(i).count() / largest));
            }
            return;
        }
        int samples = view.samples();
        int count = Math.min(samples, WINDOW_BARS);
        long scale = Math.max(1, view.max() > 0 ? view.max() : view.peak());
        chart.count(count);
        for (int i = 0; i < count; i++) {
            chart.set(i, (float) ((double) view.sampleAt(samples - count + i) / scale));
        }
    }
}
