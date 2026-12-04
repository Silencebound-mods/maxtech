package dev.silencebound.maxtech.storage.terminal.encoding;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.RecipeDraft;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The recipe an encoding terminal is writing: the mode, nine input cells, three output cells and the substitute
 * switches, saved with the block or part. The cells hold ghost stacks, copies that stand for a key and an amount and
 * never real items: nothing drops when the terminal is broken and nothing moves when a cell is set. A table mode's
 * output is found from its inputs ({@link #refresh}); a processing recipe's outputs are placed. {@link #draft} turns it
 * into the Recipe Book's {@link RecipeDraft}, so Save writes what the editor would. A container only for the menu's
 * slot sync. Server thread, or the client's mirror.
 */
public final class EncodingState implements Container {
    /** The input cells, 3 by 3, row by row. */
    public static final int INPUTS = 9;
    /** The output cells. */
    public static final int OUTPUTS = 3;
    public static final int SIZE = INPUTS + OUTPUTS;
    /** The modes in the order of the screen's tabs; a mode's index here is its id in the menu's data slot. */
    public static final List<Recipe.Mode> MODES = List.of(Recipe.Mode.CRAFTING, Recipe.Mode.PROCESSING,
            Recipe.Mode.SMITHING, Recipe.Mode.STONECUTTING);
    /** Largest ghost amount: what one ghost stack can show. */
    public static final int MAX_AMOUNT = 99;
    private static final String CELLS = "encoding_cells";
    private static final String MODE = "encoding_mode";
    private static final String ITEM_SUBSTITUTES = "encoding_item_substitutes";
    private static final String FLUID_SUBSTITUTES = "encoding_fluid_substitutes";

    private final NonNullList<ItemStack> cells = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private final Runnable changed;
    private Recipe.Mode mode = Recipe.Mode.CRAFTING;
    private Recipe.Substitutes substitutes = Recipe.Substitutes.NONE;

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

    public Recipe.Mode mode() {
        return mode;
    }

    public Recipe.Substitutes substitutes() {
        return substitutes;
    }

    /**
     * The cell recipe place {@code place} of {@code mode} sits in, or -1 when the mode has no such place: smithing's
     * template, base and addition fill the middle row and stonecutting's input the centre, as in the editor.
     */
    public static int cellOf(Recipe.Mode mode, int place) {
        return switch (mode) {
            case CRAFTING, PROCESSING -> place >= 0 && place < INPUTS ? place : -1;
            case SMITHING -> place >= 0 && place < 3 ? 3 + place : -1;
            case STONECUTTING -> place == 0 ? 4 : -1;
        };
    }

    /** Whether input cell {@code cell} is used in {@code mode}. */
    public static boolean usesInput(Recipe.Mode mode, int cell) {
        return switch (mode) {
            case CRAFTING, PROCESSING -> true;
            case SMITHING -> cell >= 3 && cell < 6;
            case STONECUTTING -> cell == 4;
        };
    }

    /** Whether output {@code output} (0 to 2) is used in {@code mode}: three in processing, the found one else. */
    public static boolean usesOutput(Recipe.Mode mode, int output) {
        return mode == Recipe.Mode.PROCESSING ? output >= 0 && output < OUTPUTS : output == 0;
    }

    /**
     * Switches to {@code next}: the inputs stay; a table mode's output is found again, so a processing recipe's outputs
     * go; going to processing keeps the found output as the first one, as the editor's draft does.
     */
    public void setMode(Recipe.Mode next, Level level) {
        if (next == mode) {
            return;
        }
        mode = next;
        if (next != Recipe.Mode.PROCESSING) {
            for (int i = 0; i < OUTPUTS; i++) {
                cells.set(INPUTS + i, ItemStack.EMPTY);
            }
        }
        refresh(level);
        setChanged();
    }

    public void setSubstitutes(Recipe.Substitutes value) {
        if (!value.equals(substitutes)) {
            substitutes = value;
            setChanged();
        }
    }

    /** Every cell emptied; the mode and switches stay. */
    public void clear() {
        cells.clear();
        setChanged();
    }

    /**
     * Sets {@code cell} to a ghost of {@code stack} with {@code amount} (clamped to 1 to {@link #MAX_AMOUNT}; a table
     * mode's input always 1), or empties it for an empty stack; then finds a table mode's output again. A table mode's
     * output cell is never set by hand. {@code stack} is copied, never kept or changed.
     */
    public void setGhost(int cell, ItemStack stack, int amount, Level level) {
        if (cell < 0 || cell >= SIZE || (cell >= INPUTS && mode != Recipe.Mode.PROCESSING)) {
            return;
        }
        boolean table = mode != Recipe.Mode.PROCESSING;
        int count = table && cell < INPUTS ? 1 : Math.clamp(amount, 1, MAX_AMOUNT);
        cells.set(cell, stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(count));
        refresh(level);
        setChanged();
    }

    /**
     * A table mode's output found again from its inputs ({@link RecipeDraft#refreshed}); stonecutting keeps the output
     * shown while the input still makes it. Processing is left as it is.
     */
    public void refresh(Level level) {
        if (mode != Recipe.Mode.PROCESSING) {
            showOutput(draft(Optional.empty()).refreshed(level));
        }
    }

    /** Stonecutting: the next ({@code step} 1) or previous (-1) recipe of the input; other modes unchanged. */
    public void cycle(Level level, int step) {
        if (mode == Recipe.Mode.STONECUTTING) {
            showOutput(draft(Optional.empty()).cycled(level, step));
            setChanged();
        }
    }

    private void showOutput(RecipeDraft found) {
        Optional<PatternOutput> output = found.output(0);
        ItemStack shown = ItemStack.EMPTY;
        if (output.isPresent() && output.get().key().key() instanceof ItemKey item) {
            shown = item.toStack((int) Math.clamp(output.get().amount(), 1, MAX_AMOUNT));
        }
        cells.set(INPUTS, shown);
        for (int i = 1; i < OUTPUTS; i++) {
            cells.set(INPUTS + i, ItemStack.EMPTY);
        }
    }

    /**
     * The Recipe Book draft of this recipe for {@code worker} (empty: a table mode runs on any Crafter): a new manual
     * recipe with the mode, the switches, each used input cell as an exact input of its amount and the outputs. Save
     * builds it with {@link RecipeDraft#build}, as the editor does.
     */
    public RecipeDraft draft(Optional<WorkerType> worker) {
        RecipeDraft draft = RecipeDraft.empty().withMode(mode).withSubstitutes(substitutes).withWorker(worker);
        for (int place = 0; place < RecipeDraft.GRID; place++) {
            int cell = cellOf(mode, place);
            ItemStack stack = cell < 0 ? ItemStack.EMPTY : cells.get(cell);
            if (!stack.isEmpty()) {
                draft = draft.withInput(place,
                        RecipeDraft.Slot.of(StorageKeys.of(ItemKey.of(stack)), stack.getCount()));
            }
        }
        for (int i = 0; i < OUTPUTS; i++) {
            ItemStack stack = cells.get(INPUTS + i);
            if (!stack.isEmpty() && usesOutput(mode, i)) {
                draft = draft.withOutput(i, new PatternOutput(StorageKeys.of(ItemKey.of(stack)), stack.getCount(), 1f));
            }
        }
        return draft;
    }

    /** Sets the mode and switches the menu's data slots report on the client's mirror. */
    void mirror(Recipe.Mode mode, Recipe.Substitutes substitutes) {
        this.mode = mode;
        this.substitutes = substitutes;
    }

    @Override
    public int getContainerSize() {
        return SIZE;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : cells) {
            if (!stack.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return slot < 0 || slot >= SIZE ? ItemStack.EMPTY : cells.get(slot);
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

    /** Only the client's slot sync sets cells this way; the server changes them through {@link #setGhost}. */
    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot >= 0 && slot < SIZE) {
            cells.set(slot, stack);
        }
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
        output.putString(MODE, mode.name());
        if (substitutes.items()) {
            output.putBoolean(ITEM_SUBSTITUTES, true);
        }
        if (substitutes.fluids()) {
            output.putBoolean(FLUID_SUBSTITUTES, true);
        }
        if (!isEmpty()) {
            PortSaving.saveAllItems(output.child(CELLS), cells, false);
        }
    }

    public void load(ValueInput input) {
        cells.clear();
        PortSaving.loadAllItems(input.childOrEmpty(CELLS), cells);
        mode = byName(input.getStringOr(MODE, ""));
        substitutes = new Recipe.Substitutes(input.getBooleanOr(ITEM_SUBSTITUTES, false),
                input.getBooleanOr(FLUID_SUBSTITUTES, false));
    }

    /** The mode saved as {@code name}; crafting for an unknown one. */
    static Recipe.Mode byName(String name) {
        for (Recipe.Mode each : MODES) {
            if (each.name().equals(name)) {
                return each;
            }
        }
        return Recipe.Mode.CRAFTING;
    }

    /** The mode with tab index {@code index}, or null for none. */
    static Recipe.@Nullable Mode byIndex(int index) {
        return index >= 0 && index < MODES.size() ? MODES.get(index) : null;
    }
}
