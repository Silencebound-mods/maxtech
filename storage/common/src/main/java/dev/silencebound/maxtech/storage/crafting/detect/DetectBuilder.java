package dev.silencebound.maxtech.storage.crafting.detect;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import net.neoforged.neoforge.fluids.crafting.TagFluidIngredient;
import org.jspecify.annotations.Nullable;

/**
 * Collects one detected recipe's inputs and outputs from a game recipe's ingredients. An item ingredient of one tag
 * keeps its tag, anything else becomes its first item; empty ingredients are left out, as the empty slots of a recipe.
 * An ingredient that matches nothing, or an input of a kind the network cannot hold, marks the recipe as blocked or
 * unreadable. Readers use one builder per recipe; reload or neighbour-change time only, never per tick.
 */
public final class DetectBuilder {
    private final List<PatternInput> inputs = new ArrayList<>(4);
    private final List<StoredKey<?>> picked = new ArrayList<>(4);
    private final List<PatternOutput> outputs = new ArrayList<>(2);
    private boolean unreadable;
    private @Nullable DetectReason blocked;

    /** Adds {@code count} of an item ingredient; an empty ingredient adds nothing, one matching no item spoils it. */
    public DetectBuilder item(Ingredient ingredient, long count) {
        return item(ingredient, count, false);
    }

    /** As {@link #item(Ingredient, long)}; a {@code returned} input (a catalyst) comes back out of the machine. */
    public DetectBuilder item(Ingredient ingredient, long count, boolean returned) {
        if (ingredient.isEmpty()) {
            return this;
        }
        ItemStack[] items = ingredient.getItems();
        if (items.length == 0 || items[0].isEmpty() || count < 1) {
            unreadable = true;
            return this;
        }
        StoredKey<?> first = StorageKeys.of(ItemKey.of(items[0]));
        PatternIngredient kept = new PatternIngredient.Exact(first);
        if (!ingredient.isCustom() && ingredient.getValues().length == 1
                && ingredient.getValues()[0] instanceof Ingredient.TagValue(TagKey<Item> tag)) {
            kept = new PatternIngredient.ItemTag(tag);
        }
        return input(kept, first, count, returned);
    }

    /** Adds {@code count} of exactly {@code stack}'s item and components; an empty stack spoils the recipe. */
    public DetectBuilder item(ItemStack stack, long count) {
        if (stack.isEmpty() || count < 1) {
            unreadable = true;
            return this;
        }
        StoredKey<?> key = StorageKeys.of(ItemKey.of(stack));
        return input(new PatternIngredient.Exact(key), key, count, false);
    }

    /** Adds a fluid ingredient: a tag keeps its tag, anything else becomes its first fluid. */
    public DetectBuilder fluid(SizedFluidIngredient ingredient) {
        FluidStack[] fluids = ingredient.getFluids();
        if (fluids.length == 0 || fluids[0].isEmpty() || ingredient.amount() < 1) {
            unreadable = true;
            return this;
        }
        StoredKey<?> first = StorageKeys.of(FluidKey.of(fluids[0].getFluid(), fluids[0].getComponentsPatch()));
        PatternIngredient kept = ingredient.ingredient() instanceof TagFluidIngredient tag
                ? new PatternIngredient.FluidTag(tag.tag())
                : new PatternIngredient.Exact(first);
        return input(kept, first, ingredient.amount(), false);
    }

    /** Adds {@code amount} of exactly {@code key}, for kinds without an ingredient type here (chemicals). */
    public DetectBuilder exact(StoredKey<?> key, long amount) {
        if (amount < 1) {
            unreadable = true;
            return this;
        }
        return input(new PatternIngredient.Exact(key), key, amount, false);
    }

    /** Marks the recipe as one that can never run, for {@code reason}; its inputs so far stay for the book to show. */
    public DetectBuilder blocked(DetectReason reason) {
        if (blocked == null) {
            blocked = reason;
        }
        return this;
    }

    /** Marks the recipe as one this reader cannot read; {@link #build} gives null. */
    public DetectBuilder unreadable() {
        unreadable = true;
        return this;
    }

    /** Adds an output of {@code stack}'s count; an empty stack is left out. */
    public DetectBuilder output(ItemStack stack) {
        return output(stack, 1f);
    }

    /** Adds an output of {@code stack}'s count made with {@code chance} (1 for always). */
    public DetectBuilder output(ItemStack stack, float chance) {
        if (!stack.isEmpty()) {
            outputs.add(new PatternOutput(StorageKeys.of(ItemKey.of(stack)), stack.getCount(), clamp(chance)));
        }
        return this;
    }

    /** Adds an output of {@code stack}'s amount; an empty stack is left out. */
    public DetectBuilder output(FluidStack stack) {
        if (!stack.isEmpty()) {
            outputs.add(new PatternOutput(StorageKeys.of(FluidKey.of(stack.getFluid(), stack.getComponentsPatch())),
                    stack.getAmount(), 1f));
        }
        return this;
    }

    /** Adds {@code amount} of {@code key} as an output. */
    public DetectBuilder output(StoredKey<?> key, long amount) {
        if (amount > 0) {
            outputs.add(new PatternOutput(key, amount, 1f));
        }
        return this;
    }

    /**
     * The detected recipe, or null when it is unreadable, has no output, or (unless blocked) no input: such a recipe is
     * left out of the index.
     */
    public @Nullable DetectedRecipe build(ResourceLocation id, ResourceLocation type, Recipe.Mode mode) {
        if (unreadable || outputs.isEmpty() || (inputs.isEmpty() && blocked == null)) {
            return null;
        }
        if ((mode == Recipe.Mode.SMITHING && inputs.size() != 3)
                || (mode == Recipe.Mode.STONECUTTING && inputs.size() != 1)) {
            return null;
        }
        if (outputs.size() > PatternCodecs.MAX_OUTPUTS) {
            // Listed greyed with the first outputs only: a book recipe and the book's payloads hold no more.
            blocked(DetectReason.TOO_MANY_OUTPUTS);
            return new DetectedRecipe(id, type, mode, inputs, picked, outputs.subList(0, PatternCodecs.MAX_OUTPUTS),
                    blocked);
        }
        return new DetectedRecipe(id, type, mode, inputs, picked, outputs, blocked);
    }

    private DetectBuilder input(PatternIngredient ingredient, StoredKey<?> key, long amount, boolean returned) {
        inputs.add(new PatternInput(ingredient, amount, Optional.empty(), returned));
        picked.add(key);
        return this;
    }

    private static float clamp(float chance) {
        return chance <= 0f || chance >= 1f ? 1f : chance;
    }
}
