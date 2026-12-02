package dev.silencebound.maxtech.storage.crafting.book;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternTable;
import dev.silencebound.maxtech.storage.crafting.pattern.TableRecipes;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * What the recipe editor shows before Save (batch C, commit 2): the mode, the input slots by place (the crafting grid's
 * nine, smithing's template, base and addition, stonecutting's one, processing's up to {@link #MAX_INPUTS}), up to
 * {@link #MAX_OUTPUTS} outputs, the worker type, priority, substitute switches and slot overrides, and which book
 * recipe it edits. A table mode's output comes from the game recipe its inputs match ({@link #refreshed}). Immutable;
 * every edit returns a new draft. The client keeps it; {@link #build} turns it into the {@link Recipe} that Save sends,
 * and the server checks that recipe again ({@link RecipeChecks}). Pure apart from recipe lookups in the given level;
 * any thread that may read that level.
 *
 * @param id
 *            the book recipe it edits; empty for a new one
 * @param source
 *            how the recipe got into the book; manual for a new one
 * @param detected
 *            a detected recipe, shown read only until copied to a manual one
 * @param mode
 *            how it is laid out
 * @param inputs
 *            input slots by place, at least {@link #GRID}; read them with {@link #input(int)}
 * @param outputs
 *            exactly {@link #MAX_OUTPUTS} output slots; the first filled one is the main output
 * @param recipeType
 *            the recipe type it was taken from, if known
 * @param recipe
 *            the game recipe it was taken from, if known
 * @param worker
 *            the worker type picked; empty for none yet (a table mode then runs on any Crafter)
 * @param priority
 *            from {@link BookList#MIN_PRIORITY} to {@link BookList#MAX_PRIORITY}
 * @param enabled
 *            whether the planner uses it
 * @param substitutes
 *            the recipe-wide substitute switches
 * @param overrides
 *            per input slot place, a pin or an open tag
 */
public record RecipeDraft(Optional<UUID> id, Recipe.Source source, boolean detected, Recipe.Mode mode,
        List<Optional<Slot>> inputs, List<Optional<PatternOutput>> outputs, Optional<ResourceLocation> recipeType,
        Optional<ResourceLocation> recipe, Optional<WorkerType> worker, int priority, boolean enabled,
        Recipe.Substitutes substitutes, Map<Integer, Recipe.SlotOverride> overrides) {
    /** The crafting grid's slots, the fewest input slots a draft keeps. */
    public static final int GRID = 9;
    /** Most inputs of a processing recipe (batch C decisions: a 3 x 3 window over up to 81). */
    public static final int MAX_INPUTS = 81;
    /** Most outputs of any recipe, as the book saves them. */
    public static final int MAX_OUTPUTS = PatternCodecs.MAX_OUTPUTS;

    /**
     * One filled input slot.
     *
     * @param key
     *            the key the player placed, the picked key of the recipe's input
     * @param amount
     *            per craft (mB for fluids); table modes take one
     * @param tag
     *            the tag ingredient it came from (a recipe viewer or a game recipe), if any
     * @param face
     *            the side a processing input goes in, if set
     * @param returned
     *            whether the input comes back after the craft
     */
    public record Slot(StoredKey<?> key, long amount, Optional<PatternIngredient> tag, Optional<Direction> face,
            boolean returned) {
        public Slot {
            amount = Math.clamp(amount, 1, PatternCodecs.MAX_AMOUNT);
            if (tag.isPresent() && !fits(tag.get(), key)) {
                tag = Optional.empty();
            }
        }

        /** {@code amount} of {@code key}, exact. */
        public static Slot of(StoredKey<?> key, long amount) {
            return new Slot(key, amount, Optional.empty(), Optional.empty(), false);
        }

        /** The recipe input's ingredient: the tag, or exactly the key. */
        public PatternIngredient ingredient() {
            return tag.isPresent() ? tag.get() : new PatternIngredient.Exact(key);
        }

        public Slot withAmount(long value) {
            return new Slot(key, value, tag, face, returned);
        }

        private static boolean fits(PatternIngredient tag, StoredKey<?> key) {
            return switch (tag) {
                case PatternIngredient.Exact exact -> false;
                case PatternIngredient.ItemTag item -> key.type() == ResourceTypes.ITEM;
                case PatternIngredient.FluidTag fluid -> key.type() == ResourceTypes.FLUID;
            };
        }
    }

    /** Why a draft cannot be saved; each has a lang key for Save's tooltip. */
    public enum Problem {
        /** A detected recipe: copy it to a manual one first. */
        DETECTED,
        /** No input, and the worker is no generator. */
        NO_INPUT,
        /** No output (processing), or none found (tables). */
        NO_OUTPUT,
        /** No game recipe of the table takes the inputs and gives the output. */
        NO_RECIPE,
        /** Smithing needs a template, a base and an addition. */
        SMITHING_SLOTS,
        /** More inputs than {@link #MAX_INPUTS}. */
        TOO_MANY_INPUTS,
        /** A processing recipe without a worker type. */
        NO_WORKER,
        /** Anything else the book refuses (a worker type that does not fit the mode, a priority out of range). */
        INVALID
    }

    /** What {@link #build} made: the recipe, or why there is none. Exactly one is present. */
    public record Built(Optional<Recipe> recipe, Optional<Problem> problem) {
        static Built of(Recipe recipe) {
            return new Built(Optional.of(recipe), Optional.empty());
        }

        static Built of(Problem problem) {
            return new Built(Optional.empty(), Optional.of(problem));
        }
    }

    public RecipeDraft {
        inputs = trimmed(inputs);
        outputs = sized(outputs, MAX_OUTPUTS);
        priority = Math.clamp(priority, BookList.MIN_PRIORITY, BookList.MAX_PRIORITY);
        overrides = Map.copyOf(overrides);
    }

    /** A new manual crafting recipe: nothing placed, substitutes off (batch C decisions), priority 0, enabled. */
    public static RecipeDraft empty() {
        return new RecipeDraft(Optional.empty(), Recipe.Source.MANUAL, false, Recipe.Mode.CRAFTING, List.of(),
                List.of(), Optional.empty(), Optional.empty(), Optional.empty(), 0, true, Recipe.Substitutes.NONE,
                Map.of());
    }

    /**
     * The draft that edits (or, {@code detected}, shows) {@code recipe}. A crafting recipe's inputs go where its shaped
     * game recipe has them when {@code level} knows it, else row by row.
     */
    public static RecipeDraft of(Recipe recipe, boolean detected, @Nullable Level level) {
        int[] places = places(recipe, level);
        List<Optional<Slot>> inputs = new ArrayList<>(
                Collections.nCopies(Math.max(GRID, recipe.inputs().size()), Optional.<Slot>empty()));
        Map<Integer, Recipe.SlotOverride> overrides = new HashMap<>();
        for (int i = 0; i < recipe.inputs().size(); i++) {
            PatternInput input = recipe.inputs().get(i);
            Optional<PatternIngredient> tag = input.ingredient() instanceof PatternIngredient.Exact
                    ? Optional.empty()
                    : Optional.of(input.ingredient());
            inputs.set(places[i],
                    Optional.of(new Slot(recipe.picked().get(i), input.amount(), tag, input.face(), input.returned())));
            int place = places[i];
            recipe.override(i).ifPresent(override -> overrides.put(place, override));
        }
        List<Optional<PatternOutput>> outputs = new ArrayList<>();
        for (PatternOutput output : recipe.outputs()) {
            outputs.add(Optional.of(output));
        }
        Optional<WorkerType> worker = recipe.worker().equals(WorkerType.crafter())
                ? Optional.empty()
                : Optional.of(recipe.worker());
        return new RecipeDraft(Optional.of(recipe.id()), recipe.source(), detected, recipe.mode(), inputs, outputs,
                recipe.recipeType(), recipe.recipe(), worker, recipe.priority(), recipe.enabled(), recipe.substitutes(),
                overrides);
    }

    /** A new draft from the player's kept recording (batch D): saved as a new, recorded recipe. */
    public static RecipeDraft recorded(Recipe recipe, @Nullable Level level) {
        RecipeDraft draft = of(recipe, false, level);
        return new RecipeDraft(Optional.empty(), Recipe.Source.RECORDED, false, draft.mode, draft.inputs, draft.outputs,
                draft.recipeType, draft.recipe, draft.worker, draft.priority, draft.enabled, draft.substitutes,
                draft.overrides);
    }

    /** Where each input of {@code recipe} goes: grid places for a crafting recipe, else in order. */
    private static int[] places(Recipe recipe, @Nullable Level level) {
        int count = recipe.inputs().size();
        int[] places = new int[count];
        for (int i = 0; i < count; i++) {
            places[i] = i;
        }
        if (recipe.mode() != Recipe.Mode.CRAFTING || level == null || recipe.recipe().isEmpty()) {
            return places;
        }
        Optional<RecipeHolder<?>> holder = level.getRecipeManager().byKey(recipe.recipe().get());
        if (holder.isEmpty() || !(holder.get().value() instanceof ShapedRecipe shaped)) {
            return places;
        }
        List<Ingredient> cells = shaped.getIngredients();
        int[] filled = new int[GRID];
        int found = 0;
        for (int y = 0; y < shaped.getHeight(); y++) {
            for (int x = 0; x < shaped.getWidth(); x++) {
                int cell = y * shaped.getWidth() + x;
                if (cell < cells.size() && !cells.get(cell).isEmpty() && found < GRID) {
                    filled[found++] = y * 3 + x;
                }
            }
        }
        if (found != count) {
            return places;
        }
        System.arraycopy(filled, 0, places, 0, count);
        return places;
    }

    /** Input slot {@code slot}, empty past the list's end. */
    public Optional<Slot> input(int slot) {
        return slot >= 0 && slot < inputs.size() ? inputs.get(slot) : Optional.empty();
    }

    /** Output slot {@code slot}, empty past the end. */
    public Optional<PatternOutput> output(int slot) {
        return slot >= 0 && slot < outputs.size() ? outputs.get(slot) : Optional.empty();
    }

    /** Input slots {@code mode} uses. */
    public static int inputSlots(Recipe.Mode mode) {
        return switch (mode) {
            case CRAFTING -> GRID;
            case SMITHING -> 3;
            case STONECUTTING -> 1;
            case PROCESSING -> MAX_INPUTS;
        };
    }

    /** Output slots {@code mode} uses; a table mode's one output is found, not placed. */
    public static int outputSlots(Recipe.Mode mode) {
        return mode == Recipe.Mode.PROCESSING ? MAX_OUTPUTS : 1;
    }

    /** Whether the draft is a book recipe being edited, not a new one. */
    public boolean editing() {
        return id.isPresent() && !detected;
    }

    /** A new manual recipe with this one's contents; the detected original stays as it is (batch C decision 5). */
    public RecipeDraft copyToManual() {
        return new RecipeDraft(Optional.empty(), Recipe.Source.MANUAL, false, mode, inputs, outputs, recipeType, recipe,
                worker, priority, true, substitutes, overrides);
    }

    /** This draft as a new recipe (a recipe viewer filled it): no book id, manual, not detected. */
    public RecipeDraft asNew() {
        return new RecipeDraft(Optional.empty(), Recipe.Source.MANUAL, false, mode, inputs, outputs, recipeType, recipe,
                worker, priority, enabled, substitutes, overrides);
    }

    /**
     * The draft in {@code value} mode; the inputs stay, the recipe it came from goes, a worker that does not fit too.
     */
    public RecipeDraft withMode(Recipe.Mode value) {
        if (value == mode) {
            return this;
        }
        boolean crafter = value != Recipe.Mode.PROCESSING;
        Optional<WorkerType> kept = worker.filter(type -> (type instanceof WorkerType.Crafter) == crafter);
        return new RecipeDraft(id, source, detected, value, inputs, crafter ? List.of() : outputs, Optional.empty(),
                Optional.empty(), kept, priority, enabled, substitutes, overrides);
    }

    /** The draft with input {@code slot} set (null clears it); the slot's override goes with its old key. */
    public RecipeDraft withInput(int slot, @Nullable Slot input) {
        if (slot < 0 || slot >= MAX_INPUTS) {
            return this;
        }
        List<Optional<Slot>> list = new ArrayList<>(inputs);
        while (list.size() <= slot) {
            list.add(Optional.empty());
        }
        list.set(slot, Optional.ofNullable(input));
        Map<Integer, Recipe.SlotOverride> kept = new HashMap<>(overrides);
        kept.remove(slot);
        return new RecipeDraft(id, source, detected, mode, list, outputs, recipeType, recipe, worker, priority, enabled,
                substitutes, kept);
    }

    /** The draft with output {@code slot} set (null clears it). */
    public RecipeDraft withOutput(int slot, @Nullable PatternOutput output) {
        if (slot < 0 || slot >= MAX_OUTPUTS) {
            return this;
        }
        List<Optional<PatternOutput>> list = new ArrayList<>(outputs);
        list.set(slot, Optional.ofNullable(output));
        return new RecipeDraft(id, source, detected, mode, inputs, list, recipeType, recipe, worker, priority, enabled,
                substitutes, overrides);
    }

    public RecipeDraft withWorker(Optional<WorkerType> value) {
        return new RecipeDraft(id, source, detected, mode, inputs, outputs, recipeType, recipe, value, priority,
                enabled, substitutes, overrides);
    }

    public RecipeDraft withPriority(int value) {
        return new RecipeDraft(id, source, detected, mode, inputs, outputs, recipeType, recipe, worker, value, enabled,
                substitutes, overrides);
    }

    public RecipeDraft withSubstitutes(Recipe.Substitutes value) {
        return new RecipeDraft(id, source, detected, mode, inputs, outputs, recipeType, recipe, worker, priority,
                enabled, value, overrides);
    }

    /** The draft with input {@code slot}'s override set, or removed (back to the recipe default) for empty. */
    public RecipeDraft withOverride(int slot, Optional<Recipe.SlotOverride> override) {
        Map<Integer, Recipe.SlotOverride> map = new HashMap<>(overrides);
        if (override.isPresent() && input(slot).isPresent()) {
            map.put(slot, override.get());
        } else {
            map.remove(slot);
        }
        return new RecipeDraft(id, source, detected, mode, inputs, outputs, recipeType, recipe, worker, priority,
                enabled, substitutes, map);
    }

    /** Every slot emptied; the mode, worker, priority and switches stay. */
    public RecipeDraft cleared() {
        return new RecipeDraft(id, source, detected, mode, List.of(), List.of(), Optional.empty(), Optional.empty(),
                worker, priority, enabled, substitutes, Map.of());
    }

    /**
     * The draft with a table mode's output found again from the game recipe its inputs match in {@code level}, the
     * recipe it names first; the output is cleared when none matches. A stonecutting draft keeps its output while it is
     * still one of the input's recipes. Processing drafts are returned as they are.
     */
    public RecipeDraft refreshed(Level level) {
        return switch (mode) {
            case CRAFTING -> crafted(level);
            case SMITHING -> smithed(level);
            case STONECUTTING -> cut(level, 0);
            case PROCESSING -> this;
        };
    }

    /** A stonecutting draft with the next ({@code step} 1) or previous (-1) recipe of its input; others unchanged. */
    public RecipeDraft cycled(Level level, int step) {
        return mode == Recipe.Mode.STONECUTTING ? cut(level, step) : this;
    }

    private RecipeDraft crafted(Level level) {
        List<ItemStack> grid = new ArrayList<>(GRID);
        for (int i = 0; i < GRID; i++) {
            Optional<Slot> slot = input(i);
            if (slot.isPresent() && !(slot.get().key().key() instanceof ItemKey)) {
                return withResult(null, null);
            }
            grid.add(slot.isPresent() && slot.get().key().key() instanceof ItemKey item
                    ? item.toStack(1)
                    : ItemStack.EMPTY);
        }
        CraftingInput input = CraftingInput.of(3, 3, grid);
        if (input.isEmpty()) {
            return withResult(null, null);
        }
        Optional<RecipeHolder<CraftingRecipe>> found = Optional.empty();
        if (recipe.isPresent()) {
            Optional<RecipeHolder<?>> named = level.getRecipeManager().byKey(recipe.get());
            if (named.isPresent() && named.get().value() instanceof CraftingRecipe crafting
                    && crafting.matches(input, level)) {
                found = Optional.of(new RecipeHolder<>(named.get().id(), crafting));
            }
        }
        if (found.isEmpty()) {
            found = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level);
        }
        if (found.isEmpty()) {
            return withResult(null, null);
        }
        return withResult(found.get().value().assemble(input, level.registryAccess()), found.get().id());
    }

    private RecipeDraft smithed(Level level) {
        ItemStack[] slots = new ItemStack[3];
        for (int i = 0; i < slots.length; i++) {
            Optional<Slot> slot = input(i);
            if (slot.isPresent() && !(slot.get().key().key() instanceof ItemKey)) {
                return withResult(null, null);
            }
            slots[i] = slot.isPresent() && slot.get().key().key() instanceof ItemKey item
                    ? item.toStack(1)
                    : ItemStack.EMPTY;
        }
        SmithingRecipeInput input = new SmithingRecipeInput(slots[0], slots[1], slots[2]);
        Optional<RecipeHolder<SmithingRecipe>> found = Optional.empty();
        if (recipe.isPresent()) {
            Optional<RecipeHolder<?>> named = level.getRecipeManager().byKey(recipe.get());
            if (named.isPresent() && named.get().value() instanceof SmithingRecipe smithing
                    && smithing.matches(input, level)) {
                found = Optional.of(new RecipeHolder<>(named.get().id(), smithing));
            }
        }
        if (found.isEmpty()) {
            found = TableRecipes.smithing(level, input);
        }
        if (found.isEmpty()) {
            return withResult(null, null);
        }
        return withResult(found.get().value().assemble(input, level.registryAccess()), found.get().id());
    }

    private RecipeDraft cut(Level level, int step) {
        Optional<Slot> slot = input(0);
        if (slot.isEmpty() || !(slot.get().key().key() instanceof ItemKey item)) {
            return withResult(null, null);
        }
        SingleRecipeInput input = new SingleRecipeInput(item.toStack(1));
        List<RecipeHolder<StonecutterRecipe>> options = TableRecipes.stonecutting(level, input.item());
        if (options.isEmpty()) {
            return withResult(null, null);
        }
        Optional<PatternOutput> shown = output(0);
        int current = -1;
        for (int i = 0; i < options.size() && current < 0; i++) {
            ItemStack made = options.get(i).value().assemble(input, level.registryAccess());
            if (shown.isPresent() && shown.get().key().key().equals(ItemKey.of(made))) {
                current = i;
            }
        }
        for (int i = 0; i < options.size() && current < 0; i++) {
            if (recipe.isPresent() && recipe.get().equals(options.get(i).id())) {
                current = i;
            }
        }
        int chosen = current < 0 ? 0 : Math.floorMod(current + step, options.size());
        RecipeHolder<StonecutterRecipe> picked = options.get(chosen);
        return withResult(picked.value().assemble(input, level.registryAccess()), picked.id());
    }

    /** The draft with {@code result} as its one output and the table recipe {@code id}; null for none. */
    private RecipeDraft withResult(@Nullable ItemStack result, @Nullable ResourceLocation id) {
        List<Optional<PatternOutput>> list = new ArrayList<>();
        Optional<ResourceLocation> type = Optional.empty();
        if (result != null && !result.isEmpty() && id != null) {
            list.add(Optional.of(new PatternOutput(StorageKeys.of(ItemKey.of(result)), result.getCount(), 1f)));
            type = Optional.of(table(mode).recipeType());
        }
        return new RecipeDraft(this.id, source, detected, mode, inputs, list, type,
                id == null ? Optional.empty() : Optional.of(id), worker, priority, enabled, substitutes, overrides);
    }

    private static PatternTable table(Recipe.Mode mode) {
        return switch (mode) {
            case SMITHING -> PatternTable.SMITHING;
            case STONECUTTING -> PatternTable.STONECUTTING;
            case CRAFTING, PROCESSING -> PatternTable.CRAFTING;
        };
    }

    /**
     * The recipe Save sends, its table output found again in {@code level}, with {@code fresh} as the id of a new
     * recipe; or why there is none. The result passes {@link RecipeChecks#problem} in the same level.
     */
    public Built build(Level level, UUID fresh) {
        if (detected) {
            return Built.of(Problem.DETECTED);
        }
        RecipeDraft draft = refreshed(level);
        int slots = inputSlots(mode);
        List<PatternInput> recipeInputs = new ArrayList<>();
        List<StoredKey<?>> picked = new ArrayList<>();
        Map<Integer, Recipe.SlotOverride> recipeOverrides = new HashMap<>();
        boolean table = mode != Recipe.Mode.PROCESSING;
        for (int i = 0; i < draft.inputs().size(); i++) {
            Optional<Slot> slot = draft.inputs().get(i);
            if (slot.isEmpty()) {
                continue;
            }
            if (i >= slots) {
                return Built.of(mode == Recipe.Mode.PROCESSING ? Problem.TOO_MANY_INPUTS : Problem.INVALID);
            }
            Slot input = slot.get();
            Recipe.SlotOverride override = draft.overrides().get(i);
            if (override != null) {
                recipeOverrides.put(recipeInputs.size(), override);
            }
            boolean returned = input.returned() && (mode == Recipe.Mode.CRAFTING || mode == Recipe.Mode.PROCESSING);
            recipeInputs.add(new PatternInput(input.ingredient(), table ? 1 : input.amount(),
                    table ? Optional.empty() : input.face(), returned));
            picked.add(input.key());
        }
        if (mode == Recipe.Mode.SMITHING && recipeInputs.size() != 3) {
            return Built.of(Problem.SMITHING_SLOTS);
        }
        List<PatternOutput> recipeOutputs = new ArrayList<>();
        for (int i = 0; i < outputSlots(mode); i++) {
            draft.output(i).ifPresent(recipeOutputs::add);
        }
        WorkerType type;
        if (table) {
            type = draft.worker().filter(chosen -> chosen instanceof WorkerType.Crafter).orElse(WorkerType.crafter());
        } else if (draft.worker().isPresent()) {
            type = draft.worker().get();
        } else {
            return Built.of(recipeInputs.isEmpty() ? Problem.NO_INPUT : Problem.NO_WORKER);
        }
        if (recipeInputs.isEmpty() && !(type instanceof WorkerType.Generator)) {
            return Built.of(Problem.NO_INPUT);
        }
        if (recipeOutputs.isEmpty()) {
            return Built.of(table ? Problem.NO_RECIPE : Problem.NO_OUTPUT);
        }
        Recipe built;
        try {
            built = new Recipe(id.orElse(fresh), mode, recipeInputs, picked, recipeOutputs, draft.recipeType(),
                    draft.recipe(), type, priority, enabled, source, substitutes, recipeOverrides);
        } catch (IllegalArgumentException e) {
            return Built.of(Problem.INVALID);
        }
        Problem problem = RecipeChecks.problem(level, built);
        return problem != null ? Built.of(problem) : Built.of(built);
    }

    /**
     * {@code list} cut to {@link #MAX_INPUTS}, without the empty slots after its last filled one, padded to the grid.
     */
    private static List<Optional<Slot>> trimmed(List<Optional<Slot>> list) {
        int size = Math.min(list.size(), MAX_INPUTS);
        while (size > GRID && list.get(size - 1).isEmpty()) {
            size--;
        }
        return sized(list, Math.max(size, GRID));
    }

    private static <T> List<Optional<T>> sized(List<Optional<T>> list, int size) {
        List<Optional<T>> out = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            out.add(i < list.size() ? list.get(i) : Optional.empty());
        }
        return List.copyOf(out);
    }
}
