package dev.silencebound.maxtech.storage.crafting.book;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternTable;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTransfer;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.shim.SmithingParts;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * A recipe viewer's recipe as a new editor draft (batch C, commit 2: JEI's and REI's "+" on the terminal fill an open
 * draft; nothing is saved until Save). A crafting recipe comes as nine cells of acceptable stacks; any other as inputs
 * and outputs in order, with the recipe type and id when the viewer knows them. Stonecutter and smithing-table recipes
 * become those modes, anything else a processing recipe of the machines that run its recipe type. The draft keeps the
 * previous draft's priority and switches. Pure apart from recipe and tag lookups.
 */
public final class DraftFill {
    private DraftFill() {
    }

    /**
     * {@code base} as a new crafting recipe of {@code cells} (nine, row by row, each the stacks acceptable there, the
     * shown one first): each filled cell holds its first stack, with the item tag whose contents are exactly the cell's
     * stacks; the output comes from the game recipe.
     */
    public static RecipeDraft crafting(RecipeDraft base, List<List<ItemStack>> cells, Level level) {
        RecipeDraft draft = base.asNew().withMode(Recipe.Mode.CRAFTING).cleared().withWorker(Optional.empty());
        for (int i = 0; i < RecipeDraft.GRID && i < cells.size(); i++) {
            List<ItemStack> candidates = cells.get(i);
            if (!candidates.isEmpty() && !candidates.getFirst().isEmpty()) {
                ItemStack shown = candidates.getFirst();
                Optional<PatternIngredient> tag = tagOf(candidates).map(PatternIngredient.ItemTag::new);
                draft = draft.withInput(i, new RecipeDraft.Slot(StorageKeys.of(ItemKey.of(shown.copyWithCount(1))), 1,
                        tag, Optional.empty(), false));
            }
        }
        return draft.refreshed(level);
    }

    /**
     * {@code base} as a new recipe of any other viewer recipe: a stonecutter or smithing-table recipe as that mode,
     * else a processing recipe with at most {@link RecipeDraft#MAX_INPUTS} inputs and {@link RecipeDraft#MAX_OUTPUTS}
     * outputs (chances kept) whose worker type is any machine running {@code recipeType}, when known.
     */
    public static RecipeDraft transfer(RecipeDraft base, Optional<ResourceLocation> recipeType,
            Optional<ResourceLocation> recipe, List<PatternTransfer.Entry> inputs, List<PatternTransfer.Entry> outputs,
            Level level) {
        RecipeDraft fresh = base.asNew().cleared();
        if (recipeType.isPresent() && recipeType.get().equals(PatternTable.STONECUTTING.recipeType())) {
            return table(fresh, Recipe.Mode.STONECUTTING, recipe, inputs, outputs, level);
        }
        if (recipeType.isPresent() && recipeType.get().equals(PatternTable.SMITHING.recipeType())) {
            return table(fresh, Recipe.Mode.SMITHING, recipe, inputs, outputs, level);
        }
        RecipeDraft draft = fresh.withMode(Recipe.Mode.PROCESSING)
                .withWorker(recipeType.map(type -> new WorkerType.Machine(new WorkerType.Target.RecipeType(type))));
        for (int i = 0; i < inputs.size() && i < RecipeDraft.MAX_INPUTS; i++) {
            PatternTransfer.Entry entry = inputs.get(i);
            draft = draft.withInput(i,
                    new RecipeDraft.Slot(entry.key(), entry.amount(), tagIngredient(entry), Optional.empty(), false));
        }
        for (int i = 0; i < outputs.size() && i < RecipeDraft.MAX_OUTPUTS; i++) {
            PatternTransfer.Entry entry = outputs.get(i);
            if (StorageKeys.storable(entry.key())) {
                draft = draft.withOutput(i, new PatternOutput(entry.key(), entry.amount(), entry.chance()));
            }
        }
        return new RecipeDraft(draft.id(), draft.source(), false, draft.mode(), draft.inputs(), draft.outputs(),
                recipeType, recipe, draft.worker(), draft.priority(), draft.enabled(), draft.substitutes(),
                draft.overrides());
    }

    /**
     * A stonecutter or smithing recipe: stonecutting takes the first input; smithing puts each input into the slot
     * (template, base, addition) whose ingredient of the named recipe takes it, else in order. The output is found by
     * recipe, the viewer's output picking the stonecutter recipe.
     */
    private static RecipeDraft table(RecipeDraft fresh, Recipe.Mode mode, Optional<ResourceLocation> recipe,
            List<PatternTransfer.Entry> inputs, List<PatternTransfer.Entry> outputs, Level level) {
        RecipeDraft draft = fresh.withMode(mode).withWorker(Optional.empty());
        List<@Nullable Ingredient> slots = mode == Recipe.Mode.SMITHING ? smithingSlots(level, recipe) : null;
        if (slots != null) {
            boolean[] used = new boolean[inputs.size()];
            for (int s = 0; s < slots.size(); s++) {
                Ingredient ingredient = slots.get(s);
                for (int e = 0; e < inputs.size(); e++) {
                    PatternTransfer.Entry entry = inputs.get(e);
                    if (!used[e] && ingredient != null && entry.key().key() instanceof ItemKey item
                            && ingredient.test(item.toStack(1))) {
                        used[e] = true;
                        draft = draft.withInput(s, tableSlot(entry));
                        break;
                    }
                }
            }
        } else {
            int slot = 0;
            for (PatternTransfer.Entry entry : inputs) {
                if (slot < RecipeDraft.inputSlots(mode) && entry.key().key() instanceof ItemKey) {
                    draft = draft.withInput(slot++, tableSlot(entry));
                }
            }
        }
        if (!outputs.isEmpty() && StorageKeys.storable(outputs.getFirst().key())) {
            PatternTransfer.Entry entry = outputs.getFirst();
            draft = draft.withOutput(0, new PatternOutput(entry.key(), entry.amount(), 1f));
        }
        draft = new RecipeDraft(draft.id(), draft.source(), false, mode, draft.inputs(), draft.outputs(),
                Optional.empty(), recipe, draft.worker(), draft.priority(), draft.enabled(), draft.substitutes(),
                draft.overrides());
        return draft.refreshed(level);
    }

    private static RecipeDraft.Slot tableSlot(PatternTransfer.Entry entry) {
        return new RecipeDraft.Slot(entry.key(), 1, tagIngredient(entry), Optional.empty(), false);
    }

    private static @Nullable List<@Nullable Ingredient> smithingSlots(Level level, Optional<ResourceLocation> id) {
        if (id.isEmpty()) {
            return null;
        }
        Optional<RecipeHolder<?>> holder = level.getRecipeManager().byKey(id.get());
        if (holder.isEmpty() || !(holder.get().value() instanceof SmithingRecipe recipe)) {
            return null;
        }
        List<@Nullable Ingredient> slots = new ArrayList<>(3);
        slots.add(SmithingParts.template(recipe).orElse(null));
        slots.add(SmithingParts.base(recipe));
        slots.add(SmithingParts.addition(recipe).orElse(null));
        return slots;
    }

    private static Optional<PatternIngredient> tagIngredient(PatternTransfer.Entry entry) {
        if (entry.tag().isEmpty()) {
            return Optional.empty();
        }
        ResourceLocation id = entry.tag().get();
        return Optional.of(entry.key().key() instanceof FluidKey
                ? new PatternIngredient.FluidTag(TagKey.create(Registries.FLUID, id))
                : new PatternIngredient.ItemTag(TagKey.create(Registries.ITEM, id)));
    }

    /**
     * The item tag whose contents are exactly {@code candidates}' items, if one of the first item's tags is. Several
     * tags can hold the same items (vanilla's planks and wooden tool materials); the shortest name wins, so the plain
     * material tag is picked over a purpose tag.
     */
    public static Optional<TagKey<Item>> tagOf(List<ItemStack> candidates) {
        if (candidates.size() < 2) {
            return Optional.empty();
        }
        Set<Item> items = new HashSet<>();
        for (ItemStack stack : candidates) {
            items.add(stack.getItem());
        }
        TagKey<Item> best = null;
        for (TagKey<Item> tag : candidates.getFirst().getItem().builtInRegistryHolder().tags().toList()) {
            Optional<HolderSet.Named<Item>> set = BuiltInRegistries.ITEM.getTag(tag);
            if (set.isPresent() && set.get().size() == items.size()) {
                boolean all = true;
                for (Item item : items) {
                    all &= item.builtInRegistryHolder().is(tag);
                }
                if (all && (best == null || shorter(tag, best))) {
                    best = tag;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * The tag "open to its tag" opens a slot to: the slot's own tag ingredient, else the item's tag with the shortest
     * name (the plain material tag), else none. Fluids open only to their own tag ingredient.
     */
    public static Optional<TagKey<?>> openTag(RecipeDraft.Slot slot) {
        if (slot.tag().isPresent()) {
            return switch (slot.tag().get()) {
                case PatternIngredient.ItemTag item -> Optional.of(item.tag());
                case PatternIngredient.FluidTag fluid -> Optional.of(fluid.tag());
                case PatternIngredient.Exact exact -> Optional.empty();
            };
        }
        if (!(slot.key().key() instanceof ItemKey item)) {
            return Optional.empty();
        }
        TagKey<Item> best = null;
        for (TagKey<Item> tag : item.item().builtInRegistryHolder().tags().toList()) {
            if (best == null || shorter(tag, best)) {
                best = tag;
            }
        }
        return Optional.ofNullable(best);
    }

    private static boolean shorter(TagKey<Item> tag, TagKey<Item> than) {
        String a = tag.location().getPath();
        String b = than.location().getPath();
        return a.length() != b.length() ? a.length() < b.length() : tag.location().compareTo(than.location()) < 0;
    }
}
