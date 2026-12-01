package dev.silencebound.maxtech.storage.display;

import com.google.common.collect.ImmutableList;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Which controls of the settings screen apply to a source and a style, so the screen shows only those, and the menu's
 * mode button steps only through the styles the source can draw. Pure logic, shared by the client screen and the
 * server's menu.
 */
public final class DisplayControls {
    /** The groups of the source picker, in order; every source is in exactly one. */
    public enum Group {
        COUNTS("counts", DisplaySourceKind.ITEM_COUNT, DisplaySourceKind.TAG_COUNT, DisplaySourceKind.TOP_ITEMS), RATES(
                "rates", DisplaySourceKind.THROUGHPUT, DisplaySourceKind.PRODUCTION,
                DisplaySourceKind.HISTORY), POWER("power", DisplaySourceKind.POWER_STORED, DisplaySourceKind.POWER_IN,
                        DisplaySourceKind.POWER_OUT), STORAGE("storage", DisplaySourceKind.BYTES_USED,
                                DisplaySourceKind.BYTES_FREE, DisplaySourceKind.STORAGE_KINDS,
                                DisplaySourceKind.ATTACHED, DisplaySourceKind.ATTACHED_ITEMS,
                                DisplaySourceKind.ATTACHED_STATUS), LISTS("lists", DisplaySourceKind.TEXT,
                                        DisplaySourceKind.TASK_BOARD, DisplaySourceKind.ALARMS,
                                        DisplaySourceKind.CRAFTING_STATUS, DisplaySourceKind.CRAFTING_BLOCKERS,
                                        DisplaySourceKind.CRAFTING_STEPS, DisplaySourceKind.CRAFTING_CPUS,
                                        DisplaySourceKind.MATERIAL_LIST, DisplaySourceKind.LOGIC_NOTICES);

        private final String name;
        private final ImmutableList<DisplaySourceKind> sources;

        Group(String name, DisplaySourceKind... sources) {
            this.name = name;
            this.sources = ImmutableList.copyOf(sources);
        }

        public List<DisplaySourceKind> sources() {
            return sources;
        }

        public String translationKey() {
            return "gui." + MaxtechStorage.MOD_ID + ".display.group." + name;
        }
    }

    /** The editor a source has next to its settings. */
    public enum Editor {
        NONE, TEXT, TASKS, LIST
    }

    private static final Map<DisplaySourceKind, List<DisplayMode>> MODES = modesBySource();

    private DisplayControls() {
    }

    private static Map<DisplaySourceKind, List<DisplayMode>> modesBySource() {
        Map<DisplaySourceKind, List<DisplayMode>> table = new EnumMap<>(DisplaySourceKind.class);
        for (DisplaySourceKind source : DisplaySourceKind.values()) {
            List<DisplayMode> modes = new ArrayList<>();
            for (DisplayMode mode : DisplayMode.values()) {
                // The plain value is every source's default style, except the top items, which always draw a list.
                if (mode == DisplayMode.VALUE
                        ? !source.listsTop() && source != DisplaySourceKind.CRAFTING_CPUS
                        : mode.drawnFor(source)) {
                    modes.add(mode);
                }
            }
            table.put(source, List.copyOf(modes));
        }
        return table;
    }

    /** The styles {@code source} can draw, in the mode button's order; never empty. */
    public static List<DisplayMode> modes(DisplaySourceKind source) {
        return MODES.getOrDefault(source, List.of(DisplayMode.VALUE));
    }

    /** Whether the mode button is worth showing: the source has more than one style. */
    public static boolean hasModes(DisplaySourceKind source) {
        return modes(source).size() > 1;
    }

    /** The mode to use after switching to {@code source}: {@code mode} if it applies, else the source's first. */
    public static DisplayMode modeFor(DisplaySourceKind source, DisplayMode mode) {
        List<DisplayMode> modes = modes(source);
        return modes.contains(mode) ? mode : modes.getFirst();
    }

    /** Whether the source counts a stored item or follows the job for one (the item slot). */
    public static boolean usesItem(DisplaySourceKind source) {
        return source == DisplaySourceKind.ITEM_COUNT || source == DisplaySourceKind.TAG_COUNT
                || source == DisplaySourceKind.CRAFTING_BLOCKERS || source == DisplaySourceKind.CRAFTING_STEPS;
    }

    /** Whether the settings draw a time window ({@link DisplaySettings#windowSeconds()}). */
    public static boolean usesWindow(DisplaySettings settings) {
        DisplayMode mode = settings.mode();
        return settings.source() != DisplaySourceKind.HISTORY && mode.drawnFor(settings.source())
                && (mode.isGraph() || mode == DisplayMode.BIG || mode == DisplayMode.SPARK || mode == DisplayMode.ETA);
    }

    /**
     * Whether the settings draw an icon that a tag count can pin to the counted item instead of cycling (every face of
     * a tag count but the ticker).
     */
    public static boolean usesIconPin(DisplaySettings settings) {
        return settings.source() == DisplaySourceKind.TAG_COUNT
                && !(settings.mode() == DisplayMode.TICKER && settings.mode().drawnFor(settings.source()));
    }

    /** Whether the settings are a recorded chart, which has its own window, interval and value. */
    public static boolean isChart(DisplaySettings settings) {
        return settings.source() == DisplaySourceKind.HISTORY;
    }

    /** Whether the settings draw against a target amount. */
    public static boolean usesTarget(DisplaySettings settings) {
        return settings.mode().drawnFor(settings.source()) && settings.mode().usesTarget();
    }

    /** Whether the settings draw a status light, which has thresholds. */
    public static boolean usesLight(DisplaySettings settings) {
        return settings.mode() == DisplayMode.LIGHT && settings.mode().drawnFor(settings.source());
    }

    public static Editor editor(DisplaySourceKind source) {
        return switch (source) {
            case TEXT -> Editor.TEXT;
            case TASK_BOARD -> Editor.TASKS;
            case MATERIAL_LIST -> Editor.LIST;
            default -> Editor.NONE;
        };
    }
}
