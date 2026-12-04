package dev.silencebound.maxtech.storage.crafting.detect;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.library.RecipeLibraries;
import dev.silencebound.maxtech.storage.crafting.recipe.NetworkRecipes;
import dev.silencebound.maxtech.storage.network.NetworkState;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * What a network's Recipe Book shows of auto-detection (recipe book design, "Auto-detect"; owner decisions of batch B):
 * every recipe of the blocks its interfaces face, greyed until a player enables it, and the enabled ones. A recipe that
 * cannot run shows why ({@link DetectReason}): no worker for it on the network, chemicals without Storage's chemical
 * type, an input the network cannot hold; an enabled recipe whose game recipe went away with a datapack reload stays,
 * greyed as missing. Enabling adds the recipe to the book under its {@link DetectedRecipe#bookId reference id};
 * disabling takes it out again. Lists are built per request and paged here on the server, never kept or ticked.
 *
 * <p>
 * Server thread.
 */
public final class DetectedRecipes {
    /** Rows per page. */
    public static final int PAGE_SIZE = 50;
    /** Longest search text, in characters. */
    public static final int MAX_QUERY = 64;
    private static final Comparator<ResourceLocation> BY_ID = Comparator.comparing(ResourceLocation::toString);

    /** What a toggle did; payloads send {@link #id()}. */
    public enum Toggle {
        /** The recipe is in the book now. */
        ENABLED(0),
        /** The recipe left the book. */
        DISABLED(1),
        /** The book is at its capacity. */
        FULL(2),
        /** The network has no working Recipe Library. */
        NO_LIBRARY(3),
        /** The recipe can never run (it is blocked) or is no detected recipe of this network. */
        REFUSED(4);

        private final int id;

        Toggle(int id) {
            this.id = id;
        }

        /** The id payloads send. */
        public int id() {
            return id;
        }

        /** The result with {@link #id()} {@code id}; {@link #REFUSED} for an unknown one. */
        public static Toggle byId(int id) {
            for (Toggle toggle : values()) {
                if (toggle.id == id) {
                    return toggle;
                }
            }
            return REFUSED;
        }
    }

    /**
     * One row of the list.
     *
     * @param bookId
     *            the id the recipe has, or would have, in the book
     * @param recipe
     *            the game recipe's id
     * @param recipeType
     *            its recipe type
     * @param worker
     *            the worker type that runs it: the Crafter, or the block it was detected on
     * @param inputs
     *            inputs per craft
     * @param picked
     *            per input, the key placed in its slot
     * @param outputs
     *            outputs per craft, the main one first
     * @param enabled
     *            whether the book holds it enabled
     * @param reason
     *            why it cannot run, or null when it can
     * @param detected
     *            what detection read, or null for a missing recipe (then only the book has it)
     */
    public record Row(UUID bookId, ResourceLocation recipe, ResourceLocation recipeType, WorkerType worker,
            List<PatternInput> inputs, List<StoredKey<?>> picked, List<PatternOutput> outputs, boolean enabled,
            @Nullable DetectReason reason, @Nullable DetectedRecipe detected) {
        /** Whether a player may enable it: not enabled yet and not blocked by what the recipe is. */
        public boolean canEnable() {
            return !enabled && detected != null && detected.blocked() == null;
        }
    }

    /**
     * One page of the list.
     *
     * @param rows
     *            at most {@link #PAGE_SIZE} rows
     * @param page
     *            the page shown, from 0, clamped to the last page
     * @param pages
     *            pages in all, at least 1
     * @param total
     *            rows in all, after the search
     */
    public record Page(List<Row> rows, int page, int pages, int total) {
    }

    private DetectedRecipes() {
    }

    /**
     * What detection gives for the blocks a network's interfaces face, kept until the faced blocks or the detection
     * index change (#265 review: rows and their book ids are not worked out again per request).
     *
     * @param index
     *            the index it was read from
     * @param generation
     *            the index's generation then
     * @param faced
     *            the faced blocks then
     * @param bases
     *            the detected recipes, blocks by id, recipes by id
     * @param byId
     *            the same by book id
     */
    private record Cache(WorkerRecipeIndex index, int generation, Set<Block> faced, List<Base> bases,
            Map<UUID, Base> byId) {
    }

    /** One detected recipe of a faced block, with the book id it has for its worker. */
    private record Base(UUID bookId, WorkerType worker, DetectedRecipe recipe) {
    }

    /** Per network, the last detection read; weak, so a network that went away takes its entry along. */
    private static final Map<NetworkRecipes, Cache> CACHE = new WeakHashMap<>();

    /** Every known block's detection, for the "all machines" view; one per server. */
    private static @Nullable Cache allCache;
    private static Map<ResourceLocation, List<ResourceLocation>> allTable = Map.of();

    /** How many times a network's detection was read into its cache; tests compare it. */
    private static int builds;

    /** How many times a network's detection was read into its cache since the server started; for tests. */
    public static int builds() {
        return builds;
    }

    /** Forgets every network's read; the server stopped. */
    static void clearCache() {
        CACHE.clear();
        allCache = null;
        allTable = Map.of();
    }

    /** The detected recipes of every block detection knows and the game registers, read once per datapack load. */
    @SuppressWarnings("ReferenceEquality") // the index and the immutable table are compared by identity
    private static Cache all(WorkerRecipeIndex index) {
        Map<ResourceLocation, List<ResourceLocation>> table = WorkerRecipeTypes.table();
        Cache cache = allCache;
        if (cache != null && cache.index() == index && cache.generation() == WorkerRecipeIndex.generation()
                && allTable == table) {
            return cache;
        }
        List<ResourceLocation> blocks = new ArrayList<>();
        for (ResourceLocation id : table.keySet()) {
            if (BuiltInRegistries.BLOCK.containsKey(id)) {
                blocks.add(id);
            }
        }
        blocks.sort(BY_ID);
        cache = read(index, blocks, Set.of());
        allCache = cache;
        allTable = table;
        return cache;
    }

    /**
     * Reads the detected recipes of every block detection knows for the "all machines" view now, at a server start or
     * datapack load, so that no player's request waits for it. Nothing before the index exists.
     */
    public static void warmAll() {
        WorkerRecipeIndex index = WorkerRecipeIndex.current();
        if (index != null) {
            all(index);
        }
    }

    /** Reads the detected recipes of {@code blocks}, sorted by id, into a cache. */
    private static Cache read(WorkerRecipeIndex index, List<ResourceLocation> blocks, Set<Block> faced) {
        List<Base> bases = new ArrayList<>();
        Map<UUID, Base> byId = new HashMap<>();
        for (ResourceLocation block : blocks) {
            for (ResourceLocation type : WorkerRecipeTypes.types(block)) {
                for (DetectedRecipe recipe : index.type(type).recipes()) {
                    WorkerType worker = recipe.worker(block);
                    UUID id = DetectedRecipe.bookId(recipe.id(), worker);
                    if (!byId.containsKey(id)) {
                        Base base = new Base(id, worker, recipe);
                        bases.add(base);
                        byId.put(id, base);
                    }
                }
            }
        }
        return new Cache(index, WorkerRecipeIndex.generation(), faced, List.copyOf(bases), byId);
    }

    @SuppressWarnings("ReferenceEquality") // one index per server, compared by identity like the generation
    private static Cache cache(NetworkState network, WorkerRecipeIndex index) {
        List<Block> facedNow = network.recipes().facedBlocks();
        Cache cache = CACHE.get(network.recipes());
        if (cache != null && cache.index() == index && cache.generation() == WorkerRecipeIndex.generation()
                && cache.faced().size() == facedNow.size() && cache.faced().containsAll(facedNow)) {
            return cache;
        }
        builds++;
        List<ResourceLocation> blocks = new ArrayList<>();
        for (Block block : facedNow) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (WorkerRecipeTypes.known(id)) {
                blocks.add(id);
            }
        }
        blocks.sort(BY_ID);
        cache = read(index, blocks, new ReferenceOpenHashSet<>(facedNow));
        CACHE.put(network.recipes(), cache);
        return cache;
    }

    /**
     * Every row of {@code network}'s list: the detected recipes of each block its interfaces face (blocks by id,
     * recipes by id; a Crafter recipe once however many stonecutters are faced), then the enabled detected recipes
     * found nowhere now (a missing game recipe, or a block no longer faced). What detection read is kept between calls
     * until the faced blocks or the datapacks change; whether a row is enabled and has a worker is read each call.
     */
    public static List<Row> rows(NetworkState network) {
        return rows(network, false);
    }

    /**
     * What {@link #rows} reads detection from for {@code network} now: the same object until the faced blocks or the
     * datapacks change. Compare by identity only.
     */
    public static Object stamp(NetworkState network) {
        return cache(network, WorkerRecipeIndex.of(network.level().getServer()));
    }

    /**
     * {@link #rows(NetworkState)}, and with {@code allMachines} also the detected recipes of every block detection
     * knows that no interface of the network faces (greyed with {@link DetectReason#NO_WORKER} unless a linked network
     * runs them). That read is kept per server until the datapacks or the block table change.
     */
    public static List<Row> rows(NetworkState network, boolean allMachines) {
        WorkerRecipeIndex index = WorkerRecipeIndex.of(network.level().getServer());
        RecipeBook book = RecipeLibraries.servedBook(network);
        if (book != null) {
            book.refreshDetected(index);
        }
        Cache cache = cache(network, index);
        Object2BooleanOpenHashMap<WorkerType> runnable = new Object2BooleanOpenHashMap<>();
        List<Row> rows = new ArrayList<>(cache.bases().size());
        for (Base base : cache.bases()) {
            DetectedRecipe recipe = base.recipe();
            Recipe held = book == null ? null : book.get(base.bookId()).orElse(null);
            DetectReason reason = recipe.blocked();
            if (reason == null && !runs(network, runnable, base.worker())) {
                reason = DetectReason.NO_WORKER;
            }
            rows.add(new Row(base.bookId(), recipe.id(), recipe.recipeType(), base.worker(), recipe.inputs(),
                    recipe.picked(), recipe.outputs(), held != null && held.enabled(), reason, recipe));
        }
        if (allMachines) {
            // Every other machine detection knows: what the network could run with more machines (design item 1).
            for (Base base : all(index).bases()) {
                if (cache.byId().containsKey(base.bookId())) {
                    continue;
                }
                DetectedRecipe recipe = base.recipe();
                Recipe held = book == null ? null : book.get(base.bookId()).orElse(null);
                DetectReason reason = recipe.blocked();
                if (reason == null && !runs(network, runnable, base.worker())) {
                    reason = DetectReason.NO_WORKER;
                }
                rows.add(new Row(base.bookId(), recipe.id(), recipe.recipeType(), base.worker(), recipe.inputs(),
                        recipe.picked(), recipe.outputs(), held != null && held.enabled(), reason, recipe));
            }
        }
        if (book != null) {
            for (Recipe held : book.recipes()) {
                if (held.source() != Recipe.Source.DETECTED || held.recipe().isEmpty()
                        || cache.byId().containsKey(held.id())
                        || (allMachines && all(index).byId().containsKey(held.id()))) {
                    continue;
                }
                DetectReason reason = book.missing(held.id())
                        ? DetectReason.MISSING
                        : runs(network, runnable, held.worker()) ? null : DetectReason.NO_WORKER;
                rows.add(new Row(held.id(), held.recipe().get(), held.recipeType().orElse(held.recipe().get()),
                        held.worker(), held.inputs(), held.picked(), held.outputs(), held.enabled(), reason,
                        reason == DetectReason.MISSING ? null : detected(index, held)));
            }
        }
        return rows;
    }

    /** What detection reads now for the book's detected recipe {@code held}; null when it is gone. */
    private static @Nullable DetectedRecipe detected(WorkerRecipeIndex index, Recipe held) {
        if (held.recipeType().isEmpty() || held.recipe().isEmpty()) {
            return null;
        }
        return index.type(held.recipeType().get()).byId().get(held.recipe().get());
    }

    private static boolean runs(NetworkState network, Object2BooleanOpenHashMap<WorkerType> known, WorkerType worker) {
        if (!known.containsKey(worker)) {
            known.put(worker, network.recipes().anyWorkerRuns(worker));
        }
        return known.getBoolean(worker);
    }

    /**
     * Page {@code page} of {@code network}'s rows whose recipe id or an output's id contains {@code query} (any case;
     * blank for all). A page past the end gives the last one.
     */
    public static Page page(NetworkState network, int page, String query) {
        List<Row> all = rows(network);
        String text = query.strip().toLowerCase(Locale.ROOT);
        List<Row> found = text.isEmpty() ? all : new ArrayList<>();
        if (!text.isEmpty()) {
            for (Row row : all) {
                if (matches(row, text)) {
                    found.add(row);
                }
            }
        }
        int pages = Math.max(1, (found.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int shown = Math.clamp(page, 0, pages - 1);
        int from = shown * PAGE_SIZE;
        return new Page(
                List.copyOf(found.subList(Math.min(from, found.size()), Math.min(from + PAGE_SIZE, found.size()))),
                shown, pages, found.size());
    }

    private static boolean matches(Row row, String text) {
        if (row.recipe().toString().contains(text)) {
            return true;
        }
        for (PatternOutput output : row.outputs()) {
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

    /**
     * Enables ({@code enable}) or disables the row {@code bookId} of {@code network}'s list: enabling adds the detected
     * recipe to the book of the library serving the network, disabling removes it. Access is the caller's check.
     */
    public static Toggle toggle(NetworkState network, UUID bookId, boolean enable) {
        LibraryCoreBlockEntity core = RecipeLibraries.inCharge(network);
        if (core == null || core.conflict() || !core.formed()) {
            return Toggle.NO_LIBRARY;
        }
        RecipeBook book = core.book();
        Recipe held = book.get(bookId).orElse(null);
        if (!enable) {
            return held != null && held.source() == Recipe.Source.DETECTED && core.remove(bookId)
                    ? Toggle.DISABLED
                    : Toggle.REFUSED;
        }
        WorkerRecipeIndex index = WorkerRecipeIndex.of(network.level().getServer());
        book.refreshDetected(index);
        if (held != null) {
            if (held.source() != Recipe.Source.DETECTED) {
                return Toggle.REFUSED;
            }
            if (held.enabled()) {
                return Toggle.ENABLED;
            }
            DetectedRecipe detected = book.missing(bookId) ? null : detected(index, held);
            if (detected == null || detected.blocked() != null) {
                return Toggle.REFUSED;
            }
            // Held but switched off: enabling here switches it on again.
            boolean enabled = core.update(new Recipe(held.id(), held.mode(), held.inputs(), held.picked(),
                    held.outputs(), held.recipeType(), held.recipe(), held.worker(), held.priority(), true,
                    held.source(), held.substitutes(), held.overrides()));
            return enabled ? Toggle.ENABLED : Toggle.REFUSED;
        }
        Base base = cache(network, index).byId().get(bookId);
        if (base == null) {
            base = all(index).byId().get(bookId);
        }
        Optional<Recipe> recipe = base == null ? Optional.empty() : base.recipe().toRecipe(base.worker());
        if (recipe.isEmpty()) {
            return Toggle.REFUSED;
        }
        return switch (core.add(recipe.get())) {
            case ADDED, DUPLICATE -> Toggle.ENABLED;
            case FULL -> Toggle.FULL;
            case TOO_LARGE, REFUSED -> Toggle.REFUSED;
        };
    }
}
