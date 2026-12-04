package dev.silencebound.maxtech.storage.crafting.book;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * A network's preferred machines (finding design, item 4): per category, the machines in the order the book picks them,
 * best first. A category is a recipe type, with vanilla's cooking types folded into one ({@code smelting}: the furnace,
 * blast furnace, smoker and campfires make the same things). Lists the player never set come from {@link #DEFAULTS}:
 * smelting prefers the blast furnace over the furnace. Kept with the network's Recipe Book and saved with it.
 * Immutable; any thread.
 *
 * @param lists
 *            the lists the player set, by category; a list may be empty (no preference)
 */
public record BookPreferences(Map<ResourceLocation, List<WorkerType>> lists) {
    /** Most machines one category lists. */
    public static final int MAX_LIST = 16;
    /** Most categories a book keeps lists for. */
    public static final int MAX_CATEGORIES = 64;
    /** The rank of a machine a list does not name: after every named one. */
    public static final int UNRANKED = Integer.MAX_VALUE;
    /** The cooking category. */
    public static final ResourceLocation SMELTING = ResourceLocation.withDefaultNamespace("smelting");
    private static final List<ResourceLocation> COOKING = List.of(SMELTING,
            ResourceLocation.withDefaultNamespace("blasting"), ResourceLocation.withDefaultNamespace("smoking"),
            ResourceLocation.withDefaultNamespace("campfire_cooking"));
    /** The lists a new book starts with. */
    public static final Map<ResourceLocation, List<WorkerType>> DEFAULTS = Map.of(SMELTING,
            List.of(machine("blast_furnace"), machine("furnace")));
    /** Nothing set: every list is its default. */
    public static final BookPreferences NONE = new BookPreferences(Map.of());

    public static final Codec<BookPreferences> CODEC = Codec
            .unboundedMap(ResourceLocation.CODEC, RecipeCodecs.WORKER_TYPE.listOf(0, MAX_LIST))
            .xmap(BookPreferences::new, BookPreferences::lists);

    public BookPreferences {
        Map<ResourceLocation, List<WorkerType>> copy = new HashMap<>(lists.size());
        for (Map.Entry<ResourceLocation, List<WorkerType>> entry : lists.entrySet()) {
            copy.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        lists = Map.copyOf(copy);
    }

    private static WorkerType machine(String block) {
        return new WorkerType.Machine(new WorkerType.Target.Block(ResourceLocation.withDefaultNamespace(block)));
    }

    /**
     * The category of recipe type {@code recipeType}: the cooking types share {@link #SMELTING}, others are their own.
     */
    public static ResourceLocation category(ResourceLocation recipeType) {
        return COOKING.contains(recipeType) ? SMELTING : recipeType;
    }

    /** The category of a recipe of {@code recipeType}, if it has a type. */
    public static Optional<ResourceLocation> category(Optional<ResourceLocation> recipeType) {
        return recipeType.map(BookPreferences::category);
    }

    /** The list of {@code category}, best first: the one set, else the default, else empty. */
    public List<WorkerType> list(ResourceLocation category) {
        List<WorkerType> set = lists.get(category);
        if (set != null) {
            return set;
        }
        List<WorkerType> fallback = DEFAULTS.get(category);
        return fallback == null ? List.of() : fallback;
    }

    /** Whether the player set the list of {@code category}. */
    public boolean custom(ResourceLocation category) {
        return lists.containsKey(category);
    }

    /** Where {@code worker} stands in {@code category}'s list, from 0; {@link #UNRANKED} when it is not in it. */
    public int rank(ResourceLocation category, WorkerType worker) {
        List<WorkerType> list = list(category);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).equals(worker)) {
                return i;
            }
        }
        return UNRANKED;
    }

    /** {@link #rank(ResourceLocation, WorkerType)} for a recipe of {@code recipeType}; unranked without a type. */
    public int rank(Optional<ResourceLocation> recipeType, WorkerType worker) {
        return recipeType.isEmpty() ? UNRANKED : rank(category(recipeType.get()), worker);
    }

    /**
     * These preferences with {@code category}'s list set to {@code list} (duplicates dropped, cut to
     * {@link #MAX_LIST}), or back to its default when {@code list} is {@link Optional#empty()}. Empty when a new
     * category would pass {@link #MAX_CATEGORIES}.
     */
    public Optional<BookPreferences> with(ResourceLocation category, Optional<List<WorkerType>> list) {
        Map<ResourceLocation, List<WorkerType>> next = new HashMap<>(lists);
        if (list.isEmpty()) {
            next.remove(category);
            return Optional.of(new BookPreferences(next));
        }
        List<WorkerType> kept = new ArrayList<>(Math.min(list.get().size(), MAX_LIST));
        for (WorkerType worker : list.get()) {
            if (kept.size() < MAX_LIST && !kept.contains(worker)) {
                kept.add(worker);
            }
        }
        if (kept.equals(DEFAULTS.get(category))) {
            next.remove(category);
        } else {
            next.put(category, kept);
        }
        if (next.size() > MAX_CATEGORIES) {
            return Optional.empty();
        }
        return Optional.of(new BookPreferences(next));
    }

    /** Whether nothing is set. */
    public boolean isEmpty() {
        return lists.isEmpty();
    }
}
