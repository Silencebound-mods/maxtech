package dev.silencebound.maxtech.storage.crafting.terminal.client;

import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.Icon;
import dev.silencebound.maxtech.lib.api.client.gui.IconButton;
import dev.silencebound.maxtech.lib.api.client.gui.ScrollBar;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.client.gui.ScreenComponents;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.crafting.client.KeyDisplay;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternContent;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternItem;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternDraft;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternEncoder;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternPanel;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternPanel.Action;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTerminalContent;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import dev.silencebound.maxtech.storage.terminal.TerminalLayout;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The pattern terminal's panel inside the terminal screen (B09 item 30), in the place of the item grid's last four rows
 * ({@link TerminalLayout}): the mode tabs (crafting, processing, stonecutting, smithing) two by two with Substitutions
 * and Advanced under them, the inputs (a three by three grid for the tables; for processing 16 at a time of up to the
 * server's input cap, scrolled by the bar or the wheel), Clear over the encode arrow with x2 and /2 under it for
 * processing, the outputs, and while Advanced edits a processing pattern the face, returned and tag buttons of the
 * selected input. An empty-handed click selects a slot; a click on the item grid then sets it without moving any item
 * ({@link PatternPanel.Ghost}), and dragging an entry from the grid onto a slot does the same. The last encode result
 * shows in the status line. Every edit is a terminal button. Client only.
 */
public final class PatternPanelView {
    private static final String FACES = "DUNSWE";
    private static final int SELECTED = 0x6046B2BD;
    private static final Icon ARROW = Icon.glyph("....................#....", "....................##...",
            "....................###..", "....................####.", "#########################",
            "#########################", "....................####.", "....................###..",
            "....................##...", "....................#....");
    private static final Icon CLEAR = Icon.glyph("#....#", ".#..#.", "..##..", "..##..", ".#..#.", "#....#");
    /** Substitutions: a tag's hash. */
    private static final Icon SUBSTITUTIONS = Icon.glyph("..#..#..", "########", "..#..#..", "..#..#..", "########",
            "..#..#..");
    /** Advanced: three sliders. */
    private static final Icon ADVANCED = Icon.glyph("##.#####", "........", "#####.##", "........", "###.####");

    /** Whether the advanced panel is open; kept between openings. */
    private static boolean advanced;

    private final TerminalMenu menu;
    private final PatternPanel panel;
    private TerminalLayout layout;
    private Font font = Minecraft.getInstance().font;
    /** The slot a grid click sets and the advanced panel edits, -1 for none. */
    private int selected = -1;
    /** Rows of processing inputs scrolled past. */
    private int scroll;
    private @Nullable ScrollBar scrollBar;
    private int left;
    private int top;
    private final List<AbstractWidget> advancedButtons = new ArrayList<>(3);
    private final List<AbstractWidget> scaleButtons = new ArrayList<>(2);

    public PatternPanelView(TerminalMenu menu, PatternPanel panel) {
        this.menu = menu;
        this.panel = panel;
        this.layout = menu.layout();
    }

    /** Adds the panel's widgets for a screen whose panel's top left is ({@code left}, {@code top}). */
    public void init(int left, int top, Consumer<AbstractWidget> add) {
        this.left = left;
        // The screen may have moved the menu to another size since this view was made.
        this.layout = menu.layout();
        this.font = Minecraft.getInstance().font;
        this.top = top;
        advancedButtons.clear();
        scaleButtons.clear();
        modeTab(add, 0, Items.CRAFTING_TABLE, PatternDraft.Mode.CRAFTING, PatternTerminalContent.CRAFTING_KEY,
                Action.MODE_CRAFTING);
        modeTab(add, 1, Items.FURNACE, PatternDraft.Mode.PROCESSING, PatternTerminalContent.PROCESSING_KEY,
                Action.MODE_PROCESSING);
        modeTab(add, 2, Items.STONECUTTER, PatternDraft.Mode.STONECUTTING, PatternTerminalContent.STONECUTTING_KEY,
                Action.MODE_STONECUTTING);
        modeTab(add, 3, Items.SMITHING_TABLE, PatternDraft.Mode.SMITHING, PatternTerminalContent.SMITHING_KEY,
                Action.MODE_SMITHING);
        add.accept(IconButton
                .toggle(left + layout.toggleX(0), top + layout.toggleY(), SUBSTITUTIONS,
                        () -> panel.draft().substitutions(),
                        () -> lines(
                                panel.draft().substitutions()
                                        ? PatternTerminalContent.SUBSTITUTIONS_ON_KEY
                                        : PatternTerminalContent.SUBSTITUTIONS_OFF_KEY,
                                PatternTerminalContent.SUBSTITUTIONS_HINT_KEY),
                        () -> send(Action.SUBSTITUTE, 0))
                .enabled(() -> panel.draft().hasTags()));
        add.accept(IconButton.toggle(left + layout.toggleX(1), top + layout.toggleY(), ADVANCED, () -> advanced,
                () -> lines(advanced ? PatternTerminalContent.ADVANCED_ON_KEY : PatternTerminalContent.ADVANCED_OFF_KEY,
                        PatternTerminalContent.ADVANCED_CRAFTING_KEY, PatternTerminalContent.ADVANCED_HINT_KEY),
                () -> {
                    advanced = !advanced;
                    updateVisibility();
                }));
        add.accept(IconButton.of(left + layout.patternClearX(), top + layout.patternClearY(), CLEAR,
                Component.translatable(PatternTerminalContent.CLEAR_KEY), () -> send(Action.CLEAR, 0)));
        IconButton encode = IconButton.of(left + TerminalLayout.ENCODE_X, top + layout.encodeY(), ARROW,
                Component.translatable(PatternTerminalContent.ENCODE_KEY), () -> send(Action.ENCODE, 0));
        encode.setWidth(TerminalLayout.ENCODE_WIDTH);
        add.accept(encode);
        scaleButton(add, true);
        scaleButton(add, false);
        ScrollBar bar = new ScrollBar(left + TerminalLayout.PATTERN_SCROLL_X, top + layout.patternScrollY(),
                TerminalLayout.PATTERN_SCROLL_WIDTH, layout.patternScrollHeight(), new ScrollBar.Model() {
                    @Override
                    public int total() {
                        return inputRows();
                    }

                    @Override
                    public int visible() {
                        return TerminalLayout.PATTERN_INPUT_ROWS;
                    }

                    @Override
                    public int offset() {
                        return scroll;
                    }

                    @Override
                    public void scrollTo(int offset) {
                        scrollRows(offset);
                    }
                });
        scrollBar = bar;
        add.accept(bar);
        advancedButtons.add(
                editButton(add, 0, this::faceLabel, this::editable, Action.FACE, this::faceKey, this::faceTooltip));
        advancedButtons.add(editButton(add, 1, () -> Component.literal("R"), this::editable, Action.RETURNED,
                () -> editable() && selectedInput().returned() ? 1 : 0, key -> Component.translatable(
                        key == 1 ? PatternTerminalContent.RETURNED_ON_KEY : PatternTerminalContent.RETURNED_OFF_KEY)));
        advancedButtons.add(
                editButton(add, 2, () -> Component.literal("#"), () -> editable() && selectedInput().tag().isPresent(),
                        Action.EXACT, this::tagKey, key -> Component.translatable(switch (key) {
                            case 1 -> PatternTerminalContent.TAG_LOCKED_KEY;
                            case 2 -> PatternTerminalContent.TAG_ANY_KEY;
                            default -> PatternTerminalContent.TAG_NONE_KEY;
                        })));
        updateVisibility();
    }

    /** Lang keys as lines of one tooltip. */
    private static Component lines(String... keys) {
        MutableComponent text = Component.translatable(keys[0]);
        for (int i = 1; i < keys.length; i++) {
            text.append("\n").append(Component.translatable(keys[i]));
        }
        return text;
    }

    /** A mode tab showing a block's item, named in its tooltip; the current mode is lit. */
    private void modeTab(Consumer<AbstractWidget> add, int tab, Item item, PatternDraft.Mode mode, String key,
            Action action) {
        add.accept(IconButton.toggle(left + layout.modeX(tab), top + layout.modeY(tab), Icon.item(new ItemStack(item)),
                () -> panel.draft().mode() == mode, () -> Component.translatable(key), () -> {
                    if (panel.draft().mode() != mode) {
                        send(action, 0);
                    }
                }));
    }

    /**
     * x2 ({@code multiply}) or /2: scales every amount of a processing draft, by 8 with shift held; greyed out with the
     * reason in its tooltip while the draft refuses.
     */
    private void scaleButton(Consumer<AbstractWidget> add, boolean multiply) {
        AccentButton button = AccentButton.dynamic(left + layout.scaleX(multiply), top + layout.scaleY(),
                TerminalLayout.SCALE_WIDTH, TerminalLayout.SCALE_HEIGHT,
                () -> Component.translatable(
                        multiply ? PatternTerminalContent.SCALE_UP_KEY : PatternTerminalContent.SCALE_DOWN_KEY,
                        scaleFactor()),
                () -> panel.draft().scaleBlock(scaleFactor(), multiply) == null,
                input -> send(multiply ? Action.MULTIPLY : Action.DIVIDE, input.hasShiftDown() ? 1 : 0));
        button.tooltip(() -> scaleKey(multiply), key -> scaleTooltip(key, multiply));
        scaleButtons.add(button);
        add.accept(button);
    }

    /** One of the advanced panel's buttons, number {@code row} in the fourth row, acting on the selected input. */
    private AccentButton editButton(Consumer<AbstractWidget> add, int row, Supplier<Component> label,
            BooleanSupplier enabled, Action action, IntSupplier tooltipKey, IntFunction<Component> tooltip) {
        AccentButton button = AccentButton
                .dynamic(left + layout.editX(row), top + layout.editY(), TerminalLayout.BUTTON, TerminalLayout.BUTTON,
                        label, enabled, input -> send(action, selected))
                .lit(() -> (row == 1 && editable() && selectedInput().returned())
                        || (row == 2 && editable() && selectedInput().tag().isPresent() && !selectedInput().exact()));
        button.tooltip(tooltipKey, tooltip);
        add.accept(button);
        return button;
    }

    /** 8 while shift is held, else 2 ({@link PatternPanel#scaleFactor}). */
    private static int scaleFactor() {
        return PatternPanel.scaleFactor(Screen.hasShiftDown() ? 1 : 0);
    }

    /** The scale tooltip's state: why it is refused (0 for not) and whether shift is held. */
    private int scaleKey(boolean multiply) {
        int factor = scaleFactor();
        PatternDraft.ScaleBlock block = panel.draft().scaleBlock(factor, multiply);
        int reason = block == null ? 0 : switch (block) {
            case NOT_WHOLE -> 1;
            case TOO_LARGE -> 2;
            case EMPTY, NOT_PROCESSING -> 3;
        };
        return reason * 16 + factor;
    }

    private static Component scaleTooltip(int key, boolean multiply) {
        int factor = key % 16;
        int reason = key / 16;
        return switch (reason) {
            case 0 -> Component.translatable(
                    multiply ? PatternTerminalContent.SCALE_UP_HINT_KEY : PatternTerminalContent.SCALE_DOWN_HINT_KEY);
            case 1 -> Component.translatable(PatternTerminalContent.SCALE_NOT_WHOLE_KEY, factor);
            case 2 -> Component.translatable(PatternTerminalContent.SCALE_TOO_LARGE_KEY, PatternCodecs.MAX_AMOUNT);
            default -> Component.translatable(PatternTerminalContent.SCALE_EMPTY_KEY);
        };
    }

    private void send(Action action, int slot) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action.button(slot));
        }
    }

    /** Shows the advanced buttons only while they edit a processing pattern, and x2, /2 and the scroll bar likewise. */
    private void updateVisibility() {
        for (AbstractWidget button : advancedButtons) {
            button.visible = advancedShown();
        }
        boolean processing = panel.draft().mode() == PatternDraft.Mode.PROCESSING;
        for (AbstractWidget button : scaleButtons) {
            button.visible = processing;
        }
        ScrollBar bar = scrollBar;
        if (bar != null) {
            bar.visible = processing;
        }
    }

    /** Drops a selection the current mode does not use and keeps the scroll in range; called every client tick. */
    public void tick() {
        if (selected >= 0 && !used(selected)) {
            selected = -1;
        }
        scrollRows(scroll);
        updateVisibility();
    }

    /**
     * Input slots the mode offers: the table's own, or for processing the server's cap, more while a loaded pattern
     * fills slots above a lowered one.
     */
    private int inputSlots() {
        PatternDraft draft = panel.draft();
        if (draft.mode().table()) {
            return draft.mode().inputs();
        }
        int slots = panel.inputCap();
        for (int i = draft.inputs().size() - 1; i >= slots; i--) {
            if (draft.inputs().get(i).isPresent()) {
                return i + 1;
            }
        }
        return slots;
    }

    /** Rows of the processing input grid, at least the rows that show. */
    private int inputRows() {
        int columns = TerminalLayout.PATTERN_INPUT_COLUMNS;
        return Math.max(TerminalLayout.PATTERN_INPUT_ROWS, (inputSlots() + columns - 1) / columns);
    }

    private void scrollRows(int rows) {
        scroll = Math.clamp(rows, 0, ScrollBar.maxOffset(inputRows(), TerminalLayout.PATTERN_INPUT_ROWS));
    }

    /** Columns of the input grid: three for the tables, four for processing. */
    private int columns() {
        return panel.draft().mode().table() ? 3 : TerminalLayout.PATTERN_INPUT_COLUMNS;
    }

    /** The grid cell input slot {@code slot} shows in, or -1 while it is scrolled out of view or unused. */
    private int cellOf(int slot) {
        if (slot < 0 || slot >= inputSlots()) {
            return -1;
        }
        if (panel.draft().mode().table()) {
            return slot;
        }
        int cell = slot - scroll * TerminalLayout.PATTERN_INPUT_COLUMNS;
        return cell >= 0 && cell < TerminalLayout.PATTERN_INPUTS_SHOWN ? cell : -1;
    }

    /** Scrolls so input slot {@code slot} shows. */
    private void reveal(int slot) {
        if (slot < 0 || slot >= PatternDraft.INPUTS || panel.draft().mode().table()) {
            return;
        }
        int row = slot / TerminalLayout.PATTERN_INPUT_COLUMNS;
        if (row < scroll) {
            scrollRows(row);
        } else if (row >= scroll + TerminalLayout.PATTERN_INPUT_ROWS) {
            scrollRows(row - TerminalLayout.PATTERN_INPUT_ROWS + 1);
        }
    }

    /** The wheel over the processing inputs scrolls them a row a notch. */
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (scrollY == 0 || panel.draft().mode() != PatternDraft.Mode.PROCESSING) {
            return false;
        }
        int x = left + layout.inputX(0, TerminalLayout.PATTERN_INPUT_COLUMNS) - 1;
        int y = top + layout.patternScrollY();
        if (mouseX < x || mouseX >= left + TerminalLayout.PATTERN_SCROLL_X + TerminalLayout.PATTERN_SCROLL_WIDTH
                || mouseY < y || mouseY >= y + layout.patternScrollHeight()) {
            return false;
        }
        scrollRows(scroll - (int) Math.signum(scrollY));
        return true;
    }

    /** Where draft slot {@code slot} is now, relative to the panel's top left, or null while it does not show. */
    private @Nullable Rect2i position(int slot) {
        if (slot >= PatternDraft.INPUTS) {
            int index = slot - PatternDraft.INPUTS;
            return index < panel.draft().mode().outputs()
                    ? new Rect2i(layout.outputX(), layout.outputY(index), 16, 16)
                    : null;
        }
        int cell = cellOf(slot);
        int columns = columns();
        return cell < 0 ? null : new Rect2i(layout.inputX(cell, columns), layout.inputY(cell, columns), 16, 16);
    }

    /** The draft slots that show now: the inputs in view, then the outputs. */
    private int[] shownSlots() {
        int first = panel.draft().mode().table() ? 0 : scroll * TerminalLayout.PATTERN_INPUT_COLUMNS;
        int inputs = Math.max(0, Math.min(inputSlots() - first,
                panel.draft().mode().table() ? inputSlots() : TerminalLayout.PATTERN_INPUTS_SHOWN));
        int outputs = panel.draft().mode().outputs();
        int[] slots = new int[inputs + outputs];
        for (int i = 0; i < inputs; i++) {
            slots[i] = first + i;
        }
        for (int i = 0; i < outputs; i++) {
            slots[inputs + i] = PatternDraft.INPUTS + i;
        }
        return slots;
    }

    /** Whether the advanced panel edits a processing pattern now. */
    private boolean advancedShown() {
        return advanced && panel.draft().mode() == PatternDraft.Mode.PROCESSING;
    }

    private boolean editable() {
        return advancedShown() && selected >= 0 && selected < PatternDraft.INPUTS
                && panel.draft().input(selected).isPresent();
    }

    private PatternDraft.Input selectedInput() {
        return panel.draft().input(selected).orElseThrow();
    }

    private Component faceLabel() {
        if (!editable() || selectedInput().face().isEmpty()) {
            return Component.literal("P");
        }
        return Component.literal(String.valueOf(FACES.charAt(selectedInput().face().get().get3DDataValue())));
    }

    /** The face button's tooltip state: 0 for no input selected, else 1 plus the face (0 for the provider's). */
    private int faceKey() {
        if (!editable()) {
            return 0;
        }
        return 1 + selectedInput().face().map(face -> face.get3DDataValue() + 1).orElse(0);
    }

    private Component faceTooltip(int key) {
        if (key == 0) {
            return Component.translatable(PatternTerminalContent.ADVANCED_SELECT_KEY);
        }
        Component face = key == 1
                ? Component.translatable(PatternTerminalContent.FACE_PROVIDER_KEY)
                : Component.translatable(PatternContent.faceKey(Direction.from3DDataValue(key - 2)));
        return Component.translatable(PatternTerminalContent.ADVANCED_SLOT_KEY, selected + 1).append("\n")
                .append(Component.translatable(PatternTerminalContent.FACE_KEY, face));
    }

    /** The tag button's tooltip state: 0 no tag, 1 locked, 2 any. */
    private int tagKey() {
        if (!editable() || selectedInput().tag().isEmpty()) {
            return 0;
        }
        return selectedInput().exact() ? 1 : 2;
    }

    /** Whether the mode uses draft slot {@code slot}: its inputs ({@link #inputSlots}) and first outputs only. */
    private boolean used(int slot) {
        return slot < PatternDraft.INPUTS
                ? slot < inputSlots()
                : slot - PatternDraft.INPUTS < panel.draft().mode().outputs();
    }

    /** The draft slot under the mouse, or -1. */
    public int slotAt(double mouseX, double mouseY) {
        for (int slot : shownSlots()) {
            Rect2i at = position(slot);
            if (at != null && ScreenComponents.isHovering(left + at.getX(), top + at.getY(), 16, 16, (int) mouseX,
                    (int) mouseY)) {
                return slot;
            }
        }
        return -1;
    }

    /**
     * Where draft slot {@code slot} is on the screen, or null while the mode does not use it or it is scrolled out of
     * view (recipe viewer drops).
     */
    public @Nullable Rect2i slotArea(int slot) {
        if (slot < 0 || slot >= PatternPanel.SLOTS) {
            return null;
        }
        Rect2i at = position(slot);
        return at == null ? null : new Rect2i(left + at.getX(), top + at.getY(), 16, 16);
    }

    /** The selected slot, -1 for none. */
    public int selected() {
        return selected;
    }

    /**
     * Selects {@code slot} (-1 for none), as a rebuilt terminal screen does to keep the selection; a slot the draft's
     * mode does not use is dropped on the next tick.
     */
    public void select(int slot) {
        selected = slot >= -1 && slot < PatternPanel.SLOTS ? slot : -1;
        reveal(selected);
    }

    /**
     * Sets the selected slot to {@code key} ({@link #ghost(int, StoredKey)}) and moves the selection to the next slot
     * of the same kind the mode uses, so a few clicks on the grid fill a row of inputs.
     */
    public void ghostSelected(StoredKey<?> key) {
        int slot = selected;
        if (slot < 0) {
            return;
        }
        ghost(slot, key);
        int next = slot + 1;
        if (next != PatternDraft.INPUTS && used(next)) {
            selected = next;
            reveal(next);
        }
    }

    /** Sets draft slot {@code slot} to one of {@code key} on the server; no item moves. */
    public void ghost(int slot, StoredKey<?> key) {
        Platform.get().network().sendToServer(new PatternPanel.Ghost(menu.containerId, slot, key));
    }

    /** Draws the shown slots' frames and the selection, in screen coordinates. */
    public void background(GuiGraphicsExtractor graphics) {
        for (int slot : shownSlots()) {
            Rect2i at = position(slot);
            if (at != null) {
                AccentFrame.slot(graphics, left + at.getX(), top + at.getY());
            }
        }
        Rect2i chosen = selected >= 0 ? position(selected) : null;
        if (chosen != null) {
            int x = left + chosen.getX();
            int y = top + chosen.getY();
            graphics.fill(x, y, x + 16, y + 16, SELECTED);
        }
    }

    /** Draws the draft's keys in view and, in the advanced panel, their marks, in panel coordinates. */
    public void labels(GuiGraphicsExtractor graphics) {
        PatternDraft draft = panel.draft();
        boolean marks = advancedShown();
        for (int i : shownSlots()) {
            Optional<PatternDraft.Input> input = i < PatternDraft.INPUTS ? draft.input(i) : Optional.empty();
            Rect2i at = position(i);
            if (input.isPresent() && at != null) {
                PatternDraft.Input value = input.get();
                int x = at.getX();
                int y = at.getY();
                drawKey(graphics, value.key(), draft.mode().table() ? 1 : value.amount(), x, y);
                if (marks) {
                    String face = value.face().isPresent()
                            ? String.valueOf(FACES.charAt(value.face().get().get3DDataValue()))
                            : "";
                    TextScale.text(graphics, font, face, x, y, AccentFrame.BAR_TOP, true);
                    if (value.returned()) {
                        TextScale.text(graphics, font, "R", x + 11, y, AccentFrame.BAR_TOP, true);
                    }
                    if (value.tag().isPresent() && !value.exact()) {
                        TextScale.text(graphics, font, "#", x, y + 9, AccentFrame.BAR_TOP, true);
                    }
                }
            }
        }
        for (int i = 0; i < draft.mode().outputs(); i++) {
            Optional<PatternDraft.Output> output = draft.outputs().get(i);
            if (output.isPresent()) {
                drawKey(graphics, output.get().key(), output.get().amount(), layout.outputX(), layout.outputY(i));
            }
        }
    }

    /** The last encode result for the status line, or null before the first encode. */
    public @Nullable Component result() {
        PatternEncoder.Result result = panel.result();
        return result == null
                ? null
                : Component.translatable(PatternTerminalContent.resultKey(result), panel.inputCap());
    }

    /** Whether the last encode worked (the status line's colour). */
    public boolean encoded() {
        return panel.result() == PatternEncoder.Result.ENCODED;
    }

    /**
     * An item with its count, a fluid as its bucket with its amount, or another stored kind (a chemical) as its look's
     * sprite with its amount.
     */
    private void drawKey(GuiGraphicsExtractor graphics, StoredKey<?> key, long amount, int x, int y) {
        switch (key.key()) {
            case ItemKey item -> graphics.item(item.toStack(1), x, y);
            case FluidKey fluid -> graphics.item(new ItemStack(fluid.fluid().getBucket()), x, y);
            default -> KeyDisplay.draw(graphics, key, x, y);
        }
        boolean fluid = StorageKeys.countsLikeFluid(key.type());
        if (amount > 1 || fluid) {
            String label = fluid ? AmountFormat.fluid(amount) : AmountFormat.compact(amount);
            TextScale.text(graphics, font, label, x + 17 - font.width(label), y + 9, 0xFFFFFFFF, true);
        }
    }

    /**
     * A click on a draft slot: an empty-handed left click selects it, or clears the selected slot (and drops the
     * selection when it is empty already); other clicks are the pattern buttons of the hint lines. False when the mouse
     * is over no slot.
     */
    public boolean mouseClicked(MouseButtonEvent event) {
        int slot = slotAt(event.x(), event.y());
        if (slot < 0) {
            return false;
        }
        if (event.button() == 0 && menu.getCarried().isEmpty() && !event.hasControlDown() && !event.hasAltDown()
                && !event.hasShiftDown()) {
            if (selected != slot) {
                selected = slot;
            } else if (filled(slot)) {
                send(Action.SET, slot);
            } else {
                selected = -1;
            }
            return true;
        }
        Action action = action(slot, event);
        if (action != null) {
            send(action, slot);
        }
        return true;
    }

    private boolean filled(int slot) {
        PatternDraft draft = panel.draft();
        return slot < PatternDraft.INPUTS
                ? draft.input(slot).isPresent()
                : draft.outputs().get(slot - PatternDraft.INPUTS).isPresent();
    }

    /** What a click other than the selecting one does on {@code slot}; see the hint lines. */
    private @Nullable Action action(int slot, MouseButtonEvent event) {
        boolean input = slot < PatternDraft.INPUTS;
        ItemStack carried = menu.getCarried();
        if (event.button() == 2) {
            return input ? Action.EXACT : null;
        }
        if (event.button() == 1) {
            return carried.isEmpty() ? Action.LESS : Action.MORE;
        }
        if (input && event.hasControlDown()) {
            return Action.FACE;
        }
        if (input && event.hasAltDown()) {
            return Action.RETURNED;
        }
        if (PatternItem.pattern(carried) != null) {
            return Action.LOAD;
        }
        return event.hasShiftDown() ? Action.SET_FLUID : Action.SET;
    }

    /** The tooltip lines over a draft slot, or null when the mouse is over none or a stack is carried. */
    public @Nullable List<Component> tooltip(int mouseX, int mouseY) {
        int slot = slotAt(mouseX, mouseY);
        if (slot < 0 || !menu.getCarried().isEmpty()) {
            return null;
        }
        List<Component> lines = new ArrayList<>();
        PatternDraft draft = panel.draft();
        if (slot < PatternDraft.INPUTS) {
            if (!draft.mode().table()) {
                lines.add(Component.translatable(PatternTerminalContent.INPUT_SLOT_KEY, slot + 1, inputSlots())
                        .withColor(AccentFrame.BAR_TOP));
            }
            draft.input(slot).ifPresent(input -> {
                lines.add(PatternItem.name(input.key()));
                if (input.tag().isPresent()) {
                    lines.add(input.exact()
                            ? Component.translatable(PatternTerminalContent.EXACT_KEY)
                            : Component.translatable(PatternTerminalContent.TAG_KEY, tagName(input.tag().get())));
                }
                if (!draft.mode().table()) {
                    lines.add(Component.translatable(PatternTerminalContent.FACE_KEY,
                            input.face().isPresent()
                                    ? Component.translatable(PatternContent.faceKey(input.face().get()))
                                    : Component.translatable(PatternTerminalContent.FACE_PROVIDER_KEY)));
                }
                if (input.returned()) {
                    lines.add(Component.translatable(PatternTerminalContent.RETURNED_KEY));
                }
            });
        } else {
            draft.outputs().get(slot - PatternDraft.INPUTS)
                    .ifPresent(output -> lines.add(PatternItem.name(output.key())));
        }
        if (slot == selected) {
            lines.add(Component.translatable(PatternTerminalContent.SELECTED_KEY).withColor(AccentFrame.BAR_TOP));
        }
        lines.add(Component.translatable(PatternTerminalContent.SELECT_HINT_KEY));
        lines.add(Component.translatable(draft.mode() == PatternDraft.Mode.STONECUTTING && slot >= PatternDraft.INPUTS
                ? PatternTerminalContent.STONECUTTING_HINT_KEY
                : PatternTerminalContent.HINT_KEY));
        if (slot < PatternDraft.INPUTS) {
            lines.add(Component.translatable(PatternTerminalContent.INPUT_HINT_KEY));
            if (advancedShown()) {
                lines.add(Component.translatable(PatternTerminalContent.ADVANCED_HINT_KEY));
            }
        }
        lines.add(Component.translatable(PatternTerminalContent.LOAD_HINT_KEY));
        return lines;
    }

    private static String tagName(PatternIngredient tag) {
        return switch (tag) {
            case PatternIngredient.ItemTag item -> item.tag().location().toString();
            case PatternIngredient.FluidTag fluid -> fluid.tag().location().toString();
            case PatternIngredient.Exact exact -> "";
        };
    }
}
