package dev.silencebound.maxtech.lib.api.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * A side tab a {@link MenuDefinition} declares: its place in the column ({@link #order()}, lower first, ties in
 * declaration order), icon, title and what it holds. The definition's screen draws its tabs in one column on the
 * panel's right edge (owner decision 2026-12-08) and shows only the tabs {@link #present} now, with no gap for a
 * missing one. A tab of {@link Rows} is the machine settings layout C: section headers and one-line rows with the label
 * on the left and a compact cycle button on the right, each row bound to a {@link CycleAction}. The server takes a
 * row's click only while the row's tab shows and the row is enabled; the setter still validates the value itself. The
 * ready-made tabs ({@code redstoneTab}, {@code upgradesTab}, {@code sidesTab}, {@code guideTab}, {@code labelTab} on
 * {@link MenuDefinition.Builder}) are tabs of the other contents.
 * <p>
 * Immutable; any thread. Predicates run on the client thread with the menu's mirrored values every tick or frame, so
 * they must be cheap and must not allocate.
 */
@ApiStatus.Experimental
public final class MenuTab {
    private final int order;
    private final TabIcon icon;
    private final String titleKey;
    private final Content content;
    private final @Nullable Predicate<MenuValueView> changed;

    MenuTab(int order, TabIcon icon, String titleKey, Content content, @Nullable Predicate<MenuValueView> changed) {
        this.order = order;
        this.icon = Objects.requireNonNull(icon, "icon");
        this.titleKey = Objects.requireNonNull(titleKey, "titleKey");
        this.content = Objects.requireNonNull(content, "content");
        this.changed = changed;
    }

    /** The tab's place in the column: lower first. */
    public int order() {
        return order;
    }

    /** The tab's icon. */
    public TabIcon icon() {
        return icon;
    }

    /** The lang key of the tab's tooltip and flyout title. */
    public String titleKey() {
        return titleKey;
    }

    /** What the tab holds. */
    public Content content() {
        return content;
    }

    /**
     * Whether the tab's settings differ from their defaults in {@code values}, which puts the accent dot on the tab;
     * false for a tab that declares no such test.
     */
    public boolean changed(MenuValueView values) {
        Predicate<MenuValueView> test = changed;
        return test != null && test.test(values);
    }

    /**
     * Whether the tab shows now: a tab of rows with at least one row, an upgrades tab with slots, a guide tab whose
     * page {@code pageExists} (guide id, page id) and every other tab. Pure; any thread.
     */
    public boolean present(BiPredicate<ResourceLocation, ResourceLocation> pageExists) {
        return switch (content) {
            case Rows rows -> rows.hasSetting();
            case Upgrades upgrades -> upgrades.slots().size() > 0;
            case Guide guide -> pageExists.test(guide.guide(), guide.page());
            case Sides sides -> true;
            case Label label -> true;
        };
    }

    /** What a tab holds. */
    public sealed interface Content permits Rows, Upgrades, Sides, Guide, Label {
    }

    /**
     * Rows of settings, top to bottom.
     *
     * @param rows
     *            the rows in order
     */
    public record Rows(List<Row> rows) implements Content {
        /** Whether a row other than a header is among them. */
        public boolean hasSetting() {
            for (Row row : rows) {
                if (row instanceof Setting) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * The upgrade card slots, shown in the flyout ({@code UpgradesFlyout}); not placed in the layout.
     *
     * @param slots
     *            the slot group the menu places in the flyout
     */
    public record Upgrades(MenuSlots slots) implements Content {
    }

    /**
     * The side config of a port.
     *
     * @param faces
     *            the faces node the flyout shows
     */
    public record Sides(Layout.Faces faces) implements Content {
    }

    /**
     * A button that opens a GuideME page; no flyout.
     *
     * @param guide
     *            the guide's id
     * @param page
     *            the page's id in the guide ({@code namespace:path/to/page.md})
     */
    public record Guide(ResourceLocation guide, ResourceLocation page) implements Content {
    }

    /**
     * The host's custom name, edited in Lib's label flyout.
     *
     * @param value
     *            the synced label
     */
    public record Label(LabelValue value) implements Content {
    }

    /** One row of a {@link Rows} tab. */
    public sealed interface Row permits Header, Setting {
    }

    /**
     * A section title in the accent colour.
     *
     * @param key
     *            the title's lang key
     */
    public record Header(String key) implements Row {
    }

    /**
     * A label on the left and a compact cycle button on the right: a left click asks the server for the action's next
     * choice, a right click for the previous one. The tooltip is the label with the current choice, then the row's hint
     * ({@code labelKey + ".hint"}, when the language has it), then the choice's hint (when it has that).
     *
     * @param labelKey
     *            the label's lang key
     * @param action
     *            the action the button asks for
     * @param enabled
     *            whether the row can be used now (a disabled row is greyed out), null for always
     */
    public record Setting(String labelKey, CycleAction<?> action,
            @Nullable Predicate<MenuValueView> enabled) implements Row {
        /** Whether the row can be used with {@code values}. */
        public boolean enabledIn(MenuValueView values) {
            Predicate<MenuValueView> test = enabled;
            return test == null || test.test(values);
        }
    }

    /**
     * Collects a tab of rows inside {@link MenuDefinition.Builder#tab}; usable only inside that call. Not thread-safe.
     */
    public static final class RowsBuilder {
        private final List<Row> rows = new ArrayList<>();
        private @Nullable Predicate<MenuValueView> changed;

        RowsBuilder() {
        }

        /** Adds a section title. */
        public RowsBuilder header(String key) {
            rows.add(new Header(Objects.requireNonNull(key, "key")));
            return this;
        }

        /** Adds a row of {@code action} that can always be used; see {@link Setting}. */
        public RowsBuilder row(String labelKey, CycleAction<?> action) {
            return row(labelKey, action, null);
        }

        /**
         * Adds a row of {@code action} that is greyed out while {@code enabled} is false (a setting that does nothing
         * while another is off). The server tests {@code enabled} with the host's current values too and refuses the
         * click while it is false, unless another usable row or a layout button holds the same action.
         */
        public RowsBuilder row(String labelKey, CycleAction<?> action, @Nullable Predicate<MenuValueView> enabled) {
            rows.add(new Setting(Objects.requireNonNull(labelKey, "labelKey"), Objects.requireNonNull(action, "action"),
                    enabled));
            return this;
        }

        /** Puts the accent dot on the tab while {@code test} is true (its settings differ from the defaults). */
        public RowsBuilder changedWhen(Predicate<MenuValueView> test) {
            changed = Objects.requireNonNull(test, "test");
            return this;
        }

        List<Row> rows() {
            return List.copyOf(rows);
        }

        @Nullable
        Predicate<MenuValueView> changed() {
            return changed;
        }
    }
}
