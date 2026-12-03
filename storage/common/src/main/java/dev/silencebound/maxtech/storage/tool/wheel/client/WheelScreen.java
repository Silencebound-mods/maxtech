package dev.silencebound.maxtech.storage.tool.wheel.client;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.KeyEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.tool.wheel.RequestWheel;
import dev.silencebound.maxtech.storage.tool.wheel.WheelContent;
import dev.silencebound.maxtech.storage.tool.wheel.WheelLayout;
import dev.silencebound.maxtech.storage.tool.wheel.WheelPins;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The request wheel: eight slots on a ring, each showing a pinned item. A click on a slot's sector pulls its item (a
 * stack; shift one, control as many as fit, {@link RequestWheel.Pull}); the server decides what moves. "Edit" shows the
 * player's inventory below the ring: drag an item from it onto a slot (or press it and click a slot) to pin it, and
 * right-click a slot to clear it; a recipe viewer's ingredient dropped on a slot pins it too. Pins live on the server
 * ({@link RequestWheel.Pin}); the screen shows what the server last sent. The wheel key or Escape closes it. Does not
 * pause the game. Client only.
 */
public final class WheelScreen extends ExtractScreen {
    private static final int BOX = 24;
    private static final int CELL = 18;
    private static final int GRID_COLUMNS = 9;
    private static final int GRID_ROWS = 4;
    private static final int BUTTON_W = 36;
    private static final int BUTTON_H = 14;

    private final @Nullable ItemKey[] pins = new ItemKey[WheelPins.SLOTS];
    private boolean editing;
    /** The inventory item picked up for pinning, null for none. */
    private @Nullable ItemKey held;
    private int centerX;
    private int centerY;

    private WheelScreen(List<Optional<ItemKey>> slots) {
        super(Component.translatable(WheelContent.TITLE_KEY));
        apply(slots);
    }

    /** Shows the pins the server sent: opens the wheel when no screen is open, updates it when it is already open. */
    public static void show(List<Optional<ItemKey>> slots) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof WheelScreen open) {
            open.apply(slots);
        } else if (minecraft.screen == null && minecraft.player != null) {
            minecraft.setScreen(new WheelScreen(slots));
        }
    }

    private void apply(List<Optional<ItemKey>> slots) {
        for (int i = 0; i < pins.length; i++) {
            pins[i] = i < slots.size() ? slots.get(i).orElse(null) : null;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        centerX = width / 2;
        centerY = Math.max(WheelLayout.RADIUS + BOX / 2 + 14, height / 2 - 34);
    }

    /** Where slot {@code slot} is on the screen, for a recipe viewer's drag. */
    public Rect2i slotArea(int slot) {
        return new Rect2i(centerX + WheelLayout.offsetX(slot) - BOX / 2, centerY + WheelLayout.offsetY(slot) - BOX / 2,
                BOX, BOX);
    }

    /** The ring's bounds on the screen, for a recipe viewer to lay its list out beside. */
    public Rect2i bounds() {
        int half = WheelLayout.RADIUS + BOX / 2;
        return new Rect2i(centerX - half, centerY - half, 2 * half, 2 * half);
    }

    /** A recipe viewer's ingredient dropped on slot {@code slot}: pins it. */
    public void dropOnSlot(int slot, ItemKey key) {
        pin(slot, key);
    }

    private void pin(int slot, @Nullable ItemKey key) {
        if (slot < 0 || slot >= pins.length) {
            return;
        }
        pins[slot] = key;
        Platform.get().network().sendToServer(new RequestWheel.Pin(slot, Optional.ofNullable(key)));
    }

    private int slotAt(double mouseX, double mouseY) {
        return WheelLayout.slotAt(mouseX - centerX, mouseY - centerY);
    }

    private int gridLeft() {
        return centerX - GRID_COLUMNS * CELL / 2;
    }

    private int gridTop() {
        return centerY + WheelLayout.RADIUS + BOX / 2 + 8;
    }

    /** The main inventory slot (0..35, hotbar last in the grid) under the pointer while editing; -1 for none. */
    private int cellAt(double mouseX, double mouseY) {
        if (!editing) {
            return -1;
        }
        int column = (int) Math.floor((mouseX - gridLeft()) / CELL);
        int row = (int) Math.floor((mouseY - gridTop()) / CELL);
        if (column < 0 || column >= GRID_COLUMNS || row < 0 || row >= GRID_ROWS) {
            return -1;
        }
        // Rows show the main inventory first and the hotbar last, as the inventory screen does.
        return row == GRID_ROWS - 1 ? column : Inventory.getSelectionSize() + (row * GRID_COLUMNS) + column;
    }

    private boolean overButton(double mouseX, double mouseY) {
        int x = centerX - BUTTON_W / 2;
        int y = centerY - BUTTON_H / 2;
        return mouseX >= x && mouseX < x + BUTTON_W && mouseY >= y && mouseY < y + BUTTON_H;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x();
        double y = event.y();
        if (overButton(x, y)) {
            if (event.button() == 0) {
                editing = !editing;
                held = null;
            }
            return true;
        }
        int cell = cellAt(x, y);
        if (cell >= 0 && event.button() == 0) {
            ItemStack stack = minecraft == null || minecraft.player == null
                    ? ItemStack.EMPTY
                    : minecraft.player.getInventory().getItem(cell);
            held = stack.isEmpty() ? null : ItemKey.of(stack.copyWithCount(1));
            return true;
        }
        int slot = slotAt(x, y);
        if (slot >= 0) {
            click(slot, event);
            return true;
        }
        held = null;
        return super.mouseClicked(event, doubleClick);
    }

    private void click(int slot, MouseButtonEvent event) {
        if (editing) {
            if (event.button() == 1) {
                pin(slot, null);
            } else if (event.button() == 0 && held != null) {
                pin(slot, held);
                held = null;
            }
        } else if (event.button() == 0 && pins[slot] != null) {
            RequestWheel.Mode mode = event.hasControlDown()
                    ? RequestWheel.Mode.FILL
                    : event.hasShiftDown() ? RequestWheel.Mode.ONE : RequestWheel.Mode.STACK;
            Platform.get().network().sendToServer(new RequestWheel.Pull(slot, mode.index()));
        }
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        // A drag from the inventory ends on a slot: pin there. Released elsewhere the item stays picked up.
        int slot = event.button() == 0 && editing && held != null ? slotAt(event.x(), event.y()) : -1;
        if (slot >= 0) {
            pin(slot, held);
            held = null;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (WheelKeys.isOpen(event.key(), event.scancode())) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        int hovered = slotAt(mouseX, mouseY);
        if (overButton(mouseX, mouseY)) {
            hovered = -1;
        }
        for (int slot = 0; slot < pins.length; slot++) {
            Rect2i area = slotArea(slot);
            AccentFrame.button(graphics, font, area.getX(), area.getY(), BOX, BOX, Component.empty(), slot == hovered);
            ItemKey key = pins[slot];
            if (key != null) {
                graphics.item(key.toStack(1), area.getX() + (BOX - 16) / 2, area.getY() + (BOX - 16) / 2);
            } else {
                graphics.text(font, "+", area.getX() + BOX / 2 - 2, area.getY() + BOX / 2 - 4,
                        editing ? AccentFrame.label() : AccentFrame.slotEdge());
            }
        }
        AccentFrame.button(graphics, font, centerX - BUTTON_W / 2, centerY - BUTTON_H / 2, BUTTON_W, BUTTON_H,
                Component.translatable(editing ? WheelContent.DONE_KEY : WheelContent.EDIT_KEY),
                overButton(mouseX, mouseY));
        Component hint = Component.translatable(editing ? WheelContent.HINT_EDIT_KEY : WheelContent.HINT_KEY);
        graphics.centeredText(font, hint, centerX, Math.max(4, centerY - WheelLayout.RADIUS - BOX / 2 - 12),
                AccentFrame.label());
        if (editing) {
            extractGrid(graphics, mouseX, mouseY);
        }
        if (hovered >= 0 && pins[hovered] != null && !overButton(mouseX, mouseY)) {
            graphics.setTooltipForNextFrame(font, pins[hovered].toStack(1), mouseX, mouseY);
        }
        if (hovered >= 0 && pins[hovered] == null && !editing && !overButton(mouseX, mouseY)) {
            graphics.setComponentTooltipForNextFrame(font, List.of(Component.translatable(WheelContent.EMPTY_TIP_KEY)),
                    mouseX, mouseY);
        }
        ItemKey carried = held;
        if (carried != null) {
            graphics.item(carried.toStack(1), mouseX - 8, mouseY - 8, 0);
        }
    }

    private void extractGrid(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (minecraft == null || minecraft.player == null) {
            return;
        }
        Inventory inventory = minecraft.player.getInventory();
        int hovered = cellAt(mouseX, mouseY);
        for (int row = 0; row < GRID_ROWS; row++) {
            for (int column = 0; column < GRID_COLUMNS; column++) {
                int index = row == GRID_ROWS - 1 ? column : Inventory.getSelectionSize() + row * GRID_COLUMNS + column;
                int x = gridLeft() + column * CELL;
                int y = gridTop() + row * CELL;
                graphics.fill(x, y, x + CELL - 1, y + CELL - 1,
                        index == hovered ? AccentFrame.slotEdge() : AccentFrame.slot());
                ItemStack stack = inventory.getItem(index);
                if (!stack.isEmpty()) {
                    graphics.item(stack, x + 1, y + 1);
                }
            }
        }
    }
}
