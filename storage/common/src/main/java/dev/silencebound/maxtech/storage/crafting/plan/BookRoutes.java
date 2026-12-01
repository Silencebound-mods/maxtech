package dev.silencebound.maxtech.storage.crafting.plan;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternReturns;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternTable;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeIndex;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import org.jspecify.annotations.Nullable;

/**
 * The routes of one plan (recipe book PR 4): for each key the Recipe Book's recipes making it and the providers'
 * patterns, in the order the planner tries them. Highest priority first; at equal priority book recipes go before
 * providers' patterns (providers are removed later), and book recipes keep the {@link RecipeIndex}'s order. A key's
 * routes are worked out the first time the planner asks for them, so a plan converts only the recipes its tree touches,
 * whatever the book's size.
 *
 * <p>
 * Substitutes resolve here, into the planner's candidate list per input: a pinned slot takes its pin, a slot opened to
 * a tag takes the stored keys of the tag; otherwise, with the recipe's switch for the slot's kind on, a tag input takes
 * the stored keys of its tag and an exact input the stored keys sharing a tag with it, and with the switch off only the
 * picked key. The picked key always comes first, so a shortfall names it. The planner then takes the candidate the
 * stock holds most of, and the plan's steps (and so its reservations) name the key it took.
 *
 * <p>
 * Book recipes get pattern ids from {@code firstId} on, in the order they are converted, and their patterns and recipes
 * are kept for the result. A generator recipe plans as a {@link PlanTree#GENERATOR generator} step. Not thread-safe:
 * one instance serves one plan on its worker thread.
 */
final class BookRoutes implements Function<KindKey<?>, List<Planner.Pattern<KindKey<?>>>> {
    private final RecipeIndex index;
    private final Object2LongMap<KindKey<?>> stock;
    private final Map<KindKey<?>, List<Planner.Pattern<KindKey<?>>>> providers;
    private final ToIntFunction<Planner.Pattern<KindKey<?>>> providerPriority;
    private final int firstId;
    private final Object2ObjectOpenHashMap<KindKey<?>, List<Planner.Pattern<KindKey<?>>>> routes = new Object2ObjectOpenHashMap<>();
    private final ObjectArrayList<CraftingPattern> patterns = new ObjectArrayList<>();
    private final ObjectArrayList<Recipe> recipes = new ObjectArrayList<>();
    /** Stored keys per tag, worked out once per plan. */
    private final Object2ObjectOpenHashMap<TagKey<?>, List<KindKey<?>>> tagged = new Object2ObjectOpenHashMap<>();
    /** Stored keys sharing a tag with a key, worked out once per plan. */
    private final Object2ObjectOpenHashMap<KindKey<?>, List<KindKey<?>>> related = new Object2ObjectOpenHashMap<>();

    BookRoutes(RecipeIndex index, Object2LongMap<KindKey<?>> stock,
            Map<KindKey<?>, List<Planner.Pattern<KindKey<?>>>> providers,
            ToIntFunction<Planner.Pattern<KindKey<?>>> providerPriority, int firstId) {
        this.index = index;
        this.stock = stock;
        this.providers = providers;
        this.providerPriority = providerPriority;
        this.firstId = firstId;
    }

    @Override
    public List<Planner.Pattern<KindKey<?>>> apply(KindKey<?> key) {
        List<Planner.Pattern<KindKey<?>>> known = routes.get(key);
        if (known == null) {
            known = merge(key);
            routes.put(key, known);
        }
        return known;
    }

    /** The book recipes the routes converted so far, by pattern id minus {@code firstId}. */
    List<Recipe> recipes() {
        return recipes;
    }

    /** The patterns of {@link #recipes()}, at the same index. */
    List<CraftingPattern> patterns() {
        return patterns;
    }

    private List<Planner.Pattern<KindKey<?>>> merge(KindKey<?> key) {
        List<Planner.Pattern<KindKey<?>>> theirs = providers.getOrDefault(key, List.of());
        List<Recipe> book = index.recipesFor(key);
        if (book.isEmpty()) {
            return theirs;
        }
        List<Planner.Pattern<KindKey<?>>> merged = new ArrayList<>(book.size() + theirs.size());
        int p = 0;
        for (int b = 0; b < book.size(); b++) {
            Recipe recipe = book.get(b);
            while (p < theirs.size() && providerPriority.applyAsInt(theirs.get(p)) > recipe.priority()) {
                merged.add(theirs.get(p++));
            }
            merged.add(convert(recipe));
        }
        while (p < theirs.size()) {
            merged.add(theirs.get(p++));
        }
        return merged;
    }

    private Planner.Pattern<KindKey<?>> convert(Recipe recipe) {
        PatternOutput main = recipe.mainOutput();
        if (recipe.worker() instanceof WorkerType.Generator) {
            // Generator steps make one unit per craft, as generator providers' do.
            return new Planner.Pattern<>(PlanTree.GENERATOR, main.key(), 1, 1f, List.of(), List.of());
        }
        CraftingPattern pattern = pattern(recipe);
        int id = firstId + patterns.size();
        patterns.add(pattern);
        recipes.add(recipe);
        List<Planner.Input<KindKey<?>>> inputs = new ArrayList<>(recipe.inputs().size());
        @Nullable
        List<Planner.Remainder<KindKey<?>>> remainders = null;
        boolean leaves = PatternTable.hasRemainders(pattern);
        for (int i = 0; i < recipe.inputs().size(); i++) {
            List<KindKey<?>> candidates = candidates(recipe, i);
            boolean returned = PatternReturns.returned(pattern, i);
            inputs.add(new Planner.Input<>(candidates, recipe.inputs().get(i).amount(), returned));
            if (!returned && leaves) {
                Planner.Remainder<KindKey<?>> remainder = CraftingPlanner.remainder(candidates.getFirst(),
                        recipe.inputs().get(i).amount());
                if (remainder != null) {
                    if (remainders == null) {
                        remainders = new ArrayList<>(1);
                    }
                    remainders.add(remainder);
                }
            }
        }
        return new Planner.Pattern<>(id, main.key(), main.amount(), main.chance(), inputs,
                remainders == null ? List.of() : remainders);
    }

    /** The pattern a book recipe runs as, for the job; a recipe of a Crafter table names its table's recipe type. */
    static CraftingPattern pattern(Recipe recipe) {
        return switch (recipe.mode()) {
            case PROCESSING -> new CraftingPattern(CraftingPattern.Kind.PROCESSING, recipe.inputs(), recipe.outputs(),
                    recipe.recipeType(), recipe.recipe());
            case CRAFTING -> new CraftingPattern(CraftingPattern.Kind.CRAFTING, recipe.inputs(), recipe.outputs(),
                    Optional.of(PatternTable.CRAFTING.recipeType()), recipe.recipe());
            case SMITHING -> new CraftingPattern(CraftingPattern.Kind.CRAFTING, recipe.inputs(), recipe.outputs(),
                    Optional.of(PatternTable.SMITHING.recipeType()), recipe.recipe());
            case STONECUTTING -> new CraftingPattern(CraftingPattern.Kind.CRAFTING, recipe.inputs(), recipe.outputs(),
                    Optional.of(PatternTable.STONECUTTING.recipeType()), recipe.recipe());
        };
    }

    /** The keys input {@code slot} of {@code recipe} may take, its picked key first. */
    List<KindKey<?>> candidates(Recipe recipe, int slot) {
        KindKey<?> picked = recipe.picked().get(slot);
        Recipe.SlotOverride override = recipe.overrides().get(slot);
        if (override instanceof Recipe.SlotOverride.PinExact pin) {
            return List.of(pin.key());
        }
        if (override instanceof Recipe.SlotOverride.OpenTag open) {
            if (inTag(picked, open.tag())) {
                return withPicked(picked, tagged(open.tag()));
            }
            List<KindKey<?>> stored = tagged(open.tag());
            // The picked key is not in the tag: a shortfall names the tag's first entry instead.
            return stored.isEmpty() ? List.of(firstOf(open.tag()).orElse(picked)) : stored;
        }
        boolean open = picked.kind() == ResourceKinds.ITEM
                ? recipe.substitutes().items()
                : picked.kind() == ResourceKinds.FLUID && recipe.substitutes().fluids();
        if (!open) {
            return List.of(picked);
        }
        PatternIngredient ingredient = recipe.inputs().get(slot).ingredient();
        if (ingredient instanceof PatternIngredient.ItemTag tag) {
            return withPicked(picked, tagged(tag.tag()));
        }
        if (ingredient instanceof PatternIngredient.FluidTag tag) {
            return withPicked(picked, tagged(tag.tag()));
        }
        return withPicked(picked, related(picked));
    }

    /** {@code picked} followed by {@code others} without it. */
    private static List<KindKey<?>> withPicked(KindKey<?> picked, List<KindKey<?>> others) {
        List<KindKey<?>> out = new ArrayList<>(others.size() + 1);
        out.add(picked);
        for (int i = 0; i < others.size(); i++) {
            if (!others.get(i).equals(picked)) {
                out.add(others.get(i));
            }
        }
        return out;
    }

    private List<KindKey<?>> tagged(TagKey<?> tag) {
        List<KindKey<?>> known = tagged.get(tag);
        if (known == null) {
            known = new ArrayList<>();
            for (KindKey<?> stored : stock.keySet()) {
                if (inTag(stored, tag)) {
                    known.add(stored);
                }
            }
            tagged.put(tag, known);
        }
        return known;
    }

    private List<KindKey<?>> related(KindKey<?> key) {
        List<KindKey<?>> known = related.get(key);
        if (known == null) {
            List<TagKey<?>> tags = tagsOf(key);
            known = new ArrayList<>();
            if (!tags.isEmpty()) {
                for (KindKey<?> stored : stock.keySet()) {
                    for (int i = 0; i < tags.size(); i++) {
                        if (inTag(stored, tags.get(i))) {
                            known.add(stored);
                            break;
                        }
                    }
                }
            }
            related.put(key, known);
        }
        return known;
    }

    /** The first entry of an item or fluid tag, if it has one. */
    private static Optional<KindKey<?>> firstOf(TagKey<?> tag) {
        if (tag.isFor(Registries.ITEM)) {
            for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(itemTag(tag))) {
                return Optional.of(new KindKey<>(ResourceKinds.ITEM, ItemKey.of(holder.value())));
            }
        } else if (tag.isFor(Registries.FLUID)) {
            for (Holder<Fluid> holder : BuiltInRegistries.FLUID.getTagOrEmpty(fluidTag(tag))) {
                return Optional.of(new KindKey<>(ResourceKinds.FLUID, FluidKey.of(holder.value())));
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

    /** The tags of an item or fluid key; empty for other kinds. */
    private static List<TagKey<?>> tagsOf(KindKey<?> key) {
        List<TagKey<?>> tags = new ArrayList<>();
        if (key.key() instanceof ItemKey item) {
            for (Iterator<TagKey<Item>> it = item.item().builtInRegistryHolder().tags().iterator(); it.hasNext();) {
                tags.add(it.next());
            }
        } else if (key.key() instanceof FluidKey fluid) {
            for (Iterator<TagKey<Fluid>> it = fluid.fluid().builtInRegistryHolder().tags().iterator(); it.hasNext();) {
                tags.add(it.next());
            }
        }
        return tags;
    }

    /** Whether the item or fluid {@code key} is in {@code tag}; false for a tag of the other registry. */
    static boolean inTag(KindKey<?> key, TagKey<?> tag) {
        if (key.key() instanceof ItemKey item) {
            return tag.isFor(Registries.ITEM) && item.item().builtInRegistryHolder().is(itemTag(tag));
        }
        if (key.key() instanceof FluidKey fluid) {
            return tag.isFor(Registries.FLUID) && fluid.fluid().builtInRegistryHolder().is(fluidTag(tag));
        }
        return false;
    }
}
