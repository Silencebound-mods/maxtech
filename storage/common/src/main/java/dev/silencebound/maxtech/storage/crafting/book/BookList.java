package dev.silencebound.maxtech.storage.crafting.book;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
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
import dev.silencebound.maxtech.storage.crafting.recipe.NetworkRecipes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import org.jspecify.annotations.Nullable;

/**
 * The Recipe Book screen's one list (batch C decisions 1 and 2): every recipe of the network's book and every detected
 * recipe of the blocks its interfaces face, searched, filtered (all, enabled, detected), limited to one worker type and
 * sorted (name, worker, priority) here on the server, then paged. A detected recipe not enabled yet is greyed; a recipe
 * that cannot run names why. Toggles and priority edits change the book of the library in charge. The rows and their
 * search texts are kept per network until something they show changes, with the last view's list and groups, so paging
 * and repeated requests neither rebuild nor search again; never ticked.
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
    private static final Object2ObjectOpenHashMap<StoredKey<?>, String> TAGS = new Object2ObjectOpenHashMap<>();
    /** Between the texts of one search field, so no term matches across two. */
    private static final char SEP = '\u0001';
    /** Ticks an index is kept at most, for what its stamp does not see. */
    private static final int MAX_INDEX_AGE = 100;
    /** Per network, the indexed rows of its own machines [0] and of all machines [1]; weak like detection's. */
    private static final Map<NetworkRecipes, Index[]> INDEXES = new WeakHashMap<>();
    private static int builds;
    /** Groups per page in a grouped view; fewer than rows, since each carries its variants. */
    public static final int GROUP_PAGE_SIZE = 20;
    /** Most variants a group sends; more are counted, not sent. */
    public static final int MAX_VARIANTS = 16;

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
     * @param allMachines
     *            also the detected recipes of every machine detection knows (finding design, item 1); without it only
     *            the machines the network's interfaces face, the network's own
     * @param grouped
     *            one entry per output with its ways to make it ({@link BookGroups}), paged by group
     */
    public record View(String query, Filter filter, Sort sort, Optional<WorkerType> worker, boolean allMachines,
            boolean grouped) {
        /** Everything the network's machines run, by name, one row per recipe. */
        public static final View ALL = new View("", Filter.ALL, Sort.NAME, Optional.empty());
        /** What the tab opens with: the network's machines, grouped by output. */
        public static final View START = new View("", Filter.ALL, Sort.NAME, Optional.empty(), false, true);

        /** Cuts the query to {@link #MAX_QUERY}. */
        public View {
            if (query.length() > MAX_QUERY) {
                query = query.substring(0, MAX_QUERY);
            }
        }

        /** Only the network's machines, one row per recipe. */
        public View(String query, Filter filter, Sort sort, Optional<WorkerType> worker) {
            this(query, filter, sort, worker, false, false);
        }

        /** This view with search text {@code text}. */
        public View withQuery(String text) {
            return new View(text, filter, sort, worker, allMachines, grouped);
        }

        /** This view with filter {@code next}. */
        public View withFilter(Filter next) {
            return new View(query, next, sort, worker, allMachines, grouped);
        }

        /** This view with sort {@code next}. */
        public View withSort(Sort next) {
            return new View(query, filter, next, worker, allMachines, grouped);
        }

        /** This view limited to {@code only}, or to no worker. */
        public View withWorker(Optional<WorkerType> only) {
            return new View(query, filter, sort, only, allMachines, grouped);
        }

        /** This view with or without the machines the network lacks. */
        public View withAllMachines(boolean all) {
            return new View(query, filter, sort, worker, all, grouped);
        }

        /** This view grouped by output or not. */
        public View withGrouped(boolean group) {
            return new View(query, filter, sort, worker, allMachines, group);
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
     * @param inputs
     *            inputs per craft
     * @param picked
     *            per input, the key placed in its slot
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
            Optional<ResourceLocation> recipeType, WorkerType worker, List<PatternInput> inputs,
            List<StoredKey<?>> picked, List<PatternOutput> outputs, Recipe.Source source, boolean inBook,
            boolean enabled, int priority, @Nullable DetectReason reason, boolean canEnable) {
        public Row {
            inputs = List.copyOf(inputs);
            picked = List.copyOf(picked);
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
        TAGS.clear();
        INDEXES.clear();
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
        return rows(network, false);
    }

    /** {@link #rows(NetworkState)}, with {@code allMachines} also the machines the network lacks. */
    public static List<Row> rows(NetworkState network, boolean allMachines) {
        RecipeBook book = RecipeLibraries.servedBook(network);
        List<DetectedRecipes.Row> detected = DetectedRecipes.rows(network, allMachines);
        List<Row> rows = new ArrayList<>(detected.size() + (book == null ? 0 : book.size()));
        for (DetectedRecipes.Row row : detected) {
            Recipe held = book == null ? null : book.get(row.bookId()).orElse(null);
            DetectedRecipe read = row.detected();
            Recipe.Mode mode = held != null ? held.mode() : read != null ? read.mode() : Recipe.Mode.PROCESSING;
            rows.add(new Row(row.bookId(), mode, Optional.of(row.recipe()), Optional.of(row.recipeType()), row.worker(),
                    row.inputs(), row.picked(), row.outputs(), Recipe.Source.DETECTED, held != null, row.enabled(),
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
                rows.add(new Row(held.id(), held.mode(), held.recipe(), held.recipeType(), held.worker(), held.inputs(),
                        held.picked(), held.outputs(), held.source(), true, held.enabled(), held.priority(), reason,
                        !held.enabled()));
            }
        }
        return rows;
    }

    /** Page {@code page} of {@code network}'s rows as {@code view} asks; a page past the end gives the last one. */
    public static Page page(NetworkState network, int page, View view) {
        return page(shown(network, view), page);
    }

    /**
     * Every row of {@code network} that {@code view} shows, searched, filtered and sorted. Reads the network's kept
     * {@link Index}; the same view asked again before anything changed gets the same list back.
     */
    public static List<Row> shown(NetworkState network, View view) {
        Index index = index(network, view.allMachines());
        if (view.equals(index.view)) {
            return index.shown;
        }
        List<BookSearch.Term> terms = BookSearch.parse(view.query());
        List<Indexed> found = new ArrayList<>();
        for (int i = 0; i < index.rows.size(); i++) {
            Indexed row = index.rows.get(i);
            if (shows(row, view, terms)) {
                found.add(row);
            }
        }
        found.sort(order(view.sort()));
        List<Row> rows = new ArrayList<>(found.size());
        for (int i = 0; i < found.size(); i++) {
            rows.add(found.get(i).row());
        }
        index.view = view;
        index.shown = List.copyOf(rows);
        index.groups = null;
        return index.shown;
    }

    /**
     * {@link #shown} grouped by output with {@code network}'s preferences ({@link #groups}); kept with the shown list,
     * so paging through one view groups once.
     */
    public static List<BookGroups.Group<Row>> grouped(NetworkState network, View view) {
        List<Row> shown = shown(network, view);
        Index index = index(network, view.allMachines());
        BookPreferences preferences = preferences(network);
        List<BookGroups.Group<Row>> groups = index.groups;
        if (groups == null || !preferences.equals(index.preferences)) {
            groups = groups(shown, preferences);
            index.groups = groups;
            index.preferences = preferences;
        }
        return groups;
    }

    /**
     * A network's rows with what the search and the sorts read of them, and the last view asked of them. Built again
     * when the book or its version, the detection read or the workers (linked ones too) changed, and after
     * {@link #MAX_INDEX_AGE} ticks for anything else.
     */
    private static final class Index {
        final @Nullable RecipeBook book;
        final long version;
        final Object detection;
        final long workers;
        final long built;
        final List<Indexed> rows;
        @Nullable
        View view;
        List<Row> shown = List.of();
        @Nullable
        BookPreferences preferences;
        @Nullable
        List<BookGroups.Group<Row>> groups;

        Index(@Nullable RecipeBook book, long version, Object detection, long workers, long built, List<Indexed> rows) {
            this.book = book;
            this.version = version;
            this.detection = detection;
            this.workers = workers;
            this.built = built;
            this.rows = rows;
        }
    }

    /**
     * One row as the search and the sorts read it: per {@link BookSearch.Kind} the texts it is matched against, lower
     * case and joined by {@link #SEP}, and the names it sorts by.
     */
    private record Indexed(Row row, String text, String modOrMachine, String machine, String tag, String output,
            String input, String outputTag, String inputTag, String name, String recipeId, String workerName) {
        String field(BookSearch.Kind kind) {
            return switch (kind) {
                case TEXT -> text;
                case MOD_OR_MACHINE -> modOrMachine;
                case MACHINE -> machine;
                case TAG -> tag;
                case OUTPUT -> output;
                case INPUT -> input;
                case OUTPUT_TAG -> outputTag;
                case INPUT_TAG -> inputTag;
            };
        }
    }

    @SuppressWarnings("ReferenceEquality") // the book and the detection read are compared by identity
    private static Index index(NetworkState network, boolean allMachines) {
        Object detection = DetectedRecipes.stamp(network);
        long workers = network.recipes().workerStamp();
        RecipeBook book = RecipeLibraries.servedBook(network);
        long now = network.level().getGameTime();
        Index[] kept = INDEXES.get(network.recipes());
        if (kept == null) {
            kept = new Index[2];
            INDEXES.put(network.recipes(), kept);
        }
        int slot = allMachines ? 1 : 0;
        Index index = kept[slot];
        if (index != null && index.book == book && index.version == (book == null ? 0 : book.version())
                && index.detection == detection && index.workers == workers && now >= index.built
                && now - index.built < MAX_INDEX_AGE) {
            return index;
        }
        List<Row> rows = rows(network, allMachines);
        List<Indexed> indexed = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            indexed.add(indexed(rows.get(i)));
        }
        // The version is read after the rows: reading them may refresh the book's detected recipes.
        index = new Index(book, book == null ? 0 : book.version(), detection, workers, now, List.copyOf(indexed));
        kept[slot] = index;
        builds++;
        return index;
    }

    /** How many times a network's list was indexed; tests compare it. */
    public static int indexBuilds() {
        return builds;
    }

    private static Indexed indexed(Row row) {
        String recipeId = row.recipe().map(ResourceLocation::toString).orElse("");
        StringBuilder outputs = new StringBuilder();
        StringBuilder outputMods = new StringBuilder();
        StringBuilder outputTags = new StringBuilder();
        for (PatternOutput output : row.outputs()) {
            keyText(output.key(), outputs);
            ResourceLocation id = id(output.key());
            if (id != null) {
                outputMods.append(id.getNamespace()).append(SEP);
            }
            outputTags.append(tags(output.key()));
        }
        StringBuilder inputs = new StringBuilder();
        StringBuilder pickedTags = new StringBuilder();
        for (int i = 0; i < row.picked().size(); i++) {
            keyText(row.picked().get(i), inputs);
            pickedTags.append(tags(row.picked().get(i)));
        }
        StringBuilder ingredientTags = new StringBuilder();
        for (PatternInput input : row.inputs()) {
            switch (input.ingredient()) {
                case PatternIngredient.ItemTag item -> ingredientTags.append(item.tag().location()).append(SEP);
                case PatternIngredient.FluidTag fluid -> ingredientTags.append(fluid.tag().location()).append(SEP);
                case PatternIngredient.Exact exact -> {
                }
            }
        }
        String machine = machineText(row.worker());
        String mod = row.recipe().map(ResourceLocation::getNamespace).orElse("");
        return new Indexed(row, recipeId + SEP + outputs, mod + SEP + machine + SEP + outputMods, machine,
                outputTags.toString() + SEP + ingredientTags, outputs.toString(),
                inputs.toString() + SEP + ingredientTags, outputTags.toString(),
                ingredientTags.toString() + SEP + pickedTags, name(row.mainOutput().key()), recipeId,
                workerName(row.worker()));
    }

    /** Adds the key's name and id, lower case, to {@code into}. */
    private static void keyText(StoredKey<?> key, StringBuilder into) {
        into.append(name(key).toLowerCase(Locale.ROOT)).append(SEP);
        ResourceLocation id = id(key);
        if (id != null) {
            into.append(id).append(SEP);
        }
    }

    /** The preferences of {@code network}'s book; none without a library. */
    public static BookPreferences preferences(NetworkState network) {
        RecipeBook book = RecipeLibraries.servedBook(network);
        return book == null ? BookPreferences.NONE : book.preferences();
    }

    /** {@code shown} ({@link #shown}) grouped by output, variants by {@code preferences}. */
    public static List<BookGroups.Group<Row>> groups(List<Row> shown, BookPreferences preferences) {
        return BookGroups.group(shown, new BookGroups.Reader<>() {
            @Override
            public Object output(Row row) {
                return row.mainOutput().key();
            }

            @Override
            public Object signature(Row row) {
                return List.of(row.worker(), row.mode(), row.inputs(), row.outputs());
            }

            @Override
            public @Nullable String source(Row row) {
                return row.recipe().map(ResourceLocation::getNamespace).orElse(null);
            }

            @Override
            public int rank(Row row) {
                return preferences.rank(row.recipeType(), row.worker());
            }

            @Override
            public boolean held(Row row) {
                return row.inBook();
            }
        });
    }

    /**
     * Page {@code page} of {@code groups}, {@link #GROUP_PAGE_SIZE} to a page; a page past the end gives the last one.
     */
    public static GroupPage groupPage(List<BookGroups.Group<Row>> groups, int page) {
        int pages = Math.max(1, (groups.size() + GROUP_PAGE_SIZE - 1) / GROUP_PAGE_SIZE);
        int shown = Math.clamp(page, 0, pages - 1);
        int from = shown * GROUP_PAGE_SIZE;
        return new GroupPage(
                List.copyOf(
                        groups.subList(Math.min(from, groups.size()), Math.min(from + GROUP_PAGE_SIZE, groups.size()))),
                shown, pages, groups.size());
    }

    /**
     * One page of groups.
     *
     * @param groups
     *            at most {@link #GROUP_PAGE_SIZE}
     * @param page
     *            the page shown, from 0, clamped to the last
     * @param pages
     *            pages in all, at least 1
     * @param total
     *            groups in all after search and filters
     */
    public record GroupPage(List<BookGroups.Group<Row>> groups, int page, int pages, int total) {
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

    private static boolean shows(Indexed indexed, View view, List<BookSearch.Term> terms) {
        Row row = indexed.row();
        if (view.worker().isPresent() && !view.worker().get().equals(row.worker())) {
            return false;
        }
        boolean filtered = switch (view.filter()) {
            case ALL -> true;
            case ENABLED -> row.enabled();
            case DETECTED -> row.source() == Recipe.Source.DETECTED;
        };
        if (!filtered) {
            return false;
        }
        for (int i = 0; i < terms.size(); i++) {
            BookSearch.Term term = terms.get(i);
            if (!indexed.field(term.kind()).contains(term.text())) {
                return false;
            }
        }
        return true;
    }

    private static @Nullable ResourceLocation id(StoredKey<?> key) {
        Object inner = key.key();
        return inner instanceof ItemKey item
                ? BuiltInRegistries.ITEM.getKey(item.item())
                : inner instanceof FluidKey fluid ? BuiltInRegistries.FLUID.getKey(fluid.fluid()) : null;
    }

    /** The key's tags, each followed by {@link #SEP}; kept like the names. */
    private static String tags(StoredKey<?> key) {
        String tags = TAGS.get(key);
        if (tags == null) {
            if (TAGS.size() >= MAX_NAMES) {
                TAGS.clear();
            }
            StringBuilder joined = new StringBuilder();
            Object inner = key.key();
            Iterator<? extends TagKey<?>> found = inner instanceof ItemKey item
                    ? item.item().builtInRegistryHolder().tags().iterator()
                    : inner instanceof FluidKey fluid
                            ? fluid.fluid().builtInRegistryHolder().tags().iterator()
                            : Collections.emptyIterator();
            while (found.hasNext()) {
                joined.append(found.next().location()).append(SEP);
            }
            tags = joined.toString();
            TAGS.put(key, tags);
        }
        return tags;
    }

    /**
     * What {@code @x} and {@code machine:x} match for a worker: the Crafter, a block's id and its path with spaces (so
     * "blast furnace" finds it), a group's label or a recipe type's id. Ids only: a dedicated server has no names for
     * other mods' blocks.
     */
    private static String machineText(WorkerType worker) {
        return switch (worker) {
            case WorkerType.Crafter crafter -> "crafter";
            case WorkerType.Machine machine -> targetText(machine.target());
            case WorkerType.Generator generator -> targetText(generator.target());
        };
    }

    private static String targetText(WorkerType.Target target) {
        return switch (target) {
            case WorkerType.Target.Block block ->
                block.id() + String.valueOf(SEP) + block.id().getPath().replace('_', ' ');
            case WorkerType.Target.Group group -> group.label().toLowerCase(Locale.ROOT);
            case WorkerType.Target.RecipeType type -> type.id().toString();
        };
    }

    private static Comparator<Indexed> order(Sort sort) {
        Comparator<Indexed> byName = Comparator.comparing(Indexed::name).thenComparing(Indexed::recipeId)
                .thenComparing(indexed -> indexed.row().bookId());
        return switch (sort) {
            case NAME -> byName;
            case WORKER -> Comparator.comparing(Indexed::workerName).thenComparing(byName);
            case PRIORITY ->
                Comparator.comparingInt((Indexed indexed) -> -indexed.row().priority()).thenComparing(byName);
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
