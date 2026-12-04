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
    public static final String SELECT_HINT = key("select.hint");
    public static final String SELECT_ALL_HINT = key("select.all_hint");
    public static final String SELECTED = key("select.count");
    public static final String TOGGLE_ON = key("toggle.on");
    public static final String TOGGLE_OFF = key("toggle.off");
    public static final String TOGGLE_DETECTED = key("toggle.detected");
    public static final String TOGGLE_ADD = key("toggle.add");
    public static final String GREYED = key("greyed");
    public static final String VIEW_ONLY = key("view_only");
    public static final String COUNT = key("count");
    public static final String LOADING = key("loading");
    /** Chat line when a recipe viewer's recipe had more outputs than a recipe holds. */
    public static final String OUTPUTS_CUT = key("outputs_cut");
    public static final String EMPTY = key("empty");
    public static final String BANNER_NO_LIBRARY = key("banner.no_library");
    public static final String BANNER_CONFLICT = key("banner.conflict");
    public static final String BANNER_FULL = key("banner.full");
    public static final String BANNER_OVER = key("banner.over");
    public static final String RESULT_REFUSED = key("result.refused");

    public static final String NEW = key("new");
    public static final String NEW_HINT = key("new.hint");
    public static final String OPEN_HINT = key("open.hint");
    public static final String EDITOR_TITLE = key("editor.title");
    public static final String MODE_CRAFTING = key("editor.mode.crafting");
    public static final String MODE_PROCESSING = key("editor.mode.processing");
    public static final String MODE_SMITHING = key("editor.mode.smithing");
    public static final String MODE_STONECUTTING = key("editor.mode.stonecutting");
    public static final String CLEAR = key("editor.clear");
    public static final String CLEAR_HINT = key("editor.clear.hint");
    public static final String ITEMS_ON = key("editor.items.on");
    public static final String ITEMS_OFF = key("editor.items.off");
    public static final String ITEMS_HINT = key("editor.items.hint");
    public static final String FLUIDS_ON = key("editor.fluids.on");
    public static final String FLUIDS_OFF = key("editor.fluids.off");
    public static final String FLUIDS_HINT = key("editor.fluids.hint");
    public static final String SAVE = key("editor.save");
    public static final String SAVE_HINT = key("editor.save.hint");
    public static final String SAVE_EDIT_HINT = key("editor.save.edit_hint");
    public static final String RECORD = key("editor.record");
    public static final String RECORD_HINT = key("editor.record.hint");
    public static final String RECORD_NONE = key("editor.record.none");
    public static final String RECORD_RUNNING = key("editor.record.running");
    public static final String RECORD_KEPT = key("editor.record.kept");
    public static final String DELETE = key("editor.delete");
    public static final String DELETE_CONFIRM = key("editor.delete.confirm");
    public static final String DELETE_HINT = key("editor.delete.hint");
    public static final String COPY = key("editor.copy");
    public static final String COPY_HINT = key("editor.copy.hint");
    public static final String CLOSE = key("editor.close");
    public static final String CLOSE_HINT = key("editor.close.hint");
    public static final String SLOT = key("editor.slot");
    public static final String OUTPUT_SLOT = key("editor.output");
    public static final String OVERRIDE_DEFAULT = key("editor.override.default");
    public static final String OVERRIDE_PIN = key("editor.override.pin");
    public static final String OVERRIDE_TAG = key("editor.override.tag");
    public static final String OVERRIDE_NO_TAG = key("editor.override.no_tag");
    public static final String PINNED = key("editor.pinned");
    public static final String OPEN_TAG = key("editor.open_tag");
    public static final String TAG_INPUT = key("editor.tag_input");
    public static final String AMOUNT = key("editor.amount");
    public static final String CHANCE = key("editor.chance");
    public static final String CHANCE_TOOLTIP = key("editor.chance.tooltip");
    public static final String WORKER = key("editor.worker");
    public static final String WORKER_PICK = key("editor.worker.pick");
    public static final String WORKER_PICK_HINT = key("editor.worker.hint");
    public static final String WORKER_TYPE_LABEL = key("editor.worker.type_label");
    public static final String WORKER_RECIPE_TYPE = key("editor.worker.recipe_type");
    public static final String PRIORITY = key("editor.priority");
    public static final String SLOTS_HINT = key("editor.slots.hint");
    public static final String FILL_HINT = key("editor.slots.fill");
    public static final String NO_WORKER = key("editor.no_worker");
    public static final String READ_ONLY = key("editor.read_only");
    public static final String LOADING_RECIPE = key("editor.loading");
    public static final String SEARCH_NETWORK = key("editor.search");
    public static final String SEARCH_HELP = key("search.help");
    public static final String MACHINES_YOURS = key("machines.yours");
    public static final String MACHINES_ALL = key("machines.all");
    public static final String MACHINES_HINT = key("machines.hint");
    public static final String LAYOUT_GROUPED = key("layout.grouped");
    public static final String LAYOUT_FLAT = key("layout.flat");
    public static final String LAYOUT_HINT = key("layout.hint");
    public static final String COLUMN_MACHINES = key("column.machines");
    public static final String STRIP_HINT = key("strip.hint");
    public static final String PREFERRED = key("preferred");
    public static final String TIP_IN = key("tip.in");
    public static final String TIP_OUT = key("tip.out");
    public static final String PREFS_OPEN = key("prefs.open");
    public static final String PREFS_OPEN_HINT = key("prefs.open.hint");
    public static final String PREFS_TITLE = key("prefs.title");
    public static final String PREFS_RESET = key("prefs.reset");
    public static final String PREFS_RESET_HINT = key("prefs.reset.hint");
    public static final String PREFS_BACK = key("prefs.back");
    public static final String PREFS_CATEGORY_MOD = key("prefs.category_mod");
    public static final String PREFS_NONE = key("prefs.none");
    public static final String PREFS_HINT = key("prefs.hint");
    public static final String PREFS_EMPTY = key("prefs.empty");
    public static final String PREFS_UP_HINT = key("prefs.up");
    public static final String PREFS_DOWN_HINT = key("prefs.down");
    public static final String PREFS_REMOVE_HINT = key("prefs.remove");
    public static final String PREFS_ADD_HINT = key("prefs.add");
    public static final String PICK_START = key("pick.start");
    public static final String PICK_UNDO = key("pick.undo");
    public static final String PICK_UNDO_HINT = key("pick.undo.hint");
    public static final String PICK_ADDED = key("pick.added");
    public static final String PICK_NONE = key("pick.none");
    public static final String PICK_CANNOT = key("pick.cannot");
    public static final String PICK_AUTO = key("pick.auto");
    public static final String PICK_CHOOSE = key("pick.choose");
    public static final String ENTRY_FIND = key("pick.entry");

    private BookContent() {
    }

    /** The lang key of source {@code source}'s name. */
    public static String source(Recipe.Source source) {
        return key("source." + source.name().toLowerCase(Locale.ROOT));
    }

    /** The lang key of a draft problem, Save's tooltip. */
    public static String problem(RecipeDraft.Problem problem) {
        return key("editor.problem." + problem.name().toLowerCase(Locale.ROOT));
    }

    /** The lang key of what a save or delete did. */
    public static String result(EditorPayloads.Result result) {
        return key("editor.result." + result.name().toLowerCase(Locale.ROOT));
    }

    /** Called once during mod construction. */
    public static void init() {
        EditorPayloads.init();
        PreferencePayloads.init();
        RecipeFinder.init();
        RecipeSelection.init();
        ModContent.CONTENT.translation(SELECT_HINT, "Select to copy onto recipe data at the library core");
        ModContent.CONTENT.translation(SELECT_ALL_HINT,
                "Select all shown manual and recorded recipes; click again to clear them");
        ModContent.CONTENT.translation(SELECTED, "%s selected: copy them at the library core");
        ModContent.CONTENT.translation(TITLE, "Recipe Book");
        ModContent.CONTENT.translation(OUTPUTS_CUT, "Only the first 6 outputs were taken: a recipe holds 6");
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
        ModContent.CONTENT.translation(NEW, "+ New");
        ModContent.CONTENT.translation(NEW_HINT, "Open an empty recipe editor");
        ModContent.CONTENT.translation(OPEN_HINT, "Click: open in the editor");
        ModContent.CONTENT.translation(EDITOR_TITLE, "Recipe Editor");
        ModContent.CONTENT.translation(MODE_CRAFTING, "Crafting table");
        ModContent.CONTENT.translation(MODE_PROCESSING, "Processing (machines)");
        ModContent.CONTENT.translation(MODE_SMITHING, "Smithing table");
        ModContent.CONTENT.translation(MODE_STONECUTTING, "Stonecutter");
        ModContent.CONTENT.translation(CLEAR, "Clear");
        ModContent.CONTENT.translation(CLEAR_HINT, "Empty the inputs and outputs");
        ModContent.CONTENT.translation(ITEMS_ON, "Item substitutes: on");
        ModContent.CONTENT.translation(ITEMS_OFF, "Item substitutes: off");
        ModContent.CONTENT.translation(ITEMS_HINT, "Tag inputs take any item of their tag");
        ModContent.CONTENT.translation(FLUIDS_ON, "Fluid substitutes: on");
        ModContent.CONTENT.translation(FLUIDS_OFF, "Fluid substitutes: off");
        ModContent.CONTENT.translation(FLUIDS_HINT, "Fluid tag inputs take any fluid of their tag");
        ModContent.CONTENT.translation(SAVE, "Save");
        ModContent.CONTENT.translation(SAVE_HINT, "Adds the recipe to the Recipe Book");
        ModContent.CONTENT.translation(SAVE_EDIT_HINT, "Saves the changes to the Recipe Book");
        ModContent.CONTENT.translation(RECORD, "Record");
        ModContent.CONTENT.translation(RECORD_HINT,
                "Record once: run one craft by hand through an interface; its inputs and outputs fill this editor");
        ModContent.CONTENT.translation(RECORD_NONE,
                "Start one with Record once on an interface, or use a Recipe Recorder on it");
        ModContent.CONTENT.translation(RECORD_RUNNING, "Recording now: click to stop it and load what it saw");
        ModContent.CONTENT.translation(RECORD_KEPT, "Click to load your last recording");
        ModContent.CONTENT.translation(DELETE, "Delete");
        ModContent.CONTENT.translation(DELETE_CONFIRM, "Confirm?");
        ModContent.CONTENT.translation(DELETE_HINT, "Removes this recipe from the book; click again to confirm");
        ModContent.CONTENT.translation(COPY, "Copy to manual");
        ModContent.CONTENT.translation(COPY_HINT,
                "Detected recipes are not edited: copy this one into a new manual recipe");
        ModContent.CONTENT.translation(CLOSE, "Close");
        ModContent.CONTENT.translation(CLOSE_HINT, "Back to the recipe list; unsaved changes are lost");
        ModContent.CONTENT.translation(SLOT, "Input %s");
        ModContent.CONTENT.translation(OUTPUT_SLOT, "Output %s");
        ModContent.CONTENT.translation(OVERRIDE_DEFAULT, "Recipe default");
        ModContent.CONTENT.translation(OVERRIDE_PIN, "Pin exact item");
        ModContent.CONTENT.translation(OVERRIDE_TAG, "Open to its tag");
        ModContent.CONTENT.translation(OVERRIDE_NO_TAG, "Open to its tag: the item has none");
        ModContent.CONTENT.translation(PINNED, "Pinned: only this exact item");
        ModContent.CONTENT.translation(OPEN_TAG, "Open: any of %s");
        ModContent.CONTENT.translation(TAG_INPUT, "Tag: %s");
        ModContent.CONTENT.translation(AMOUNT, "Amount");
        ModContent.CONTENT.translation(CHANCE, "Chance %");
        ModContent.CONTENT.translation(CHANCE_TOOLTIP, "%s%% chance");
        ModContent.CONTENT.translation(WORKER, "Worker");
        ModContent.CONTENT.translation(WORKER_PICK, "Pick a worker");
        ModContent.CONTENT.translation(WORKER_PICK_HINT,
                "Click: pick a worker or group of this network, or type a group label");
        ModContent.CONTENT.translation(WORKER_TYPE_LABEL, "Type a label...");
        ModContent.CONTENT.translation(WORKER_RECIPE_TYPE, "Machines for %s");
        ModContent.CONTENT.translation(PRIORITY, "Prio");
        ModContent.CONTENT.translation(FILL_HINT, "Click an item to put it in slot %s");
        ModContent.CONTENT.translation(SLOTS_HINT,
                "Click a slot, then an item below or in JEI. Shift-click clears, right-click for options");
        ModContent.CONTENT.translation(NO_WORKER, "No worker on this network runs this recipe");
        ModContent.CONTENT.translation(READ_ONLY, "Detected recipe: read only");
        ModContent.CONTENT.translation(LOADING_RECIPE, "Loading recipe...");
        ModContent.CONTENT.translation(SEARCH_NETWORK, "Search the network");
        ModContent.CONTENT.translation(SEARCH_HELP,
                "Search tags, all must match:\n@name  mod or machine\n#tag  tag of an output or input\n>item  output (out:)\n<item  input (in:)\n>#tag <#tag  tag of an output, of an input\nmachine:name  machine only\n\"two words\"  one term");
        ModContent.CONTENT.translation(MACHINES_YOURS, "Your machines");
        ModContent.CONTENT.translation(MACHINES_ALL, "All machines");
        ModContent.CONTENT.translation(MACHINES_HINT,
                "Your machines: what your interfaces face and the book's recipes. All machines: every machine the game knows");
        ModContent.CONTENT.translation(LAYOUT_GROUPED, "By output");
        ModContent.CONTENT.translation(LAYOUT_FLAT, "Every recipe");
        ModContent.CONTENT.translation(LAYOUT_HINT,
                "By output: one row per item with its machines; identical recipes from several mods are one");
        ModContent.CONTENT.translation(COLUMN_MACHINES, "Machines");
        ModContent.CONTENT.translation(STRIP_HINT, "Click to show this way in the row");
        ModContent.CONTENT.translation(PREFERRED, "Preferred machine #%s");
        ModContent.CONTENT.translation(TIP_IN, "In:");
        ModContent.CONTENT.translation(TIP_OUT, "Out:");
        ModContent.CONTENT.translation(PREFS_OPEN, "Preferred");
        ModContent.CONTENT.translation(PREFS_OPEN_HINT, "Which machines the book picks first, per category");
        ModContent.CONTENT.translation(PREFS_TITLE, "Preferred machines");
        ModContent.CONTENT.translation(PREFS_RESET, "Default");
        ModContent.CONTENT.translation(PREFS_RESET_HINT, "Go back to the list the book starts with");
        ModContent.CONTENT.translation(PREFS_BACK, "Book");
        ModContent.CONTENT.translation(PREFS_CATEGORY_MOD, "%s (%s)");
        ModContent.CONTENT.translation(PREFS_NONE, "No machines on the network yet");
        ModContent.CONTENT.translation(PREFS_HINT, "Best first; the book picks new recipes by this order");
        ModContent.CONTENT.translation(PREFS_EMPTY, "No machines in this category");
        ModContent.CONTENT.translation(PREFS_UP_HINT, "Move up");
        ModContent.CONTENT.translation(PREFS_DOWN_HINT, "Move down");
        ModContent.CONTENT.translation(PREFS_REMOVE_HINT, "Take out of the list");
        ModContent.CONTENT.translation(PREFS_ADD_HINT, "Add at the end of the list");
        ModContent.CONTENT.translation(PICK_START, "Add and start");
        ModContent.CONTENT.translation(PICK_UNDO, "Undo");
        ModContent.CONTENT.translation(PICK_UNDO_HINT, "Cancel the job and take the recipe out of the book again");
        ModContent.CONTENT.translation(PICK_ADDED, "Recipe added to the book");
        ModContent.CONTENT.translation(PICK_NONE, "No recipe in the book, and none of your machines makes it");
        ModContent.CONTENT.translation(PICK_CANNOT, "No recipe in the book; you cannot add one here");
        ModContent.CONTENT.translation(PICK_AUTO, "No recipe in the book: Start adds your preferred one");
        ModContent.CONTENT.translation(PICK_CHOOSE, "No recipe in the book: pick one, then Start");
        ModContent.CONTENT.translation(ENTRY_FIND, "Craft: find a recipe");
        ModContent.CONTENT.translation(problem(RecipeDraft.Problem.DETECTED),
                "Detected recipe: copy it to a manual one to change it");
        ModContent.CONTENT.translation(problem(RecipeDraft.Problem.NO_INPUT), "Place at least one input");
        ModContent.CONTENT.translation(problem(RecipeDraft.Problem.NO_OUTPUT), "Place at least one output");
        ModContent.CONTENT.translation(problem(RecipeDraft.Problem.NO_RECIPE),
                "No recipe of this table takes these inputs");
        ModContent.CONTENT.translation(problem(RecipeDraft.Problem.SMITHING_SLOTS),
                "Smithing needs a template, a base and an addition");
        ModContent.CONTENT.translation(problem(RecipeDraft.Problem.TOO_MANY_INPUTS), "At most 81 inputs");
        ModContent.CONTENT.translation(problem(RecipeDraft.Problem.NO_WORKER), "Pick a worker");
        ModContent.CONTENT.translation(problem(RecipeDraft.Problem.INVALID), "The book cannot take this recipe");
        ModContent.CONTENT.translation(result(EditorPayloads.Result.SAVED), "Saved to the book");
        ModContent.CONTENT.translation(result(EditorPayloads.Result.DELETED), "Deleted from the book");
        ModContent.CONTENT.translation(result(EditorPayloads.Result.VIEW_ONLY), "View only: changes need craft access");
        ModContent.CONTENT.translation(result(EditorPayloads.Result.NO_LIBRARY),
                "No working Recipe Library on this network");
        ModContent.CONTENT.translation(result(EditorPayloads.Result.FULL),
                "The Recipe Book is full: add recipe memory to a shelf");
        ModContent.CONTENT.translation(result(EditorPayloads.Result.MISSING), "That recipe is no longer in the book");
        ModContent.CONTENT.translation(result(EditorPayloads.Result.NOT_EDITABLE),
                "Detected recipes are not edited here");
        ModContent.CONTENT.translation(result(EditorPayloads.Result.DUPLICATE), "The book already has that recipe");
        ModContent.CONTENT.translation(result(EditorPayloads.Result.INVALID), "The book cannot take this recipe");
        ModContent.CONTENT.translation(source(Recipe.Source.MANUAL), "Manual");
        ModContent.CONTENT.translation(source(Recipe.Source.DETECTED), "Detected");
        ModContent.CONTENT.translation(source(Recipe.Source.RECORDED), "Recorded");
    }

    private static String key(String name) {
        return "gui." + MaxtechStorage.MOD_ID + ".recipe_book." + name;
    }
}
