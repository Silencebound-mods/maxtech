package dev.silencebound.maxtech.storage.crafting.plan;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternReturns;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternTable;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeIndex;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipePatterns;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import org.jspecify.annotations.Nullable;

/**
 * The routes of one plan (recipe book PR 4): for each key the Recipe Book's recipes making it and, when a generator
 * makes it, one generator route, in the order the planner tries them. Highest priority first; at equal priority the
 * generator goes first (owner decision 2026-10-10: it never runs short) and book recipes keep the {@link RecipeIndex}'s
 * order, which is book order (owner 2026-12-02). A key's routes are worked out the first time the planner asks for
 * them, so a plan converts only the recipes its tree touches, whatever the book's size.
 *
 * <p>
 * Substitutes resolve here, into the planner's candidate list per input: a pinned slot takes its pin, a slot opened to
 * a tag takes the stored keys of the tag; otherwise only the picked key, unless the recipe's switch for the slot's kind
 * is on and the recipe was taken from a game recipe ({@link Recipe#recipe()}): then a tag input, which is what that
 * recipe's ingredient allows, takes the stored keys of its tag (owner 2026-12-01: alternatives only from the source
 * recipe's ingredient, never from the picked key's own tags). The picked key always comes first, so a shortfall names
 * it. The planner then takes the candidate the stock holds most of, and the plan's steps (and so its reservations) name
 * the key it took.
 *
 * <p>
 * Book recipes get pattern ids from 0 on, in the order they are converted, and their patterns and recipes are kept for
 * the result. A generator recipe and a generator route plan as a {@link PlanTree#GENERATOR generator} step. Not
 * thread-safe: one instance serves one plan on its worker thread.
 */
final class BookRoutes implements Function<StoredKey<?>, List<Planner.Pattern<StoredKey<?>>>> {
    private final RecipeIndex index;
    private final Object2LongMap<StoredKey<?>> stock;
    /** Keys generators make, with their highest priority; read-only. */
    private final Object2IntMap<StoredKey<?>> generators;
    private final Object2ObjectOpenHashMap<StoredKey<?>, List<Planner.Pattern<StoredKey<?>>>> routes = new Object2ObjectOpenHashMap<>();
    private final ObjectArrayList<CraftingPattern> patterns = new ObjectArrayList<>();
    private final ObjectArrayList<Recipe> recipes = new ObjectArrayList<>();
    /** Stored keys per tag, worked out once per plan. */
    private final Object2ObjectOpenHashMap<TagKey<?>, List<StoredKey<?>>> tagged = new Object2ObjectOpenHashMap<>();

    BookRoutes(RecipeIndex index, Object2LongMap<StoredKey<?>> stock, Object2IntMap<StoredKey<?>> generators) {
        this.index = index;
        this.stock = stock;
        this.generators = generators;
    }

    @Override
    public List<Planner.Pattern<StoredKey<?>>> apply(StoredKey<?> key) {
        List<Planner.Pattern<StoredKey<?>>> known = routes.get(key);
        if (known == null) {
            known = merge(key);
            routes.put(key, known);
        }
        return known;
    }

    /** The book recipes the routes converted so far, by pattern id. */
    List<Recipe> recipes() {
        return recipes;
    }

    /** The patterns of {@link #recipes()}, at the same index. */
    List<CraftingPattern> patterns() {
        return patterns;
    }

    private List<Planner.Pattern<StoredKey<?>>> merge(StoredKey<?> key) {
        List<Recipe> book = index.recipesFor(key);
        boolean generated = generators.containsKey(key);
        if (book.isEmpty() && !generated) {
            return List.of();
        }
        List<Planner.Pattern<StoredKey<?>>> merged = new ArrayList<>(book.size() + 1);
        int generatorPriority = generated ? generators.getInt(key) : 0;
        for (int b = 0; b < book.size(); b++) {
            Recipe recipe = book.get(b);
            if (generated && generatorPriority >= recipe.priority()) {
                merged.add(generator(key));
                generated = false;
            }
            merged.add(convert(recipe));
        }
        if (generated) {
            merged.add(generator(key));
        }
        return merged;
    }

    /** A generator step makes one unit per craft and has no inputs. */
    private static Planner.Pattern<StoredKey<?>> generator(StoredKey<?> key) {
        return new Planner.Pattern<>(PlanTree.GENERATOR, key, 1, 1f, List.of(), List.of());
    }

    private Planner.Pattern<StoredKey<?>> convert(Recipe recipe) {
        PatternOutput main = recipe.mainOutput();
        if (recipe.worker() instanceof WorkerType.Generator) {
            // Generator steps make one unit per craft, as generator providers' do.
            return new Planner.Pattern<>(PlanTree.GENERATOR, main.key(), 1, 1f, List.of(), List.of());
        }
        CraftingPattern pattern = pattern(recipe);
        int id = patterns.size();
        patterns.add(pattern);
        recipes.add(recipe);
        List<Planner.Input<StoredKey<?>>> inputs = new ArrayList<>(recipe.inputs().size());
        boolean leaves = PatternTable.hasRemainders(pattern);
        for (int i = 0; i < recipe.inputs().size(); i++) {
            List<StoredKey<?>> candidates = candidates(recipe, i);
            boolean returned = PatternReturns.returned(pattern, i);
            long amount = recipe.inputs().get(i).amount();
            inputs.add(new Planner.Input<>(candidates, amount, returned,
                    !returned && leaves ? remainders(candidates, amount) : List.of()));
        }
        return new Planner.Pattern<>(id, main.key(), main.amount(), main.chance(), inputs, List.of());
    }

    /**
     * What each candidate leaves per craft (a bucket from a water bucket), at the candidate's index, amount 0 for
     * nothing; empty when none leaves anything.
     */
    private static List<Planner.Remainder<StoredKey<?>>> remainders(List<StoredKey<?>> candidates, long amount) {
        @Nullable
        List<Planner.Remainder<StoredKey<?>>> out = null;
        for (int c = 0; c < candidates.size(); c++) {
            Planner.Remainder<StoredKey<?>> remainder = CraftingPlanner.remainder(candidates.get(c), amount);
            if (remainder != null && out == null) {
                out = new ArrayList<>(candidates.size());
                for (int k = 0; k < c; k++) {
                    out.add(new Planner.Remainder<>(candidates.get(k), 0));
                }
            }
            if (out != null) {
                out.add(remainder != null ? remainder : new Planner.Remainder<>(candidates.get(c), 0));
            }
        }
        return out == null ? List.of() : out;
    }

    /** The pattern a book recipe runs as, for the job. */
    static CraftingPattern pattern(Recipe recipe) {
        return RecipePatterns.of(recipe);
    }

    /** The keys input {@code slot} of {@code recipe} may take, its picked key first. */
    List<StoredKey<?>> candidates(Recipe recipe, int slot) {
        StoredKey<?> picked = recipe.picked().get(slot);
        Recipe.SlotOverride override = recipe.overrides().get(slot);
        if (override instanceof Recipe.SlotOverride.PinExact pin) {
            return List.of(pin.key());
        }
        if (override instanceof Recipe.SlotOverride.OpenTag open) {
            if (inTag(picked, open.tag())) {
                return withPicked(picked, tagged(open.tag()));
            }
            List<StoredKey<?>> stored = tagged(open.tag());
            // The picked key is not in the tag: a shortfall names the tag's first entry instead.
            return stored.isEmpty() ? List.of(firstOf(open.tag()).orElse(picked)) : stored;
        }
        boolean open = picked.type() == ResourceTypes.ITEM
                ? recipe.substitutes().items()
                : picked.type() == ResourceTypes.FLUID && recipe.substitutes().fluids();
        if (!open || recipe.recipe().isEmpty()) {
            return List.of(picked);
        }
        PatternIngredient ingredient = recipe.inputs().get(slot).ingredient();
        if (ingredient instanceof PatternIngredient.ItemTag tag) {
            return withPicked(picked, tagged(tag.tag()));
        }
        if (ingredient instanceof PatternIngredient.FluidTag tag) {
            return withPicked(picked, tagged(tag.tag()));
        }
        return List.of(picked);
    }

    /** {@code picked} followed by {@code others} without it. */
    private static List<StoredKey<?>> withPicked(StoredKey<?> picked, List<StoredKey<?>> others) {
        List<StoredKey<?>> out = new ArrayList<>(others.size() + 1);
        out.add(picked);
        for (int i = 0; i < others.size(); i++) {
            if (!others.get(i).equals(picked)) {
                out.add(others.get(i));
            }
        }
        return out;
    }

    private List<StoredKey<?>> tagged(TagKey<?> tag) {
        List<StoredKey<?>> known = tagged.get(tag);
        if (known == null) {
            known = new ArrayList<>();
            for (StoredKey<?> stored : stock.keySet()) {
                if (inTag(stored, tag)) {
                    known.add(stored);
                }
            }
            tagged.put(tag, known);
        }
        return known;
    }

    /** The first entry of an item or fluid tag, if it has one. */
    private static Optional<StoredKey<?>> firstOf(TagKey<?> tag) {
        if (tag.isFor(Registries.ITEM)) {
            for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(itemTag(tag))) {
                return Optional.of(new StoredKey<>(ResourceTypes.ITEM, ItemKey.of(holder.value())));
            }
        } else if (tag.isFor(Registries.FLUID)) {
            for (Holder<Fluid> holder : BuiltInRegistries.FLUID.getTagOrEmpty(fluidTag(tag))) {
                return Optional.of(new StoredKey<>(ResourceTypes.FLUID, FluidKey.of(holder.value())));
            }
        }
        return Optional.empty();
    }

    // Only called after the registry check.
    @SuppressWarnings("unchecked")
    private static TagKey<Item> itemTag(TagKey<?> tag) {
        return (TagKey<Item>) tag;
    }

    // Only called after the registry check.
    @SuppressWarnings("unchecked")
    private static TagKey<Fluid> fluidTag(TagKey<?> tag) {
        return (TagKey<Fluid>) tag;
    }

    /** Whether the item or fluid {@code key} is in {@code tag}; false for a tag of the other registry. */
    static boolean inTag(StoredKey<?> key, TagKey<?> tag) {
        if (key.key() instanceof ItemKey item) {
            return tag.isFor(Registries.ITEM) && item.item().builtInRegistryHolder().is(itemTag(tag));
        }
        if (key.key() instanceof FluidKey fluid) {
            return tag.isFor(Registries.FLUID) && fluid.fluid().builtInRegistryHolder().is(fluidTag(tag));
        }
        return false;
    }
}
