package dev.silencebound.maxtech.storage.crafting.library;

import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.book.BookPreferences;
import dev.silencebound.maxtech.storage.crafting.book.RecipeChecks;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeIndex;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.save.KeptList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.nbt.Tag;

/**
 * One Recipe Library's Recipe Book: its recipes by id, in the order they were added, saved in {@link RecipeBooks} under
 * the library's id. A saved recipe that no longer loads (an item of a removed mod) is kept as saved and counts against
 * the capacity like any other, so reinstalling the mod brings it back. The book itself knows no capacity: its library's
 * core checks the capacity before {@link #add} (adds over it are refused), and a book is allowed to hold more than its
 * capacity after memory was lost with a broken shelf; nothing here ever drops a recipe the player did not remove.
 * Server thread.
 */
public final class RecipeBook {
    /** How an add ended. */
    public enum AddResult {
        /** The recipe is in the book. */
        ADDED,
        /** A recipe with the same id is already in the book; nothing changed. */
        DUPLICATE,
        /** The book is at or over its capacity; nothing changed. */
        FULL,
        /**
         * The recipe is out of what the book saves (inputs, outputs, amounts or priority beyond
         * {@link RecipeChecks#ranges}); nothing changed.
         */
        TOO_LARGE,
        /** A script refused the change ({@code CraftingHooks}); nothing changed. */
        REFUSED
    }

    private final LinkedHashMap<UUID, Recipe> recipes = new LinkedHashMap<>();
    private final List<Tag> kept;
    private final Runnable changed;
    /** Counts the changes, so a network's recipe index knows when to build again. */
    private long version;
    /**
     * Detected recipes whose game recipe is gone, or whose new body the book cannot save (auto-detect): kept, shown as
     * missing, not planned. Not saved.
     */
    private final ObjectOpenHashSet<UUID> missing = new ObjectOpenHashSet<>(0);
    /** The detection generation {@link #missing} and the detected recipes' bodies were last checked against. */
    private int detectGeneration;
    /** The network's preferred machines (finding design, item 4); saved with the recipes. */
    private BookPreferences preferences;

    RecipeBook(KeptList<Recipe> saved, Runnable changed) {
        this(saved, BookPreferences.NONE, changed);
    }

    RecipeBook(KeptList<Recipe> saved, BookPreferences preferences, Runnable changed) {
        for (Recipe recipe : saved.known()) {
            recipes.put(recipe.id(), recipe);
        }
        this.kept = new ArrayList<>(saved.kept());
        this.preferences = preferences;
        this.changed = changed;
    }

    /** The preferred machines; defaults for every list the player did not set. */
    public BookPreferences preferences() {
        return preferences;
    }

    /**
     * Replaces the preferred machines and marks the book's file to be saved. Not a recipe change: the version stays.
     * The caller checks access and what the lists name.
     */
    public void setPreferences(BookPreferences next) {
        if (!next.equals(preferences)) {
            preferences = next;
            changed.run();
        }
    }

    /** Recipes in the book, those kept unread included. */
    public int size() {
        return recipes.size() + kept.size();
    }

    /** Whether the book holds nothing. */
    public boolean isEmpty() {
        return size() == 0;
    }

    /** Changes with every add, update and remove; compare for equality only. */
    public long version() {
        return version;
    }

    /** Saved recipes that do not load now, kept as saved. */
    public int keptCount() {
        return kept.size();
    }

    /** The readable recipes in the order they were added; read-only. */
    public Collection<Recipe> recipes() {
        return Collections.unmodifiableCollection(recipes.values());
    }

    /** The readable recipes the planner may use: all but the detected ones whose game recipe is gone; read-only. */
    public Collection<Recipe> plannable() {
        if (missing.isEmpty()) {
            return recipes();
        }
        List<Recipe> kept = new ArrayList<>(recipes.size());
        for (Recipe recipe : recipes.values()) {
            if (!missing.contains(recipe.id())) {
                kept.add(recipe);
            }
        }
        return Collections.unmodifiableList(kept);
    }

    /** Whether the detected recipe {@code id} lost its game recipe at the last datapack load. */
    public boolean missing(UUID id) {
        return missing.contains(id);
    }

    /**
     * Checks the detected recipes against auto-detection once per datapack load (recipe book design: enabling stores a
     * reference): a recipe whose game recipe still exists takes its current inputs and outputs, keeping its priority,
     * switches and (where they still fit) overrides; one whose game recipe is gone, or whose new body does not
     * {@link #fits fit} the save, stays as it was, marked missing. One comparison when nothing was loaded since the
     * last check. Server thread.
     */
    public void refreshDetected(WorkerRecipeIndex index) {
        int generation = WorkerRecipeIndex.generation();
        if (generation == detectGeneration) {
            return;
        }
        boolean wasMissing = !missing.isEmpty();
        missing.clear();
        for (Recipe recipe : new ArrayList<>(recipes.values())) {
            if (recipe.source() != Recipe.Source.DETECTED || recipe.recipe().isEmpty()
                    || recipe.recipeType().isEmpty()) {
                continue;
            }
            DetectedRecipe found = index.type(recipe.recipeType().get()).byId().get(recipe.recipe().get());
            Recipe fresh = found == null ? null : found.toRecipe(recipe.worker()).orElse(null);
            if (fresh == null) {
                missing.add(recipe.id());
            } else if ((!fresh.inputs().equals(recipe.inputs()) || !fresh.outputs().equals(recipe.outputs())
                    || !fresh.picked().equals(recipe.picked()) || fresh.mode() != recipe.mode())
                    && !update(refreshed(recipe, fresh))) {
                missing.add(recipe.id());
            }
        }
        if (wasMissing || !missing.isEmpty()) {
            version++;
        }
        // Last: the updates above ask for a recheck, which this one is.
        detectGeneration = generation;
    }

    /** A detected recipe came in (enabled, imported, edited): the next refresh checks every detected recipe again. */
    private void recheck(Recipe recipe) {
        if (recipe.source() == Recipe.Source.DETECTED) {
            detectGeneration = 0;
        }
    }

    /** {@code fresh}'s body with {@code old}'s settings; overrides that no longer fit the slots are dropped. */
    private static Recipe refreshed(Recipe old, Recipe fresh) {
        try {
            return new Recipe(old.id(), fresh.mode(), fresh.inputs(), fresh.picked(), fresh.outputs(),
                    fresh.recipeType(), fresh.recipe(), old.worker(), old.priority(), old.enabled(), old.source(),
                    old.substitutes(), old.overrides());
        } catch (IllegalArgumentException e) {
            return new Recipe(old.id(), fresh.mode(), fresh.inputs(), fresh.picked(), fresh.outputs(),
                    fresh.recipeType(), fresh.recipe(), old.worker(), old.priority(), old.enabled(), old.source(),
                    old.substitutes(), Map.of());
        }
    }

    /** The recipe {@code id}, if the book holds it. */
    public Optional<Recipe> get(UUID id) {
        return Optional.ofNullable(recipes.get(id));
    }

    /**
     * Whether the book takes {@code recipe}: it is within the editor's ranges ({@link RecipeChecks#ranges}), which also
     * keep it within what the save format holds ({@link PatternCodecs#MAX_OUTPUTS} outputs, amounts up to
     * {@link PatternCodecs#MAX_AMOUNT}); a recipe the codec refuses would be left out of the save.
     */
    public static boolean fits(Recipe recipe) {
        return RecipeChecks.ranges(recipe) == null;
    }

    /**
     * Adds {@code recipe} unless it does not {@link #fits fit} the save, its id is taken or the book holds
     * {@code capacity} recipes or more.
     */
    AddResult add(Recipe recipe, int capacity) {
        AddResult check = check(recipe, capacity);
        if (check != AddResult.ADDED) {
            return check;
        }
        recipes.put(recipe.id(), recipe);
        recheck(recipe);
        version++;
        changed.run();
        return AddResult.ADDED;
    }

    /** What {@link #add} would answer, without adding: {@code ADDED} when it would take {@code recipe}. */
    AddResult check(Recipe recipe, int capacity) {
        if (!fits(recipe)) {
            return AddResult.TOO_LARGE;
        }
        if (recipes.containsKey(recipe.id())) {
            return AddResult.DUPLICATE;
        }
        return size() >= capacity ? AddResult.FULL : AddResult.ADDED;
    }

    /**
     * Replaces the recipe with {@code recipe}'s id, in its place; false when the book has none or {@code recipe} does
     * not {@link #fits fit} the save.
     */
    boolean update(Recipe recipe) {
        if (!recipes.containsKey(recipe.id()) || !fits(recipe)) {
            return false;
        }
        recipes.put(recipe.id(), recipe);
        recheck(recipe);
        version++;
        changed.run();
        return true;
    }

    /** Removes the recipe {@code id}; false when the book has none. Allowed over capacity, which it helps to fix. */
    boolean remove(UUID id) {
        if (recipes.remove(id) == null) {
            return false;
        }
        missing.remove(id);
        version++;
        changed.run();
        return true;
    }

    /** What the book saves: its readable recipes and the kept ones. */
    KeptList<Recipe> saved() {
        return KeptList.of(new ArrayList<>(recipes.values()), kept);
    }
}
