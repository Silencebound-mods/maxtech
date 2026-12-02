package dev.silencebound.maxtech.storage.crafting.detect;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.library.RecipeLibraries;
import dev.silencebound.maxtech.storage.network.NetworkState;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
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
            List<PatternInput> inputs, List<PatternOutput> outputs, boolean enabled, @Nullable DetectReason reason,
            @Nullable DetectedRecipe detected) {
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
     * Every row of {@code network}'s list: the detected recipes of each block its interfaces face (blocks by id,
     * recipes by id; a Crafter recipe once however many stonecutters are faced), then the enabled detected recipes
     * found nowhere now (a missing game recipe, or a block no longer faced).
     */
    public static List<Row> rows(NetworkState network) {
        WorkerRecipeIndex index = WorkerRecipeIndex.of(network.level().getServer());
        RecipeBook book = RecipeLibraries.servedBook(network);
        if (book != null) {
            book.refreshDetected(index);
        }
        List<ResourceLocation> blocks = new ArrayList<>();
        for (Block block : network.recipes().facedBlocks()) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (WorkerRecipeTypes.known(id)) {
                blocks.add(id);
            }
        }
        blocks.sort(BY_ID);
        Object2BooleanOpenHashMap<WorkerType> runnable = new Object2BooleanOpenHashMap<>();
        ObjectOpenHashSet<UUID> seen = new ObjectOpenHashSet<>();
        List<Row> rows = new ArrayList<>();
        for (ResourceLocation block : blocks) {
            for (ResourceLocation type : WorkerRecipeTypes.types(block)) {
                for (DetectedRecipe recipe : index.type(type).recipes()) {
                    WorkerType worker = recipe.worker(block);
                    UUID id = DetectedRecipe.bookId(recipe.id(), worker);
                    if (!seen.add(id)) {
                        continue;
                    }
                    Recipe held = book == null ? null : book.get(id).orElse(null);
                    DetectReason reason = recipe.blocked();
                    if (reason == null && !runs(network, runnable, worker)) {
                        reason = DetectReason.NO_WORKER;
                    }
                    rows.add(new Row(id, recipe.id(), recipe.recipeType(), worker, recipe.inputs(), recipe.outputs(),
                            held != null && held.enabled(), reason, recipe));
                }
            }
        }
        if (book != null) {
            for (Recipe held : book.recipes()) {
                if (held.source() != Recipe.Source.DETECTED || held.recipe().isEmpty() || !seen.add(held.id())) {
                    continue;
                }
                DetectReason reason = book.missing(held.id())
                        ? DetectReason.MISSING
                        : runs(network, runnable, held.worker()) ? null : DetectReason.NO_WORKER;
                DetectedRecipe detected = null;
                if (reason != DetectReason.MISSING && held.recipeType().isPresent()) {
                    detected = index.type(held.recipeType().get()).byId().get(held.recipe().get());
                }
                rows.add(new Row(held.id(), held.recipe().get(), held.recipeType().orElse(held.recipe().get()),
                        held.worker(), held.inputs(), held.outputs(), held.enabled(), reason, detected));
            }
        }
        return rows;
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
        if (!enable) {
            Recipe held = core.book().get(bookId).orElse(null);
            return held != null && held.source() == Recipe.Source.DETECTED && core.remove(bookId)
                    ? Toggle.DISABLED
                    : Toggle.REFUSED;
        }
        for (Row row : rows(network)) {
            if (row.bookId().equals(bookId)) {
                if (row.enabled()) {
                    return Toggle.ENABLED;
                }
                DetectedRecipe detected = row.detected();
                Optional<Recipe> recipe = detected == null ? Optional.empty() : detected.toRecipe(row.worker());
                if (recipe.isEmpty()) {
                    return Toggle.REFUSED;
                }
                if (core.book().get(bookId).isPresent()) {
                    // Held but switched off in the editor: enabling here switches it on again.
                    Recipe held = core.book().get(bookId).get();
                    core.update(new Recipe(held.id(), held.mode(), held.inputs(), held.picked(), held.outputs(),
                            held.recipeType(), held.recipe(), held.worker(), held.priority(), true, held.source(),
                            held.substitutes(), held.overrides()));
                    return Toggle.ENABLED;
                }
                return switch (core.add(recipe.get())) {
                    case ADDED, DUPLICATE -> Toggle.ENABLED;
                    case FULL -> Toggle.FULL;
                };
            }
        }
        return Toggle.REFUSED;
    }
}
