package dev.silencebound.maxtech.storage.crafting.book;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.detect.DetectReason;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipes;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.library.RecipeLibraries;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.terminal.KeyDescriber;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * The Recipe Book tab's one list (batch C decisions 1 and 2): every recipe of the network's book and every detected
 * recipe of the blocks its interfaces face, searched, filtered (all, enabled, detected), limited to one worker type and
 * sorted (name, worker, priority) here on the server, then paged. A detected recipe not enabled yet is greyed; a recipe
 * that cannot run names why. Toggles and priority edits change the book of the library in charge. Built per request
 * from {@link DetectedRecipes}' kept read; never ticked.
 *
 * <p>
 * Server thread.
 */
public final class BookList {
    /** Rows per page; the same as the detected list's. */
    public static final int PAGE_SIZE = DetectedRecipes.PAGE_SIZE;
    /** Longest search text, in characters. */
    public static final int MAX_QUERY = DetectedRecipes.MAX_QUERY;
    /** The priority range a player may set (batch C decision 9). */
    public static final int MIN_PRIORITY = -999;
    public static final int MAX_PRIORITY = 999;
    /** Output names kept for sorting and search; cleared when it grows past this or the server stops. */
    private static final int MAX_NAMES = 16_384;
    private static final Object2ObjectOpenHashMap<StoredKey<?>, String> NAMES = new Object2ObjectOpenHashMap<>();

    /** Which rows the list shows; payloads send its name. */
    public enum Filter {
        /** Every row. */
        ALL,
        /** Recipes in the book and switched on. */
        ENABLED,
        /** Detected recipes, enabled or not. */
        DETECTED;

        /** The filter after this one, round. */
        public Filter next() {
            return switch (this) {
                case ALL -> ENABLED;
                case ENABLED -> DETECTED;
                case DETECTED -> ALL;
            };
        }
    }

    /** How the list is ordered; payloads send its name. */
    public enum Sort {
        /** By the main output's name, then the recipe. */
        NAME,
        /** By the worker's name, then the output's. */
        WORKER,
        /** Highest priority first, then by name. */
        PRIORITY;

        /** The sort after this one, round. */
        public Sort next() {
            return switch (this) {
                case NAME -> WORKER;
                case WORKER -> PRIORITY;
                case PRIORITY -> NAME;
            };
        }
    }

    /**
     * What the tab asks to see.
     *
     * @param query
     *            search text, blank for all; matched against output names and ids and the recipe id, any case
     * @param filter
     *            the rows shown
     * @param sort
     *            their order
     * @param worker
     *            only rows of this worker type, or all
     */
    public record View(String query, Filter filter, Sort sort, Optional<WorkerType> worker) {
        /** Everything, by name. */
        public static final View ALL = new View("", Filter.ALL, Sort.NAME, Optional.empty());

        /** Cuts the query to {@link #MAX_QUERY}. */
        public View {
            if (query.length() > MAX_QUERY) {
                query = query.substring(0, MAX_QUERY);
            }
        }
    }

    /** Whether the network's book takes changes, and why not. */
    public enum State {
        /** A working library serves the network and has room. */
        READY,
        /** No library core on the network, or its multiblock is not formed. */
        NO_LIBRARY,
        /** Two library cores reach the same shelves: neither works. */
        CONFLICT,
        /** The book holds as many recipes as its memory allows. */
        FULL,
        /** The book holds more recipes than its memory allows (memory was lost). */
        OVER;

        /** Whether a new recipe may go into the book. */
        public boolean takesNew() {
            return this == READY;
        }

        /** Whether the book exists and may be changed (toggles, priorities, removing). */
        public boolean editable() {
            return this != NO_LIBRARY && this != CONFLICT;
        }
    }

    /**
     * The library behind the list.
     *
     * @param state
     *            whether it takes changes
     * @param size
     *            recipes in the book
     * @param capacity
     *            recipes its memory allows
     */
    public record Library(State state, int size, int capacity) {
        public static final Library NONE = new Library(State.NO_LIBRARY, 0, 0);
    }

    /**
     * One row.
     *
     * @param bookId
     *            the recipe's id in the book, or the one it gets when enabled
     * @param mode
     *            how it is laid out
     * @param recipe
     *            the game recipe it comes from, if any
     * @param recipeType
     *            that recipe's type, if known
     * @param worker
     *            the worker type that runs it
     * @param outputs
     *            outputs per craft, main first
     * @param source
     *            how it got into the book; detected for a detected recipe not in it yet
     * @param inBook
     *            whether the book holds it
     * @param enabled
     *            whether the book holds it switched on
     * @param priority
     *            its priority; 0 outside the book
     * @param reason
     *            why it cannot run, or null
     * @param canEnable
     *            whether switching it on can work
     */
    public record Row(UUID bookId, Recipe.Mode mode, Optional<ResourceLocation> recipe,
            Optional<ResourceLocation> recipeType, WorkerType worker, List<PatternOutput> outputs, Recipe.Source source,
            boolean inBook, boolean enabled, int priority, @Nullable DetectReason reason, boolean canEnable) {
        public Row {
            outputs = List.copyOf(outputs);
        }

        /** The output the recipe is listed by. */
        public PatternOutput mainOutput() {
            return outputs.getFirst();
        }
    }

    /**
     * One page.
     *
     * @param rows
     *            at most {@link #PAGE_SIZE}
     * @param page
     *            the page shown, from 0, clamped to the last
     * @param pages
     *            pages in all, at least 1
     * @param total
     *            rows in all after search and filters
     */
    public record Page(List<Row> rows, int page, int pages, int total) {
    }

    private BookList() {
    }

    /** Forgets the kept output names; the server stopped. */
    public static void clear() {
        NAMES.clear();
    }

    /** The library serving {@code network} and whether its book takes changes. */
    public static Library library(NetworkState network) {
        LibraryCoreBlockEntity core = RecipeLibraries.inCharge(network);
        if (core == null) {
            return Library.NONE;
        }
        if (core.conflict()) {
            return new Library(State.CONFLICT, 0, 0);
        }
        if (!core.formed()) {
            return Library.NONE;
        }
        int size = core.book().size();
        int capacity = core.capacity();
        State state = size > capacity ? State.OVER : size == capacity ? State.FULL : State.READY;
        return new Library(state, size, capacity);
    }

    /** The core whose book can be changed now, or null. */
    static @Nullable LibraryCoreBlockEntity editable(NetworkState network) {
        LibraryCoreBlockEntity core = RecipeLibraries.inCharge(network);
        return core == null || core.conflict() || !core.formed() ? null : core;
    }

    /** Every row of {@code network}'s list, unfiltered: the detected list first, then the book's other recipes. */
    public static List<Row> rows(NetworkState network) {
        RecipeBook book = RecipeLibraries.servedBook(network);
        List<DetectedRecipes.Row> detected = DetectedRecipes.rows(network);
        List<Row> rows = new ArrayList<>(detected.size() + (book == null ? 0 : book.size()));
        for (DetectedRecipes.Row row : detected) {
            Recipe held = book == null ? null : book.get(row.bookId()).orElse(null);
            DetectedRecipe read = row.detected();
            Recipe.Mode mode = held != null ? held.mode() : read != null ? read.mode() : Recipe.Mode.PROCESSING;
            rows.add(new Row(row.bookId(), mode, Optional.of(row.recipe()), Optional.of(row.recipeType()), row.worker(),
                    row.outputs(), Recipe.Source.DETECTED, held != null, row.enabled(),
                    held == null ? 0 : held.priority(), row.reason(), row.canEnable()));
        }
        if (book != null) {
            Object2BooleanOpenHashMap<WorkerType> runnable = new Object2BooleanOpenHashMap<>();
            for (Recipe held : book.recipes()) {
                if (held.source() == Recipe.Source.DETECTED && held.recipe().isPresent()) {
                    continue;
                }
                if (!runnable.containsKey(held.worker())) {
                    runnable.put(held.worker(), network.recipes().anyWorkerRuns(held.worker()));
                }
                DetectReason reason = runnable.getBoolean(held.worker()) ? null : DetectReason.NO_WORKER;
                rows.add(new Row(held.id(), held.mode(), held.recipe(), held.recipeType(), held.worker(),
                        held.outputs(), held.source(), true, held.enabled(), held.priority(), reason, !held.enabled()));
            }
        }
        return rows;
    }

    /** Page {@code page} of {@code network}'s rows as {@code view} asks; a page past the end gives the last one. */
    public static Page page(NetworkState network, int page, View view) {
        return page(shown(network, view), page);
    }

    /** Every row of {@code network} that {@code view} shows, searched, filtered and sorted. */
    public static List<Row> shown(NetworkState network, View view) {
        String text = view.query().strip().toLowerCase(Locale.ROOT);
        List<Row> found = new ArrayList<>();
        for (Row row : rows(network)) {
            if (shows(row, view, text)) {
                found.add(row);
            }
        }
        found.sort(order(view.sort()));
        return found;
    }

    /** Page {@code page} of {@code found} ({@link #shown}); a page past the end gives the last one. */
    public static Page page(List<Row> found, int page) {
        int pages = Math.max(1, (found.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int shown = Math.clamp(page, 0, pages - 1);
        int from = shown * PAGE_SIZE;
        return new Page(
                List.copyOf(found.subList(Math.min(from, found.size()), Math.min(from + PAGE_SIZE, found.size()))),
                shown, pages, found.size());
    }

    /** Whether {@code row} can be selected to copy onto recipe data: a manual or recorded recipe of the book. */
    public static boolean selectable(Row row) {
        return row.inBook() && (row.source() == Recipe.Source.MANUAL || row.source() == Recipe.Source.RECORDED);
    }

    private static boolean shows(Row row, View view, String text) {
        if (view.worker().isPresent() && !view.worker().get().equals(row.worker())) {
            return false;
        }
        boolean filtered = switch (view.filter()) {
            case ALL -> true;
            case ENABLED -> row.enabled();
            case DETECTED -> row.source() == Recipe.Source.DETECTED;
        };
        return filtered && (text.isEmpty() || matches(row, text));
    }

    private static boolean matches(Row row, String text) {
        if (row.recipe().isPresent() && row.recipe().get().toString().contains(text)) {
            return true;
        }
        for (PatternOutput output : row.outputs()) {
            if (name(output.key()).toLowerCase(Locale.ROOT).contains(text)) {
                return true;
            }
            Object key = output.key().key();
            ResourceLocation id = key instanceof ItemKey item
                    ? BuiltInRegistries.ITEM.getKey(item.item())
                    : key instanceof FluidKey fluid ? BuiltInRegistries.FLUID.getKey(fluid.fluid()) : null;
            if (id != null && id.toString().contains(text)) {
                return true;
            }
        }
        return false;
    }

    private static Comparator<Row> order(Sort sort) {
        Comparator<Row> byName = Comparator.comparing((Row row) -> name(row.mainOutput().key()))
                .thenComparing(row -> row.recipe().map(ResourceLocation::toString).orElse(""))
                .thenComparing(row -> row.bookId());
        return switch (sort) {
            case NAME -> byName;
            case WORKER -> Comparator.comparing((Row row) -> workerName(row.worker())).thenComparing(byName);
            case PRIORITY -> Comparator.comparingInt((Row row) -> -row.priority()).thenComparing(byName);
        };
    }

    /** The output's name as the server reads it (English on a dedicated server), kept for the next request. */
    static String name(StoredKey<?> key) {
        String name = NAMES.get(key);
        if (name == null) {
            if (NAMES.size() >= MAX_NAMES) {
                NAMES.clear();
            }
            name = KeyDescriber.INSTANCE.name(key);
            NAMES.put(key, name);
        }
        return name;
    }

    /** A worker type's sort name: Crafter first, then machines by block id or group label. */
    static String workerName(WorkerType worker) {
        return switch (worker) {
            case WorkerType.Crafter crafter -> "";
            case WorkerType.Machine machine -> target(machine.target());
            case WorkerType.Generator generator -> target(generator.target());
        };
    }

    private static String target(WorkerType.Target target) {
        return switch (target) {
            case WorkerType.Target.Block block -> block.id().getPath();
            case WorkerType.Target.Group group -> group.label().toLowerCase(Locale.ROOT);
            case WorkerType.Target.RecipeType type -> type.id().getPath();
        };
    }

    /**
     * Switches the row {@code bookId} on or off: a recipe of the book that is no detected reference keeps its place and
     * changes its switch; a detected one is added or removed ({@link DetectedRecipes#toggle}). Access is the caller's
     * check.
     */
    public static DetectedRecipes.Toggle toggle(NetworkState network, UUID bookId, boolean enable) {
        LibraryCoreBlockEntity core = editable(network);
        if (core == null) {
            return DetectedRecipes.Toggle.NO_LIBRARY;
        }
        Recipe held = core.book().get(bookId).orElse(null);
        if (held == null || (held.source() == Recipe.Source.DETECTED && held.recipe().isPresent())) {
            return DetectedRecipes.toggle(network, bookId, enable);
        }
        if (held.enabled() != enable) {
            core.update(BookEdits.withEnabled(held, enable));
        }
        return enable ? DetectedRecipes.Toggle.ENABLED : DetectedRecipes.Toggle.DISABLED;
    }

    /**
     * Sets the priority of the book's recipe {@code bookId}; false without a working library, for a recipe the book
     * does not hold and for a priority outside {@link #MIN_PRIORITY} to {@link #MAX_PRIORITY}. Access is the caller's
     * check.
     */
    public static boolean setPriority(NetworkState network, UUID bookId, int priority) {
        LibraryCoreBlockEntity core = editable(network);
        if (core == null || priority < MIN_PRIORITY || priority > MAX_PRIORITY) {
            return false;
        }
        Recipe held = core.book().get(bookId).orElse(null);
        if (held == null) {
            return false;
        }
        return held.priority() == priority || core.update(BookEdits.withPriority(held, priority));
    }
}
