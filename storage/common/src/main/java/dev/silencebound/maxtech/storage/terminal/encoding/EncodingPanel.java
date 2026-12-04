package dev.silencebound.maxtech.storage.terminal.encoding;

import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.network.ResourcePicks;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The encoding terminal's part of the terminal menu: ghost slots over its {@link EncodingState} (nine inputs, three
 * processing outputs and the big result slot of a table mode, which shows output 0). A ghost slot never holds a real
 * item: {@link #click} reads what the cursor or a hotbar slot holds and leaves the player's items alone, and every
 * other click on it does nothing. The mode, cells and settings reach the client as one recipe
 * ({@code EncodingPayloads.Sync}); the client's panel reads its mirror. Positions follow an {@link EncodingLayout}; the
 * client moves them to its screen's ({@link #relayout}).
 */
public final class EncodingPanel {
    /** Where the player's inventory starts, item corner of its first slot. */
    public static final int INVENTORY_X = 9;
    /** The input grid's first item corner x. */
    public static final int INPUT_X = 10;
    /** The processing outputs' item corner x, a column of three. */
    public static final int OUTPUT_X = 99;
    /** A table mode's big result slot (26 x 26 from {@link #RESULT_X} - 5) item corner x. */
    public static final int RESULT_X = 99;

    /** {@link #action} codes, in the low four bits of the action's key id; the argument above them. */
    public static final int SET_MODE = 0;
    public static final int CLEAR = 1;
    public static final int TOGGLE_ITEM_SUBSTITUTES = 2;
    public static final int TOGGLE_FLUID_SUBSTITUTES = 3;
    private static final int OP_BITS = 4;
    /** The action the Recipe Book's New sends: every cell emptied, the mode kept. */
    public static final int NEW_RECIPE = CLEAR;

    private final EncodingState state;
    private final List<Slot> slots = new ArrayList<>(EncodingState.SIZE + 1);
    private EncodingLayout layout = EncodingLayout.DEFAULT;

    private EncodingPanel(EncodingState state) {
        this.state = state;
        for (int cell = 0; cell < EncodingState.INPUTS; cell++) {
            slots.add(new GhostSlot(this, cell, inputX(cell), inputY(layout, cell)));
        }
        for (int i = 0; i < EncodingState.OUTPUTS; i++) {
            slots.add(new GhostSlot(this, EncodingState.INPUTS + i, OUTPUT_X, outputY(layout, i)));
        }
        slots.add(new ResultSlot(this, RESULT_X, layout.resultY()));
    }

    /** The server's panel over a terminal's state. */
    public static EncodingPanel server(EncodingState state) {
        return new EncodingPanel(state);
    }

    /** The client's panel over a mirror state the server's sync fills. */
    public static EncodingPanel client() {
        return new EncodingPanel(EncodingState.detached());
    }

    private static int inputX(int cell) {
        return INPUT_X + cell % 3 * EncodingLayout.CELL;
    }

    private static int inputY(EncodingLayout layout, int cell) {
        return layout.inputY() + cell / 3 * EncodingLayout.CELL;
    }

    private static int outputY(EncodingLayout layout, int output) {
        return layout.inputY() + output * EncodingLayout.CELL;
    }

    /** The ghost slots in menu order: inputs, processing outputs, the table result. */
    public List<Slot> slots() {
        return slots;
    }

    public EncodingLayout layout() {
        return layout;
    }

    /**
     * Makes the slots anew at {@code next}'s places, same order and cells ({@code Slot} positions are final); the menu
     * puts them in place of the old ones. Client only.
     */
    public void relayout(EncodingLayout next) {
        layout = next;
        for (int cell = 0; cell < EncodingState.INPUTS; cell++) {
            slots.set(cell, new GhostSlot(this, cell, inputX(cell), inputY(next, cell)));
        }
        for (int i = 0; i < EncodingState.OUTPUTS; i++) {
            slots.set(EncodingState.INPUTS + i,
                    new GhostSlot(this, EncodingState.INPUTS + i, OUTPUT_X, outputY(next, i)));
        }
        slots.set(EncodingState.SIZE, new ResultSlot(this, RESULT_X, next.resultY()));
    }

    /** The mode, the same on both sides once the sync arrived. */
    public Recipe.Mode mode() {
        return state.mode();
    }

    public Recipe.Substitutes substitutes() {
        return state.substitutes();
    }

    /** The state: the terminal's on the server, the mirror of the server's on the client. */
    public EncodingState state() {
        return state;
    }

    /** The key id of an {@code ENCODING} terminal action doing {@code op} with {@code argument}. */
    public static int action(int op, int argument) {
        return argument << OP_BITS | op;
    }

    /** Runs an {@code ENCODING} action's key id on the server; false for one no client of ours sends. */
    public boolean apply(int keyId, Level level) {
        if (keyId < 0) {
            return false;
        }
        int op = keyId & ((1 << OP_BITS) - 1);
        int argument = keyId >>> OP_BITS;
        Recipe.Substitutes now = state.substitutes();
        switch (op) {
            case SET_MODE -> {
                Recipe.Mode mode = EncodingState.byIndex(argument);
                if (mode == null) {
                    return false;
                }
                state.setMode(mode, level);
            }
            case CLEAR -> state.clear();
            case TOGGLE_ITEM_SUBSTITUTES -> state.setSubstitutes(new Recipe.Substitutes(!now.items(), now.fluids()));
            case TOGGLE_FLUID_SUBSTITUTES -> state.setSubstitutes(new Recipe.Substitutes(now.items(), !now.fluids()));
            default -> {
                return false;
            }
        }
        return true;
    }

    /** Whether {@code slot} is one of this panel's ghost slots. */
    public static boolean isGhost(Slot slot) {
        return slot instanceof GhostSlot || slot instanceof ResultSlot;
    }

    /** Whether {@code slot} is a table mode's result slot. */
    public static boolean isResult(Slot slot) {
        return slot instanceof ResultSlot;
    }

    /** The cell a ghost slot shows (outputs from 9; the result is output 0), or -1 for any other slot. */
    public static int cellOf(Slot slot) {
        return isGhost(slot) ? slot.getContainerSlot() : -1;
    }

    /**
     * A click on ghost slot {@code slot} with the menu's cursor {@code carried}: a left click puts a ghost of the
     * cursor's whole stack, a right click a ghost of one, a shift-click the fluid the cursor's item holds (a bucket of
     * it), a hotbar key a ghost of that hotbar stack; an empty cursor clears the cell, as a shift-click does. On a
     * table mode's result, left and right step through stonecutting's recipes. The cursor, the inventory and the slot's
     * real contents never change; the client waits for the server's sync.
     */
    public void click(Slot slot, int button, ClickType type, ItemStack carried, Player player) {
        if (player.level().isClientSide()) {
            return;
        }
        Level level = player.level();
        if (slot instanceof ResultSlot) {
            if (type == ClickType.PICKUP) {
                state.cycle(level, button == 1 ? -1 : 1);
            }
            return;
        }
        if (!(slot instanceof GhostSlot ghost) || !ghost.isActive()) {
            return;
        }
        int cell = ghost.getContainerSlot();
        switch (type) {
            case PICKUP -> {
                if (carried.isEmpty()) {
                    state.setKey(cell, null, 0, level);
                } else {
                    state.setGhost(cell, carried, button == 1 ? 1 : carried.getCount(), level);
                }
            }
            case QUICK_MOVE -> {
                Optional<StoredKey<?>> fluid = carried.isEmpty()
                        ? Optional.empty()
                        : ResourcePicks.contained(carried, true).filter(key -> key.type() != ResourceTypes.ITEM);
                if (fluid.isPresent()) {
                    state.setKey(cell, fluid.get(), fluid.get().type().unit().perBucket(), level);
                } else {
                    state.setKey(cell, null, 0, level);
                }
            }
            case SWAP -> {
                ItemStack from = button >= 0 && button < player.getInventory().getContainerSize()
                        ? player.getInventory().getItem(button)
                        : ItemStack.EMPTY;
                state.setGhost(cell, from, from.getCount(), level);
            }
            default -> {
            }
        }
    }

    /** An input or processing output cell; shown only where the mode uses it. */
    private static final class GhostSlot extends Slot {
        private final EncodingPanel panel;

        GhostSlot(EncodingPanel panel, int cell, int x, int y) {
            super(panel.state, cell, x, y);
            this.panel = panel;
        }

        @Override
        public boolean isActive() {
            int cell = getContainerSlot();
            Recipe.Mode mode = panel.mode();
            return cell < EncodingState.INPUTS ? EncodingRecipe.usesInput(mode, cell) : mode == Recipe.Mode.PROCESSING;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public ItemStack remove(int amount) {
            return ItemStack.EMPTY;
        }

        @Override
        public void set(ItemStack stack) {
        }
    }

    /** A table mode's found output: output cell 0 in the big slot; never taken. */
    private static final class ResultSlot extends Slot {
        private final EncodingPanel panel;

        ResultSlot(EncodingPanel panel, int x, int y) {
            super(panel.state, EncodingState.INPUTS, x, y);
            this.panel = panel;
        }

        @Override
        public boolean isActive() {
            return panel.mode() != Recipe.Mode.PROCESSING;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public ItemStack remove(int amount) {
            return ItemStack.EMPTY;
        }

        @Override
        public void set(ItemStack stack) {
        }
    }
}
