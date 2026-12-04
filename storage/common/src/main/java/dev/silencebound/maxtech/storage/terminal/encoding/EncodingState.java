package dev.silencebound.maxtech.storage.terminal.encoding;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.RecipeDraft;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The recipe an encoding terminal is writing ({@link EncodingRecipe}), saved with the block or part and kept on its
 * dropped item. Its cells are ghosts, keys with amounts that never are real items: nothing drops from them and nothing
 * moves when one is set. A table mode's output is found from its inputs; a processing recipe's outputs are placed.
 * Every change counts up {@link #version}, so the menu sends the new recipe to its client. As a container it only shows
 * the item cells to the menu's slots (one item each, fluids as empty); the client draws amounts and fluids itself from
 * its mirror, which only the server's sync sets. Server thread, or the client's mirror.
 */
public final class EncodingState implements Container {
    /** The input cells, 3 by 3, row by row. */
    public static final int INPUTS = EncodingRecipe.INPUTS;
    /** The output cells. */
    public static final int OUTPUTS = EncodingRecipe.OUTPUTS;
    public static final int SIZE = INPUTS + OUTPUTS;
    /** The modes in the order of the screen's tabs; a mode's index here is its id in the encoding actions. */
    public static final List<Recipe.Mode> MODES = List.of(Recipe.Mode.CRAFTING, Recipe.Mode.PROCESSING,
            Recipe.Mode.SMITHING, Recipe.Mode.STONECUTTING);
    private static final String KEY = "encoding";

    private final Runnable changed;
    private EncodingRecipe recipe = EncodingRecipe.EMPTY;
    private int version;

    /**
     * @param changed
     *            marks the host for saving; called after every change
     */
    public EncodingState(Runnable changed) {
        this.changed = changed;
    }

    /** A state without a host: the client's mirror. */
    public static EncodingState detached() {
        return new EncodingState(() -> {
        });
    }

    public EncodingRecipe recipe() {
        return recipe;
    }

    public Recipe.Mode mode() {
        return recipe.mode();
    }

    public Recipe.Substitutes substitutes() {
        return recipe.substitutes();
    }

    /** Counts up with every change; the menu sends the recipe again when it moved. */
    public int version() {
        return version;
    }

    /** Sets the whole recipe; for the client's mirror, a placed item and tests. */
    public void set(EncodingRecipe next) {
        if (!next.equals(recipe)) {
            recipe = next;
            version++;
            changed.run();
        }
    }

    /** Switches to {@code next} mode ({@link EncodingRecipe#withMode}) and finds a table mode's output again. */
    public void setMode(Recipe.Mode next, Level level) {
        set(recipe.withMode(next).refreshed(level));
    }

    public void setSubstitutes(Recipe.Substitutes value) {
        set(recipe.withSubstitutes(value));
    }

    /** Every cell emptied; the mode, switches and settings stay. */
    public void clear() {
        set(recipe.cleared());
    }

    /** The "More" popup's worker, priority and enabled state. */
    public void setSettings(Optional<WorkerType> worker, int priority, boolean enabled) {
        set(recipe.withSettings(worker, priority, enabled));
    }

    /**
     * Sets {@code cell} to a ghost of {@code stack}'s item with {@code amount}, or empties it for an empty stack.
     * {@code stack} is read, never kept or changed.
     */
    public void setGhost(int cell, ItemStack stack, long amount, Level level) {
        setKey(cell, stack.isEmpty() ? null : StorageKeys.of(ItemKey.of(stack.copyWithCount(1))), amount, level);
    }

    /**
     * Sets {@code cell} (an input, or 9 to 11 for the outputs) to {@code amount} of {@code key} (clamped to 1 to the
     * book's largest amount; a table mode's input takes one), or empties it for null; then finds a table mode's output
     * again. A table mode takes items only, and its output is found, never set. False when nothing could be set.
     */
    public boolean setKey(int cell, @Nullable StoredKey<?> key, long amount, Level level) {
        if (cell < 0 || cell >= SIZE || (key != null && !StorageKeys.storable(key))) {
            return false;
        }
        boolean table = mode() != Recipe.Mode.PROCESSING;
        long clamped = Math.clamp(amount, 1, PatternCodecs.MAX_AMOUNT);
        EncodingRecipe next;
        if (cell < INPUTS) {
            if (!EncodingRecipe.usesInput(mode(), cell) || (table && key != null && key.type() != ResourceTypes.ITEM)) {
                return false;
            }
            next = recipe.withInput(cell, key == null ? null : RecipeDraft.Slot.of(key, clamped));
        } else {
            if (table) {
                return false;
            }
            next = recipe.withOutput(cell - INPUTS, key == null ? null : new PatternOutput(key, clamped, 1f));
        }
        set(next.refreshed(level));
        return true;
    }

    /**
     * Sets the amount of the filled processing cell {@code cell}; false for an empty cell or a table mode, whose inputs
     * take one and whose output is found.
     */
    public boolean setAmount(int cell, long amount) {
        if (mode() != Recipe.Mode.PROCESSING) {
            return false;
        }
        long clamped = Math.clamp(amount, 1, PatternCodecs.MAX_AMOUNT);
        if (cell >= 0 && cell < INPUTS) {
            Optional<RecipeDraft.Slot> slot = recipe.input(cell);
            if (slot.isEmpty()) {
                return false;
            }
            set(recipe.withInput(cell, slot.get().withAmount(clamped)));
            return true;
        }
        Optional<PatternOutput> output = recipe.output(cell - INPUTS);
        if (output.isEmpty()) {
            return false;
        }
        set(recipe.withOutput(cell - INPUTS, new PatternOutput(output.get().key(), clamped, output.get().chance())));
        return true;
    }

    /**
     * Fills the cells from a recipe viewer's draft ({@link EncodingRecipe#of}), keeping the switches and settings, and
     * finds a table mode's output again.
     */
    public EncodingRecipe.Fitted fill(RecipeDraft draft, Level level) {
        EncodingRecipe.Fitted fitted = EncodingRecipe.of(draft, recipe);
        set(fitted.recipe().refreshed(level));
        return fitted;
    }

    /** A table mode's output found again from its inputs; processing is left as it is. */
    public void refresh(Level level) {
        set(recipe.refreshed(level));
    }

    /** Stonecutting: the next ({@code step} 1) or previous (-1) recipe of the input; other modes unchanged. */
    public void cycle(Level level, int step) {
        set(recipe.cycled(level, step));
    }

    /**
     * The Recipe Book draft of this recipe; {@code worker} runs it when no worker was picked (empty: a table mode runs
     * on any Crafter). Save builds it with {@link RecipeDraft#build}, as the editor does.
     */
    public RecipeDraft draft(Optional<WorkerType> worker) {
        return recipe.draft(worker);
    }

    /** The key in {@code cell} (outputs from 9), if any. */
    public Optional<StoredKey<?>> key(int cell) {
        if (cell >= 0 && cell < INPUTS) {
            return recipe.input(cell).map(RecipeDraft.Slot::key);
        }
        return recipe.output(cell - INPUTS).map(PatternOutput::key);
    }

    /** The amount in {@code cell} (outputs from 9); 0 for an empty one. */
    public long amount(int cell) {
        if (cell >= 0 && cell < INPUTS) {
            return recipe.input(cell).map(RecipeDraft.Slot::amount).orElse(0L);
        }
        return recipe.output(cell - INPUTS).map(PatternOutput::amount).orElse(0L);
    }

    @Override
    public int getContainerSize() {
        return SIZE;
    }

    @Override
    public boolean isEmpty() {
        for (int cell = 0; cell < SIZE; cell++) {
            if (key(cell).isPresent()) {
                return false;
            }
        }
        return true;
    }

    /** One of the cell's item, for the slot to show; empty for an empty cell or a fluid. */
    @Override
    public ItemStack getItem(int slot) {
        Optional<StoredKey<?>> key = key(slot);
        return key.isPresent() && key.get().key() instanceof ItemKey item ? item.toStack(1) : ItemStack.EMPTY;
    }

    /** Ghosts are never taken out as items. */
    @Override
    public ItemStack removeItem(int slot, int count) {
        return ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ItemStack.EMPTY;
    }

    /** Ignored: the server changes cells through {@link #setKey}, the client's mirror through {@link #set}. */
    @Override
    public void setItem(int slot, ItemStack stack) {
    }

    @Override
    public void setChanged() {
        changed.run();
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public void clearContent() {
        clear();
    }

    public void save(ValueOutput output) {
        if (!recipe.isEmpty()) {
            output.store(KEY, EncodingRecipe.CODEC, recipe);
        }
    }

    /** Loads the saved recipe; one that no longer reads (a key of a removed mod) starts empty. */
    public void load(ValueInput input) {
        recipe = input.read(KEY, EncodingRecipe.CODEC).orElse(EncodingRecipe.EMPTY);
        version++;
    }

    /** The mode with tab index {@code index}, or null for none. */
    static Recipe.@Nullable Mode byIndex(int index) {
        return index >= 0 && index < MODES.size() ? MODES.get(index) : null;
    }
}
