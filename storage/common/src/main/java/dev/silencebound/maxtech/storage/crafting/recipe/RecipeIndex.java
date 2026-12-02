package dev.silencebound.maxtech.storage.crafting.recipe;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * The recipes a network plans with, by main output (recipe book design, "Planner changes"): the enabled recipes of its
 * book (and of linked networks' books) whose worker type some worker on the network or a linked one runs. Each output's
 * list is in planning order: highest priority first, and among equal priorities the order of the books, then the order
 * the recipes were added. Immutable once built; safe on any thread. Built by {@link NetworkRecipes} after a change
 * only.
 */
public final class RecipeIndex {
    /** No recipes. */
    public static final RecipeIndex EMPTY = new RecipeIndex(new Object2ObjectOpenHashMap<>(), 0);
    private static final Comparator<Recipe> BY_PRIORITY = Comparator.comparingInt(Recipe::priority).reversed();

    private final Object2ObjectOpenHashMap<StoredKey<?>, List<Recipe>> byOutput;
    private final int size;

    private RecipeIndex(Object2ObjectOpenHashMap<StoredKey<?>, List<Recipe>> byOutput, int size) {
        this.byOutput = byOutput;
        this.size = size;
    }

    /**
     * Indexes {@code books}' recipes, the first book's first at equal priority. A recipe is left out when it is
     * disabled, when no worker in {@code workers} runs its worker type, or when the network cannot store its main
     * output.
     */
    public static RecipeIndex build(List<? extends Collection<Recipe>> books, List<Worker> workers) {
        Object2ObjectOpenHashMap<StoredKey<?>, List<Recipe>> byOutput = new Object2ObjectOpenHashMap<>();
        Object2BooleanOpenHashMap<WorkerType> runnable = new Object2BooleanOpenHashMap<>();
        int size = 0;
        for (int b = 0; b < books.size(); b++) {
            for (Recipe recipe : books.get(b)) {
                StoredKey<?> output = recipe.mainOutput().key();
                if (!recipe.enabled() || !StorageKeys.storable(output) || !runs(recipe.worker(), workers, runnable)) {
                    continue;
                }
                List<Recipe> list = byOutput.get(output);
                if (list == null) {
                    list = new ObjectArrayList<>(1);
                    byOutput.put(output, list);
                }
                list.add(recipe);
                size++;
            }
        }
        for (var entry : byOutput.object2ObjectEntrySet()) {
            List<Recipe> list = entry.getValue();
            // List.sort is stable: equal priorities keep book order.
            list.sort(BY_PRIORITY);
            entry.setValue(Collections.unmodifiableList(list));
        }
        return new RecipeIndex(byOutput, size);
    }

    private static boolean runs(WorkerType type, List<Worker> workers, Object2BooleanOpenHashMap<WorkerType> runnable) {
        if (runnable.containsKey(type)) {
            return runnable.getBoolean(type);
        }
        boolean runs = false;
        for (int i = 0; i < workers.size() && !runs; i++) {
            runs = workers.get(i).runs(type);
        }
        runnable.put(type, runs);
        return runs;
    }

    /** The recipes making {@code key} as their main output, in planning order; empty for none. Allocation-free. */
    public List<Recipe> recipesFor(StoredKey<?> key) {
        List<Recipe> list = byOutput.get(key);
        return list == null ? List.of() : list;
    }

    /** Every main output some recipe makes; read-only. */
    public Set<StoredKey<?>> outputs() {
        return Collections.unmodifiableSet(byOutput.keySet());
    }

    /** Recipes indexed. */
    public int size() {
        return size;
    }

    /** Whether no recipe is indexed. */
    public boolean isEmpty() {
        return size == 0;
    }
}
