package dev.silencebound.maxtech.storage.crafting.book;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.registry.ModContent;
import java.util.Locale;

/** The Recipe Book tab's texts. */
public final class BookContent {
    public static final String TITLE = key("title");
    public static final String RAIL_LABEL = key("rail");
    public static final String SEARCH = key("search");
    public static final String FILTER_ALL = key("filter.all");
    public static final String FILTER_ENABLED = key("filter.enabled");
    public static final String FILTER_DETECTED = key("filter.detected");
    public static final String FILTER_HINT = key("filter.hint");
    public static final String SORT_NAME = key("sort.name");
    public static final String SORT_WORKER = key("sort.worker");
    public static final String SORT_PRIORITY = key("sort.priority");
    public static final String SORT_HINT = key("sort.hint");
    public static final String COLUMN_OUTPUT = key("column.output");
    public static final String COLUMN_WORKER = key("column.worker");
    public static final String COLUMN_WORKER_ONLY = key("column.worker_only");
    public static final String COLUMN_PRIORITY = key("column.priority");
    public static final String COLUMN_ON = key("column.on");
    public static final String WORKER_HINT = key("worker.hint");
    public static final String WORKER_CLEAR_HINT = key("worker.clear_hint");
    public static final String WORKER_CRAFTER = key("worker.crafter");
    public static final String PRIORITY_HINT = key("priority.hint");
    public static final String TOGGLE_ON = key("toggle.on");
    public static final String TOGGLE_OFF = key("toggle.off");
    public static final String TOGGLE_DETECTED = key("toggle.detected");
    public static final String TOGGLE_ADD = key("toggle.add");
    public static final String GREYED = key("greyed");
    public static final String VIEW_ONLY = key("view_only");
    public static final String COUNT = key("count");
    public static final String LOADING = key("loading");
    public static final String EMPTY = key("empty");
    public static final String BANNER_NO_LIBRARY = key("banner.no_library");
    public static final String BANNER_CONFLICT = key("banner.conflict");
    public static final String BANNER_FULL = key("banner.full");
    public static final String BANNER_OVER = key("banner.over");
    public static final String RESULT_REFUSED = key("result.refused");

    private BookContent() {
    }

    /** The lang key of source {@code source}'s name. */
    public static String source(Recipe.Source source) {
        return key("source." + source.name().toLowerCase(Locale.ROOT));
    }

    /** Called once during mod construction. */
    public static void init() {
        ModContent.CONTENT.translation(TITLE, "Recipe Book");
        ModContent.CONTENT.translation(RAIL_LABEL, "Recipes");
        ModContent.CONTENT.translation(SEARCH, "Search recipes");
        ModContent.CONTENT.translation(FILTER_ALL, "All");
        ModContent.CONTENT.translation(FILTER_ENABLED, "Enabled");
        ModContent.CONTENT.translation(FILTER_DETECTED, "Detected");
        ModContent.CONTENT.translation(FILTER_HINT, "Click: all / enabled / detected");
        ModContent.CONTENT.translation(SORT_NAME, "Name");
        ModContent.CONTENT.translation(SORT_WORKER, "Worker");
        ModContent.CONTENT.translation(SORT_PRIORITY, "Priority");
        ModContent.CONTENT.translation(SORT_HINT, "Sort by name, worker or priority");
        ModContent.CONTENT.translation(COLUMN_OUTPUT, "Output");
        ModContent.CONTENT.translation(COLUMN_WORKER, "Worker");
        ModContent.CONTENT.translation(COLUMN_WORKER_ONLY, "Only: %s");
        ModContent.CONTENT.translation(COLUMN_PRIORITY, "Prio");
        ModContent.CONTENT.translation(COLUMN_ON, "On");
        ModContent.CONTENT.translation(WORKER_HINT, "Click: show only this worker's recipes");
        ModContent.CONTENT.translation(WORKER_CLEAR_HINT, "Click: show every worker again");
        ModContent.CONTENT.translation(WORKER_CRAFTER, "Crafter");
        ModContent.CONTENT.translation(PRIORITY_HINT,
                "Click to change (-999 to 999). Among recipes for the same item, the highest priority with all its"
                        + " inputs is used");
        ModContent.CONTENT.translation(TOGGLE_ON, "Enabled");
        ModContent.CONTENT.translation(TOGGLE_OFF, "Disabled: the planner leaves it out");
        ModContent.CONTENT.translation(TOGGLE_DETECTED, "Detected, not enabled");
        ModContent.CONTENT.translation(TOGGLE_ADD, "Click to add it to the book");
        ModContent.CONTENT.translation(GREYED, "Greyed: detected, not in the book");
        ModContent.CONTENT.translation(VIEW_ONLY, "View only: changes need craft access");
        ModContent.CONTENT.translation(COUNT, "%s / %s recipes");
        ModContent.CONTENT.translation(LOADING, "Loading...");
        ModContent.CONTENT.translation(EMPTY, "No recipes");
        ModContent.CONTENT.translation(BANNER_NO_LIBRARY, "No working Recipe Library on this network");
        ModContent.CONTENT.translation(BANNER_CONFLICT, "Two library cores share shelves: the book does not work");
        ModContent.CONTENT.translation(BANNER_FULL, "The Recipe Book is full: add recipe memory to a shelf");
        ModContent.CONTENT.translation(BANNER_OVER, "Over capacity: memory was taken out, nothing new fits");
        ModContent.CONTENT.translation(RESULT_REFUSED, "That recipe cannot be enabled");
        ModContent.CONTENT.translation(source(Recipe.Source.MANUAL), "Manual");
        ModContent.CONTENT.translation(source(Recipe.Source.DETECTED), "Detected");
        ModContent.CONTENT.translation(source(Recipe.Source.RECORDED), "Recorded");
    }

    private static String key(String name) {
        return "gui." + MaxtechStorage.MOD_ID + ".recipe_book." + name;
    }
}
