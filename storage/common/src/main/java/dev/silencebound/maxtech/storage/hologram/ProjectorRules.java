package dev.silencebound.maxtech.storage.hologram;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.network.StorageTask;
import dev.silencebound.maxtech.storage.network.StorageTransfer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/**
 * What logic rules change on a group lead's projection (owner 2026-12-04, hologram logic nodes): whether the panel is
 * shown, which page it shows, its tone, the shown page's text, the highlighted item and the chart's values. Rules
 * change content only, never the panel's size or place. At most {@code holograms.logicUpdatesPerSecond} changes reach
 * the panel per second: a change inside that gap waits, the newest of each kind wins, and one run of this task on the
 * network's scheduler shows them all when the gap is over; nothing runs while nothing waits. Page and text go through
 * the group's display settings ({@link HologramProjectorBlockEntity#applyPages}), the rest is {@link Content}, saved
 * with the lead and sent to clients in its update tag. Server thread; the client keeps only {@link #content()}.
 */
public final class ProjectorRules implements StorageTask {
    /** Tones a rule sets: the projector's own colour, teal, amber, red. */
    public static final int TONE_OWN = 0;
    public static final int TONE_TEAL = 1;
    public static final int TONE_AMBER = 2;
    public static final int TONE_RED = 3;
    /** The hologram cyan the teal tone shows (the first display accent). */
    public static final int TEAL = 0x3CD6F0;
    /** Most chart values a rule sets: as many columns as Lib's hologram chart draws. */
    public static final int MAX_BARS = 16;

    private final HologramProjectorBlockEntity projector;
    private Content content = Content.NONE;
    /** What the panel shows once the gap is over; null while no change of it waits. */
    private @Nullable Content pendingContent;
    /** The page waiting to be shown; -1 for none. */
    private int pendingPage = -1;
    /** The text waiting to be shown on the shown page; null for none. */
    private @Nullable String pendingText;
    private long lastApplied = Long.MIN_VALUE;
    private long applied;
    private long taskRuns;

    ProjectorRules(HologramProjectorBlockEntity projector) {
        this.projector = projector;
    }

    /**
     * Rule content of a panel: hidden, a tone ({@code TONE_*}), the highlighted item (empty: what the screen shows),
     * and up to {@link #MAX_BARS} chart values (empty: the screen's own). Immutable.
     */
    public record Content(boolean hidden, int tone, Optional<Item> item, List<Long> bars) {
        public static final Content NONE = new Content(false, TONE_OWN, Optional.empty(), List.of());
        public static final Codec<Content> CODEC = RecordCodecBuilder.create(instance -> instance
                .group(Codec.BOOL.optionalFieldOf("hidden", false).forGetter(Content::hidden),
                        Codec.INT.optionalFieldOf("tone", TONE_OWN).forGetter(Content::tone),
                        BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("item").forGetter(Content::item),
                        Codec.LONG.listOf().optionalFieldOf("bars", List.of()).forGetter(Content::bars))
                .apply(instance, Content::new));

        public Content {
            tone = Math.clamp(tone, TONE_OWN, TONE_RED);
            List<Long> kept = new ArrayList<>(Math.min(bars.size(), MAX_BARS));
            for (int i = 0; i < bars.size() && i < MAX_BARS; i++) {
                kept.add(Math.max(0L, bars.get(i)));
            }
            bars = List.copyOf(kept);
        }

        Content withHidden(boolean value) {
            return new Content(value, tone, item, bars);
        }

        Content withTone(int value) {
            return new Content(hidden, value, item, bars);
        }

        Content withItem(@Nullable Item value) {
            return new Content(hidden, tone, Optional.ofNullable(value), bars);
        }

        Content withBars(List<Long> value) {
            return new Content(hidden, tone, item, value);
        }
    }

    /** What the panel shows now; on the client, as the last update tag said. */
    public Content content() {
        return content;
    }

    /** Whether a rule hid the panel. */
    public boolean hidden() {
        return content.hidden;
    }

    /** Changes applied to the panel since the block entity loaded; for tests. */
    public long applied() {
        return applied;
    }

    /** Runs of this task on the network's scheduler since the block entity loaded; for tests. */
    public long taskRuns() {
        return taskRuns;
    }

    /** Whether a change waits for the gap to pass; for tests. */
    public boolean waiting() {
        return pendingContent != null || pendingPage >= 0 || pendingText != null;
    }

    /** Shows the panel or hides it. */
    public void show(boolean shown) {
        offer(target().withHidden(!shown));
    }

    /** Sets the tone ({@code TONE_*}). */
    public void tone(int tone) {
        offer(target().withTone(tone));
    }

    /** Highlights {@code item} in the spinning item style; null shows the screen's own item again. */
    public void item(@Nullable Item item) {
        offer(target().withItem(item));
    }

    /** Sets the chart's values to the first {@code count} of {@code values}; none shows the screen's own again. */
    public void chart(long[] values, int count) {
        int n = Math.clamp(count, 0, Math.min(values.length, MAX_BARS));
        List<Long> bars = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            bars.add(values[i]);
        }
        offer(target().withBars(bars));
    }

    /** Shows page {@code page} (0-based), clamped to the group's pages. */
    public void page(int page) {
        ProjectorPages pages = projector.pages();
        int target = Math.clamp(page, 0, pages.count() - 1);
        int current = pendingPage >= 0 ? pendingPage : pages.page();
        if (target == current) {
            return;
        }
        pendingPage = target == pages.page() ? -1 : target;
        request();
    }

    /** Shows {@code markup} as the text of the shown page, as Write to display does. */
    public void text(String markup) {
        if (pendingText == null && pendingPage < 0 && shows(projector.pages().shown(), markup)) {
            return;
        }
        if (markup.equals(pendingText)) {
            return;
        }
        pendingText = markup;
        request();
    }

    private static boolean shows(DisplaySettings settings, String markup) {
        return settings.equals(settings.withSource(DisplaySourceKind.TEXT).withText(markup));
    }

    /** What the panel will show once the waiting changes are applied. */
    private Content target() {
        Content pending = pendingContent;
        return pending != null ? pending : content;
    }

    private void offer(Content next) {
        if (next.equals(target())) {
            return;
        }
        pendingContent = next.equals(content) ? null : next;
        if (waiting()) {
            request();
        }
    }

    /** Applies the waiting changes now when the gap allows it, else wakes this task to apply them then. */
    private void request() {
        long now = projector.getLevel() == null ? 0 : projector.getLevel().getGameTime();
        if (now >= due()) {
            flush(now);
        } else {
            projector.wake(this);
        }
    }

    /** The first game time the next change may be applied. */
    private long due() {
        return lastApplied == Long.MIN_VALUE ? Long.MIN_VALUE : lastApplied + gap();
    }

    /** Ticks between two applied changes. */
    static int gap() {
        int perSecond = Math.max(1, StorageServerConfig.HOLOGRAM_LOGIC_UPDATES_PER_SECOND.getAsInt());
        return (20 + perSecond - 1) / perSecond;
    }

    private void flush(long now) {
        if (!waiting()) {
            return;
        }
        lastApplied = now;
        applied++;
        Content next = pendingContent;
        int page = pendingPage;
        String text = pendingText;
        pendingContent = null;
        pendingPage = -1;
        pendingText = null;
        if (page >= 0) {
            projector.applyPages(projector.pages().withPage(page));
        }
        if (text != null) {
            projector.showText(text);
        }
        if (next != null && !next.equals(content)) {
            content = next;
            projector.rulesChanged();
        }
    }

    @Override
    public int run(StorageTransfer transfer, long gameTime) {
        taskRuns++;
        if (!waiting()) {
            return WAIT;
        }
        long due = due();
        if (gameTime >= due) {
            flush(gameTime);
            return WAIT;
        }
        return (int) Math.min(Integer.MAX_VALUE, due - gameTime);
    }

    /** What to save: the content with the waiting change in it, so a save in the gap keeps the newest. */
    Content saved() {
        return target();
    }

    /** Takes saved or synced content. */
    void load(Content loaded) {
        content = loaded;
        pendingContent = null;
    }
}
