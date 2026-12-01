package dev.silencebound.maxtech.storage.crafting.library;

import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.save.KeptList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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
        FULL
    }

    private final LinkedHashMap<UUID, Recipe> recipes = new LinkedHashMap<>();
    private final List<Tag> kept;
    private final Runnable changed;
    /** Counts the changes, so a network's recipe index knows when to build again. */
    private long version;

    RecipeBook(KeptList<Recipe> saved, Runnable changed) {
        for (Recipe recipe : saved.known()) {
            recipes.put(recipe.id(), recipe);
        }
        this.kept = new ArrayList<>(saved.kept());
        this.changed = changed;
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

    /** The recipe {@code id}, if the book holds it. */
    public Optional<Recipe> get(UUID id) {
        return Optional.ofNullable(recipes.get(id));
    }

    /** Adds {@code recipe} unless its id is taken or the book holds {@code capacity} recipes or more. */
    AddResult add(Recipe recipe, int capacity) {
        if (recipes.containsKey(recipe.id())) {
            return AddResult.DUPLICATE;
        }
        if (size() >= capacity) {
            return AddResult.FULL;
        }
        recipes.put(recipe.id(), recipe);
        version++;
        changed.run();
        return AddResult.ADDED;
    }

    /** Replaces the recipe with {@code recipe}'s id, in its place; false when the book has none. */
    boolean update(Recipe recipe) {
        if (!recipes.containsKey(recipe.id())) {
            return false;
        }
        recipes.put(recipe.id(), recipe);
        version++;
        changed.run();
        return true;
    }

    /** Removes the recipe {@code id}; false when the book has none. Allowed over capacity, which it helps to fix. */
    boolean remove(UUID id) {
        if (recipes.remove(id) == null) {
            return false;
        }
        version++;
        changed.run();
        return true;
    }

    /** What the book saves: its readable recipes and the kept ones. */
    KeptList<Recipe> saved() {
        return KeptList.of(new ArrayList<>(recipes.values()), kept);
    }
}
