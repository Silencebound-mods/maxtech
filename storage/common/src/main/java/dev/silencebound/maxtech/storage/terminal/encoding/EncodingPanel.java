package dev.silencebound.maxtech.storage.terminal.encoding;

import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The encoding terminal's part of the terminal menu: ghost slots over its {@link EncodingState} (nine inputs, three
 * processing outputs and the big result slot of a table mode, which shows output 0) and two data slots for the mode and
 * the substitute switches. A ghost slot never holds a real item: {@link #click} copies what the cursor or a hotbar slot
 * holds and leaves the player's items alone, and every other click on it does nothing. Positions are the screen's (190
 * x 288 window); the server keeps the same ones.
 */
public final class EncodingPanel {
    /** Where the player's inventory starts, item corner of its first slot. */
    public static final int INVENTORY_X = 9;
    public static final int INVENTORY_Y = 207;
    /** The input grid's first item corner. */
    public static final int INPUT_X = 10;
    public static final int INPUT_Y = 136;
    /** The processing outputs' first item corner, a column of three. */
    public static final int OUTPUT_X = 99;
    public static final int OUTPUT_Y = 136;
    /** A table mode's big result slot (26 x 26 from {@link #RESULT_X} - 5) item corner. */
    public static final int RESULT_X = 99;
    public static final int RESULT_Y = 155;
    /** Data slot fields. */
    static final int MODE = 0;
    static final int SUBSTITUTES = 1;
    private static final int DATA = 2;

    /** {@link #action} codes, in the low four bits of the action's key id; the argument above them. */
    public static final int SET_MODE = 0;
    public static final int CLEAR = 1;
    public static final int TOGGLE_ITEM_SUBSTITUTES = 2;
    public static final int TOGGLE_FLUID_SUBSTITUTES = 3;
    private static final int OP_BITS = 4;

    private final EncodingState state;
    private final ContainerData data;
    private final List<Slot> slots = new ArrayList<>(EncodingState.SIZE + 1);

    private EncodingPanel(EncodingState state, ContainerData data) {
        this.state = state;
        this.data = data;
        for (int cell = 0; cell < EncodingState.INPUTS; cell++) {
            slots.add(new GhostSlot(this, cell, INPUT_X + cell % 3 * 18, INPUT_Y + cell / 3 * 18));
        }
        for (int i = 0; i < EncodingState.OUTPUTS; i++) {
            slots.add(new GhostSlot(this, EncodingState.INPUTS + i, OUTPUT_X, OUTPUT_Y + i * 18));
        }
        slots.add(new ResultSlot(this, RESULT_X, RESULT_Y));
    }

    /** The server's panel over a terminal's state. */
    public static EncodingPanel server(EncodingState state) {
        return new EncodingPanel(state, new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case MODE -> EncodingState.MODES.indexOf(state.mode());
                    case SUBSTITUTES -> (state.substitutes().items() ? 1 : 0) | (state.substitutes().fluids() ? 2 : 0);
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {
            }

            @Override
            public int getCount() {
                return DATA;
            }
        });
    }

    /** The client's panel: a mirror state, the mode and switches from the data slots. */
    public static EncodingPanel client() {
        return new EncodingPanel(EncodingState.detached(), new SimpleContainerData(DATA));
    }

    /** The ghost slots in menu order: inputs, processing outputs, the table result. */
    public List<Slot> slots() {
        return slots;
    }

    public ContainerData data() {
        return data;
    }

    /** The mode as the data slot tells, so the same on both sides. */
    public Recipe.Mode mode() {
        Recipe.Mode mode = EncodingState.byIndex(data.get(MODE));
        return mode == null ? Recipe.Mode.CRAFTING : mode;
    }

    public Recipe.Substitutes substitutes() {
        int bits = data.get(SUBSTITUTES);
        return new Recipe.Substitutes((bits & 1) != 0, (bits & 2) != 0);
    }

    /** The state: the terminal's on the server, a mirror of the synced slots on the client. */
    public EncodingState state() {
        state.mirror(mode(), substitutes());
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

    /**
     * A click on ghost slot {@code slot} with the menu's cursor {@code carried}: a left click puts a ghost of the
     * cursor's whole stack, a right click a ghost of one, a hotbar key a ghost of that hotbar stack; an empty cursor or
     * a shift-click empties the cell. On a table mode's result, left and right step through stonecutting's recipes. The
     * cursor, the inventory and the slot's real contents never change; the client waits for the server's slots.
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
                    state.setGhost(cell, ItemStack.EMPTY, 0, level);
                } else {
                    state.setGhost(cell, carried, button == 1 ? 1 : carried.getCount(), level);
                }
            }
            case QUICK_MOVE -> state.setGhost(cell, ItemStack.EMPTY, 0, level);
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
            return cell < EncodingState.INPUTS ? EncodingState.usesInput(mode, cell) : mode == Recipe.Mode.PROCESSING;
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
    }
}
