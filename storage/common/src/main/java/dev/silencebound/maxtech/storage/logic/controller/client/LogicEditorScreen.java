package dev.silencebound.maxtech.storage.logic.controller.client;

import dev.silencebound.maxtech.storage.logic.nodes.StorageActions;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentButton;
import dev.silencebound.maxtech.lib.api.client.gui.AccentFrame;
import dev.silencebound.maxtech.lib.api.client.gui.StatusPalette;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.text.TextFit;
import dev.silencebound.maxtech.lib.client.gui.PixelScale;
import dev.silencebound.maxtech.lib.client.gui.SidePanel;
import dev.silencebound.maxtech.lib.client.gui.UndoStack;
import dev.silencebound.maxtech.lib.client.logic.EditorHost;
import dev.silencebound.maxtech.lib.client.logic.EditorLayout;
import dev.silencebound.maxtech.lib.client.logic.EditorTopBar;
import dev.silencebound.maxtech.lib.client.logic.LiveReader;
import dev.silencebound.maxtech.lib.client.logic.NodeCanvas;
import dev.silencebound.maxtech.lib.logic.GraphError;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NetworkRef;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.SettingKind;
import dev.silencebound.maxtech.lib.logic.SettingSpec;
import dev.silencebound.maxtech.lib.logic.SettingValue;
import dev.silencebound.maxtech.lib.logic.editor.EditorGraph;
import dev.silencebound.maxtech.lib.logic.editor.EditorNote;
import dev.silencebound.maxtech.lib.logic.editor.LiveLine;
import dev.silencebound.maxtech.lib.logic.editor.SettingRules;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.client.gui.ExtractScreen;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.lib.shim.client.gui.input.CharacterEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.KeyEvent;
import dev.silencebound.maxtech.lib.shim.client.gui.input.MouseButtonEvent;
import dev.silencebound.maxtech.storage.logic.controller.ControllerTexts;
import dev.silencebound.maxtech.storage.logic.controller.EditorPayloads;
import dev.silencebound.maxtech.storage.logic.controller.EditorTexts;
import dev.silencebound.maxtech.storage.logic.controller.GraphSlot;
import dev.silencebound.maxtech.storage.logic.controller.HistoryEntry;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerMenu;
import dev.silencebound.maxtech.storage.logic.controller.LogicEditing;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.logic.controller.LogicWorker;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import org.jspecify.annotations.Nullable;

/**
 * The node editor (M7L area F), opened from the Logic Controller screen per graph over the controller's open menu.
 *
 * <p>
 * It draws at its own scale ({@link PixelScale}): one unit is a whole number of window pixels, fitted to the window and
 * never smaller than two pixels, whatever the player's GUI scale, so the canvas uses the window and text stays crisp.
 * Left and centre: Lib's node canvas with its palette and why line ({@link NodeCanvas}); right: the selected node's
 * settings ({@link SidePanel}); top: the name, status and buttons ({@link EditorTopBar}). Delete removes the selection,
 * Ctrl+Z undoes ({@link UndoStack} of graph snapshots), Ctrl+S saves. Live values on wires and the why line come from
 * the server while the editor is open.
 *
 * <p>
 * One player edits a graph at a time: others see it read-only with the editor's name. Save sends the whole graph; the
 * server checks and saves it, and a graph with errors is saved but paused. Client only.
 */
public final class LogicEditorScreen extends ExtractScreen {
    // Layout in units.
    private static final int MIN_PIXELS = 2;
    private static final int GAP = EditorLayout.GAP;
    private static final int BUTTON_WIDTH = 30;
    private static final int BUTTON_HEIGHT = 12;
    private static final int NAME_MIN = 100;
    private static final int NAME_MAX = 170;
    private static final int STATUS_MIN = 90;
    private static final int UNDO_DEPTH = 100;
    private static final int ITEM_RESULTS = 12;
    private static final int LABEL_CHIPS = 6;
    private static final int ASK_AGAIN_TICKS = 20;
    /** How long Revert waits for the second click that confirms it. */
    private static final long REVERT_MILLIS = 4000;
    /** Tooltip lines wrap at half the window's GUI width, but never narrower than this. */
    private static final int TOOLTIP_MIN_WRAP = 160;
    private static final int HOVER = 0x30FFFFFF;
    /** Reads the live values of Storage's editor packets for the canvas. */
    static final LiveReader<EditorPayloads.LiveValue> LIVE = new LiveReader<>() {
        @Override
        public int node(EditorPayloads.LiveValue value) {
            return value.node();
        }

        @Override
        public String output(EditorPayloads.LiveValue value) {
            return value.output();
        }

        @Override
        public long value(EditorPayloads.LiveValue value) {
            return value.value();
        }
    };

    private enum ControlKind {
        LINE, CHOICE, FLAG, LABEL, HELD, RESULT, ITEM, DELETE, PIN
    }

    /**
     * Something drawn in the settings panel, in content coordinates; clickable unless it is a line or the item. Made by
     * {@link #control}, which cuts {@code shown} to fit and makes the icon once.
     */
    private record Control(ControlKind kind, String setting, int x, int y, int width, int height, String value,
            String shown, String full, @Nullable LogicKey key, ItemStack icon, int colour, boolean on) {
    }

    /** A setting shown in the panel and its text box, if it has one. */
    private static final class Entry {
        final SettingSpec spec;
        final boolean wired;
        @Nullable
        EditBox box;
        @Nullable
        EditBox search;
        int boxY;
        int searchY;

        Entry(SettingSpec spec, boolean wired) {
            this.spec = spec;
            this.wired = wired;
        }
    }

    private final Screen parent;
    private final LogicControllerMenu menu;
    private final int index;
    /** The node to centre on and select when the graph first arrives; -1 for none. */
    private final int focus;
    private boolean asked;
    private int waited;
    private boolean closed;
    private PixelScale scale = PixelScale.of(EditorLayout.DESIGN_WIDTH, EditorLayout.DESIGN_HEIGHT, 1,
            EditorLayout.DESIGN_WIDTH, EditorLayout.DESIGN_HEIGHT, MIN_PIXELS);
    private final NodeCanvas<LogicKey> canvas = new NodeCanvas<>(new CanvasHost());
    private final SidePanel panel = new SidePanel();

    // What was received with the graph.
    private String name;
    private boolean readOnly;
    private String editor = "";
    /** The editor's history panel shows in place of the settings (M7L2 chunk 9). */
    private boolean showHistory;
    /** The history list the panel was laid out from, by identity; the menu holds a new list after each change. */
    private @Nullable List<HistoryEntry> shownHistory;
    private @Nullable AccentButton editNow;
    private List<EditorPayloads.LabelInfo> labels = List.of();
    private boolean networkKnown;
    private int maxNodes = 64;
    /** Nodes whose values are pinned to the controller screen; saved with the graph. */
    private final IntArrayList pins = new IntArrayList();
    private int maxPins;
    /** Revert was clicked once; a second click before this time confirms it. */
    private long revertUntil;
    private boolean dirty;
    private boolean leaveArmed;
    /** After the last save: whether it was saved paused; null when nothing was saved in this editor. */
    private @Nullable Boolean savedPaused;
    private final UndoStack<LogicGraph<LogicKey>> undo = new UndoStack<>(UNDO_DEPTH);
    private String lastTyped = "";
    /** Where the top bar's parts are, from the last layout. */
    private EditorTopBar.@Nullable Layout bar;
    /** The More menu with the secondary top-bar buttons is open (only when they did not fit on the bar). */
    private boolean moreOpen;
    private final List<AccentButton> menuButtons = new ArrayList<>(3);

    // Live values from the server.
    private EditorPayloads.@Nullable Live live;
    // Debugging (canvas batch 3): the run the player wants to see and has not asked the server for yet (-1: none),
    // when the last replay request went out (each kind has its own rate limit), and whether a step's run should show
    // once it arrives.
    private long wantedRun = -1;
    private long lastReplayAsk = Long.MIN_VALUE / 2;
    private boolean followStep;
    private long stepFrom;

    // The settings panel.
    private final List<Entry> entries = new ArrayList<>();
    private final List<Control> controls = new ArrayList<>();
    private String search = "";
    private List<LogicKey> results = List.of();

    private @Nullable EditBox nameBox;

    public LogicEditorScreen(Screen parent, LogicControllerMenu menu, int index) {
        this(parent, menu, index, -1);
    }

    /**
     * Opens graph {@code index}; once the graph arrives the view centres on node {@code focus} and selects it (the
     * controller's NODES diagram passes the node that was clicked), or on the whole graph when {@code focus} is -1 or
     * not in the graph.
     */
    public LogicEditorScreen(Screen parent, LogicControllerMenu menu, int index, int focus) {
        super(Component.translatable(EditorTexts.TITLE));
        this.parent = parent;
        this.menu = menu;
        this.index = index;
        this.name = menu.name(index);
        this.focus = focus;
    }

    /** Storage's side of the canvas: undo, the settings panel, labels and pins. */
    private final class CanvasHost implements NodeCanvas.Host<LogicKey> {
        @Override
        public boolean editable() {
            return LogicEditorScreen.this.editable();
        }

        @Override
        public boolean change(Predicate<EditorGraph<LogicKey>> action) {
            return LogicEditorScreen.this.change(action);
        }

        @Override
        public void moved(LogicGraph<LogicKey> before) {
            undo.record(before);
            dirty = true;
            leaveArmed = false;
            savedPaused = null;
        }

        @Override
        public void selected(int id) {
            search = "";
            results = List.of();
            rebuildPanel();
        }

        @Override
        public void refreshed() {
            if (panelMatches()) {
                // Same boxes; the notes and buttons above and between them may have changed.
                layoutPanel();
            } else {
                rebuildPanel();
            }
        }

        @Override
        public int maxNodes() {
            return maxNodes;
        }

        @Override
        public String keyName(LogicKey key) {
            return LogicEditorScreen.keyName(key);
        }

        @Override
        public boolean pinned(int id) {
            return pins.contains(id);
        }

        @Override
        public EditorNote.Labels labels() {
            return clientLabels();
        }

        @Override
        public void pickRun(long run) {
            followStep = false;
            if (run < 0) {
                wantedRun = -1;
                EditorPayloads.Live current = live;
                if (current != null) {
                    showLive(current);
                }
            } else {
                wantedRun = run;
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- layout

    @Override
    protected void init() {
        Window window = Minecraft.getInstance().getWindow();
        // Widths from the measured text first, then the largest scale at which that layout fits the window.
        int paletteWidth = NodeCanvas.paletteWidth(font);
        scale = PixelScale.of(window.getWidth(), window.getHeight(), (int) window.getGuiScale(),
                EditorLayout.designWidth(paletteWidth), EditorLayout.DESIGN_HEIGHT, MIN_PIXELS);
        int w = scale.width();
        int h = scale.height();
        EditorLayout parts = EditorLayout.of(w, h, paletteWidth);
        // Each button is as wide as its own longest label; the secondary ones go into the More menu when the bar is
        // too narrow for all of them.
        int[] primary = {buttonWidth(EditorTexts.UNDO), buttonWidth(EditorTexts.REDO), buttonWidth(EditorTexts.SAVE),
                buttonWidth(EditorTexts.BACK)};
        int[] secondary = {buttonWidth(EditorTexts.HISTORY, EditorTexts.HISTORY_CLOSE),
                buttonWidth(ControllerTexts.SIMULATE, ControllerTexts.SIMULATE_STOP),
                buttonWidth(ControllerTexts.REVERT, ControllerTexts.REVERT_CONFIRM),
                buttonWidth(EditorTexts.PAUSE, EditorTexts.RESUME), buttonWidth(EditorTexts.STEP)};
        int editNowWidth = buttonWidth(EditorTexts.EDIT_NOW);
        EditorTopBar.Layout layout = EditorTopBar.layout(w, GAP, NAME_MIN, NAME_MAX, STATUS_MIN, primary, secondary,
                buttonWidth(EditorTexts.MORE), editNowWidth);
        bar = layout;
        if (!layout.menu()) {
            moreOpen = false;
        }
        var panelBox = parts.panel();
        panel.setBounds(panelBox.x(), panelBox.y(), panelBox.width(), panelBox.height());

        EditBox box = new EditBox(font, layout.nameX(), 2, layout.nameWidth(), BUTTON_HEIGHT,
                Component.translatable(EditorTexts.NAME_HINT)) {
            @Override
            public void setFocused(boolean focused) {
                super.setFocused(focused);
                // The name shows from its start; it scrolls only while it is being edited.
                if (!focused) {
                    moveCursorToStart(false);
                }
            }
        };
        box.setMaxLength(GraphSlot.MAX_NAME);
        box.setValue(name);
        box.moveCursorToStart(false);
        box.setHint(Component.translatable(EditorTexts.NAME_HINT));
        box.setTextColor(AccentFrame.text());
        box.setEditable(!readOnly);
        box.setResponder(this::renamed);
        nameBox = addRenderableWidget(box);
        EditorTopBar.Positions at = layout.primaryX();
        addRenderableWidget(new AccentButton(at.get(0), 2, primary[0], BUTTON_HEIGHT,
                Component.translatable(EditorTexts.UNDO), () -> !readOnly && undo.canUndo(), this::undo));
        addRenderableWidget(new AccentButton(at.get(1), 2, primary[1], BUTTON_HEIGHT,
                Component.translatable(EditorTexts.REDO), () -> !readOnly && undo.canRedo(), this::redo));
        addRenderableWidget(
                new AccentButton(at.get(2), 2, primary[2], BUTTON_HEIGHT, Component.translatable(EditorTexts.SAVE),
                        () -> canvas.graph() != null && !readOnly && dirty, this::save));
        addRenderableWidget(new AccentButton(at.get(3), 2, primary[3], BUTTON_HEIGHT,
                Component.translatable(EditorTexts.BACK), () -> true, this::onClose));
        if (layout.menu()) {
            AccentButton more = addRenderableWidget(new AccentButton(layout.moreX(), 2, buttonWidth(EditorTexts.MORE),
                    BUTTON_HEIGHT, Component.translatable(EditorTexts.MORE), () -> true, () -> moreOpen = !moreOpen));
            more.setTooltip(Tooltip.create(Component.translatable(EditorTexts.MORE_TIP)));
        }
        // The secondary buttons: on the bar, or a column under More that shows while the menu is open.
        menuButtons.clear();
        AccentButton history = secondary(layout, secondary, 0,
                () -> Component.translatable(showHistory ? EditorTexts.HISTORY_CLOSE : EditorTexts.HISTORY),
                () -> canvas.graph() != null && index < menu.count(), () -> {
                    toggleHistory();
                    moreOpen = false;
                });
        history.setTooltip(Tooltip.create(Component.translatable(EditorTexts.HISTORY_TIP)));
        AccentButton simulate = secondary(layout, secondary, 1,
                () -> Component.translatable(simulating() ? ControllerTexts.SIMULATE_STOP : ControllerTexts.SIMULATE),
                () -> !readOnly && live != null && index < menu.count(), () -> {
                    simulate();
                    moreOpen = false;
                });
        simulate.setTooltip(Tooltip.create(Component.translatable(ControllerTexts.SIMULATE_TIP)));
        AccentButton revert = secondary(layout, secondary, 2,
                () -> Component.translatable(
                        Util.getMillis() < revertUntil ? ControllerTexts.REVERT_CONFIRM : ControllerTexts.REVERT),
                () -> !readOnly && hasPrevious(), () -> {
                    revert();
                    // The first click only arms Revert; the menu stays open for the second.
                    moreOpen = Util.getMillis() < revertUntil;
                });
        revert.setTooltip(Tooltip.create(Component.translatable(ControllerTexts.REVERT_TIP)));
        AccentButton pause = secondary(layout, secondary, 3,
                () -> Component.translatable(debugPaused() ? EditorTexts.RESUME : EditorTexts.PAUSE),
                () -> live != null && index < menu.count(), () -> {
                    debug(debugPaused() ? EditorPayloads.DEBUG_RESUME : EditorPayloads.DEBUG_PAUSE, 0);
                    moreOpen = false;
                });
        pause.setTooltip(Tooltip.create(Component.translatable(EditorTexts.PAUSE_TIP)));
        AccentButton step = secondary(layout, secondary, 4, () -> Component.translatable(EditorTexts.STEP),
                this::debugPaused, () -> {
                    EditorPayloads.Live current = live;
                    stepFrom = current == null ? 0 : current.runs();
                    followStep = true;
                    debug(EditorPayloads.DEBUG_STEP, 0);
                });
        step.setTooltip(Tooltip.create(Component.translatable(EditorTexts.STEP_TIP)));
        // Offered to a read-only viewer once the editor left; placed at the status line's end.
        AccentButton now = addRenderableWidget(new AccentButton(layout.editNowX(), 2, editNowWidth, BUTTON_HEIGHT,
                Component.translatable(EditorTexts.EDIT_NOW), this::lockFree, this::editNow));
        now.setTooltip(Tooltip.create(Component.translatable(EditorTexts.EDIT_NOW_TIP)));
        now.visible = lockFree();
        editNow = now;
        entries.clear();
        rebuildPanel();
        if (!asked) {
            asked = true;
            Platform.get().network().sendToServer(new EditorPayloads.Open(menu.containerId, index));
        }
        canvas.layout(font, parts);
    }

    /** A top-bar button's width: its longest label (a button can switch between labels) plus padding. */
    private int buttonWidth(String... keys) {
        int widest = 0;
        for (String key : keys) {
            widest = Math.max(widest, font.width(I18n.get(key)));
        }
        return Math.max(BUTTON_WIDTH, widest + 8);
    }

    /**
     * Adds secondary button {@code i}: on the bar where the layout put it, or as row {@code i} of the More menu, shown
     * only while the menu is open.
     */
    private AccentButton secondary(EditorTopBar.Layout layout, int[] widths, int i, Supplier<Component> label,
            BooleanSupplier enabled, Runnable action) {
        AccentButton button;
        if (layout.menu()) {
            button = AccentButton.dynamic(layout.menuX(), menuRowY(i), layout.menuWidth(), BUTTON_HEIGHT, label,
                    enabled, input -> action.run());
            button.visible = moreOpen;
            menuButtons.add(button);
        } else {
            button = AccentButton.dynamic(layout.secondaryX().get(i), 2, widths[i], BUTTON_HEIGHT, label, enabled,
                    input -> action.run());
        }
        return addRenderableWidget(button);
    }

    /** The y of row {@code i} of the More menu, which opens below the bar. */
    private static int menuRowY(int i) {
        return 2 + BUTTON_HEIGHT + 1 + i * (BUTTON_HEIGHT + 1);
    }

    /** Whether ({@code x}, {@code y}) is on the open More menu. */
    private boolean overMenu(double x, double y) {
        EditorTopBar.Layout layout = bar;
        return moreOpen && layout != null && !menuButtons.isEmpty() && x >= layout.menuX()
                && x < layout.menuX() + layout.menuWidth() && y >= menuRowY(0) && y < menuRowY(menuButtons.size());
    }

    private boolean editable() {
        return canvas.graph() != null && !readOnly;
    }

    /** Whether this view is read-only and the server said nobody edits the graph any more. */
    private boolean lockFree() {
        EditorPayloads.Live current = live;
        return readOnly && current != null && (current.flags() & EditorPayloads.LIVE_LOCK_FREE) != 0;
    }

    /** Asks to open the graph again, now as its editor; the server answers with the graph (read-only if taken). */
    private void editNow() {
        if (lockFree()) {
            live = null;
            canvas.clearLive();
            Platform.get().network().sendToServer(new EditorPayloads.Open(menu.containerId, index));
        }
    }

    /** Shows the change history in the side panel, or the settings again. */
    private void toggleHistory() {
        showHistory = !showHistory;
        rebuildPanel();
    }

    // ---- packets

    void receive(EditorPayloads.Graph payload) {
        if (payload.containerId() != menu.containerId || payload.index() != index
                || Minecraft.getInstance().level == null) {
            return;
        }
        LogicGraph<LogicKey> loaded = LogicEditing
                .decode(Minecraft.getInstance().level.registryAccess(), payload.graph()).orElse(LogicGraph.empty());
        canvas.load(loaded);
        undo.clear();
        name = payload.name();
        readOnly = payload.readOnly();
        editor = payload.editor();
        labels = payload.labels();
        networkKnown = payload.networkKnown();
        maxNodes = payload.maxNodes();
        maxPins = payload.maxPins();
        pins.clear();
        for (int id : payload.pins()) {
            pins.add(id);
        }
        revertUntil = 0;
        dirty = false;
        EditBox box = nameBox;
        if (box != null) {
            box.setValue(name);
            box.moveCursorToStart(false);
            box.setEditable(!readOnly);
        }
        dirty = false;
        canvas.refresh();
        // The setting boxes follow read-only (a viewer who took over with Edit now can type in them).
        rebuildPanel();
        canvas.centreOnce(focus);
    }

    void receive(EditorPayloads.Saved payload) {
        if (payload.containerId() != menu.containerId || payload.index() != index) {
            return;
        }
        if (!payload.saved()) {
            canvas.flash(Component.translatable(payload.refusal()), StatusPalette.bad());
            return;
        }
        boolean paused = false;
        for (EditorNote note : payload.notes()) {
            paused |= note.error();
        }
        dirty = false;
        savedPaused = paused;
        menu.setName(index, EditorHost.get().cleanLabel(name));
        EditorPayloads.Spread spread = payload.spread();
        MutableComponent message = Component.translatable(paused ? EditorTexts.SAVED_PAUSED : EditorTexts.SAVED);
        if (spread.any()) {
            message.append(" ").append(Component.translatable(EditorTexts.SAVED_SPREAD, spread.updated(),
                    spread.skipped(), spread.paused()));
        }
        boolean warn = paused || spread.skipped() > 0 || spread.paused() > 0;
        canvas.flash(message, warn ? StatusPalette.warn() : StatusPalette.good());
    }

    void receive(EditorPayloads.Live payload) {
        if (payload.containerId() != menu.containerId) {
            return;
        }
        live = payload;
        long[] kept = new long[payload.replay().size()];
        for (int i = 0; i < kept.length; i++) {
            kept[i] = payload.replay().get(i);
        }
        canvas.debugRuns(kept, (payload.flags() & EditorPayloads.LIVE_DEBUG_PAUSED) != 0);
        if (followStep && kept.length > 0 && kept[kept.length - 1] > stepFrom) {
            // The step's run arrived: show which nodes it evaluated.
            followStep = false;
            wantedRun = kept[kept.length - 1];
            canvas.replay(wantedRun, List.of());
        }
        if (canvas.replaying() < 0) {
            showLive(payload);
        }
    }

    /** Hands {@code payload}'s values and why line to the canvas. */
    private void showLive(EditorPayloads.Live payload) {
        List<Component> lines = new ArrayList<>();
        int[] nodes = new int[payload.why().size()];
        for (int i = 0; i < nodes.length; i++) {
            EditorPayloads.Why why = payload.why().get(i);
            lines.add(whyText(why));
            nodes[i] = why.node();
        }
        Component whyLine;
        if (lines.isEmpty()) {
            whyLine = payload.runs() == 0
                    ? Component.translatable(EditorTexts.WHY_NONE)
                    : Component.translatable(EditorTexts.WHY_OK,
                            ControllerTexts.costParts(payload.lastCost(), payload.lastPoints()));
        } else {
            MutableComponent line = Component.translatable(EditorTexts.WHY_LINE, lines.get(0));
            if (lines.size() > 1) {
                line.append(" ").append(Component.translatable(EditorTexts.WHY_MORE, lines.size() - 1));
            }
            whyLine = line;
        }
        canvas.live(payload.runs(), payload.values(), LIVE, whyLine, lines, nodes);
    }

    void receive(EditorPayloads.Replay payload) {
        if (payload.containerId() != menu.containerId) {
            return;
        }
        if (payload.run() < 0) {
            if (canvas.replaying() >= 0 && wantedRun < 0) {
                canvas.endReplay();
                canvas.flash(Component.translatable(EditorTexts.REPLAY_GONE), StatusPalette.warn());
                EditorPayloads.Live current = live;
                if (current != null) {
                    showLive(current);
                }
            }
            return;
        }
        if (payload.run() != canvas.replaying()) {
            // An answer to a run the player has moved on from.
            return;
        }
        canvas.replay(payload.run(), payload.evaluated());
        List<Component> lines = new ArrayList<>();
        int[] nodes = new int[payload.why().size()];
        for (int i = 0; i < nodes.length; i++) {
            EditorPayloads.Why why = payload.why().get(i);
            lines.add(whyText(why));
            nodes[i] = why.node();
        }
        long now = Minecraft.getInstance().level == null
                ? payload.gameTime()
                : Minecraft.getInstance().level.getGameTime();
        Component detail = lines.isEmpty()
                ? Component.translatable(EditorTexts.WHY_OK, ControllerTexts.costParts(payload.cost(), 0))
                : lines.get(0);
        Component whyLine = Component.translatable(EditorTexts.REPLAY_LINE, payload.run(),
                InfoFormat.seconds(Math.max(0, now - payload.gameTime())), detail);
        canvas.live(payload.run(), payload.values(), LIVE, whyLine, lines, nodes);
    }

    private Component whyText(EditorPayloads.Why why) {
        LogicNode<LogicKey> node = canvas.node(why.node());
        Component reason = Component.translatable(why.key(),
                why.text().isEmpty() ? InfoFormat.number(why.first()) : why.text(), InfoFormat.number(why.second()));
        return node == null ? reason : Component.literal(canvas.title(node.type()) + ": ").append(reason);
    }

    private void save() {
        EditorGraph<LogicKey> current = canvas.graph();
        if (current == null || readOnly || Minecraft.getInstance().level == null) {
            return;
        }
        // Pins of nodes deleted since are dropped (of the rule itself, even while a sub-rule is open); the server
        // checks again.
        LogicGraph<LogicKey> whole = current.snapshot();
        List<Integer> kept = new ArrayList<>(pins.size());
        for (int i = 0; i < pins.size(); i++) {
            if (whole.node(pins.getInt(i)) != null) {
                kept.add(pins.getInt(i));
            }
        }
        Platform.get().network()
                .sendToServer(new EditorPayloads.Save(menu.containerId, index, EditorHost.get().cleanLabel(name),
                        LogicEditing.encode(Minecraft.getInstance().level.registryAccess(), whole), kept,
                        current.changedSubRules()));
    }

    /** Whether the graph is paused for debugging, as the server last said. */
    private boolean debugPaused() {
        EditorPayloads.Live current = live;
        return current != null && (current.flags() & EditorPayloads.LIVE_DEBUG_PAUSED) != 0;
    }

    /** Sends a debugging request for the open graph; the server checks the session and the rate. */
    private void debug(int action, long run) {
        if (Minecraft.getInstance().level == null) {
            return;
        }
        if (action == EditorPayloads.DEBUG_REPLAY) {
            lastReplayAsk = Minecraft.getInstance().level.getGameTime();
        }
        Platform.get().network().sendToServer(new EditorPayloads.Debug(menu.containerId, action, run));
    }

    /** Whether the graph only simulates its actions, as the server last said. */
    private boolean simulating() {
        EditorPayloads.Live current = live;
        return current != null && (current.flags() & EditorPayloads.LIVE_SIMULATE) != 0;
    }

    /** Whether the graph has a last working version to revert to, as the server last said. */
    private boolean hasPrevious() {
        EditorPayloads.Live current = live;
        return current != null && (current.flags() & EditorPayloads.LIVE_PREVIOUS) != 0;
    }

    /** Switches simulate mode through the controller's menu, like its screen's button. */
    private void simulate() {
        if (Minecraft.getInstance().gameMode != null && index < menu.count()) {
            Minecraft.getInstance().gameMode.handleInventoryButtonClick(menu.containerId,
                    LogicControllerMenu.BUTTON_SIMULATE + index);
        }
    }

    /**
     * Revert asks first: the first click arms it and says what it does, the second puts back the last working version
     * (the server sends the graph again, replacing what is open here).
     */
    private void revert() {
        if (Minecraft.getInstance().gameMode == null || readOnly || !hasPrevious()) {
            return;
        }
        if (Util.getMillis() < revertUntil) {
            revertUntil = 0;
            Minecraft.getInstance().gameMode.handleInventoryButtonClick(menu.containerId,
                    LogicControllerMenu.BUTTON_REVERT + index);
        } else {
            revertUntil = Util.getMillis() + REVERT_MILLIS;
            canvas.flash(Component.translatable(EditorTexts.REVERT_ASK), StatusPalette.warn());
        }
    }

    /** Pins or unpins the selected node's value; saved with the graph. */
    private void togglePin(int id) {
        int at = pins.indexOf(id);
        if (at >= 0) {
            pins.removeInt(at);
        } else if (pins.size() >= maxPins) {
            canvas.flash(Component.translatable(EditorTexts.PINS_FULL, maxPins), StatusPalette.warn());
            return;
        } else {
            pins.add(id);
            canvas.flash(Component.translatable(EditorTexts.PIN_TIP), StatusPalette.good());
        }
        dirty = true;
        leaveArmed = false;
        layoutPanel();
    }

    private void renamed(String value) {
        if (!value.equals(name) && !readOnly) {
            name = value;
            dirty = true;
            leaveArmed = false;
        }
    }

    // ---- changes

    /** Runs {@code action} on the graph as one undoable step; false when it changed nothing or editing is off. */
    private boolean change(Predicate<EditorGraph<LogicKey>> action) {
        EditorGraph<LogicKey> current = canvas.graph();
        if (current == null || readOnly) {
            return false;
        }
        LogicGraph<LogicKey> before = current.snapshot();
        if (!action.test(current)) {
            return false;
        }
        undo.record(before);
        lastTyped = "";
        edited();
        return true;
    }

    private void edited() {
        dirty = true;
        leaveArmed = false;
        savedPaused = null;
        canvas.refresh();
    }

    private void undo() {
        EditorGraph<LogicKey> current = canvas.graph();
        if (current != null && !readOnly) {
            undo.undo(current.snapshot()).ifPresent(previous -> {
                current.load(previous);
                lastTyped = "";
                edited();
                rebuildPanel();
            });
        }
    }

    private void redo() {
        EditorGraph<LogicKey> current = canvas.graph();
        if (current != null && !readOnly) {
            undo.redo(current.snapshot()).ifPresent(next -> {
                current.load(next);
                lastTyped = "";
                edited();
                rebuildPanel();
            });
        }
    }

    private EditorNote.Labels clientLabels() {
        if (!networkKnown || labels.size() >= EditorPayloads.MAX_LABELS) {
            return EditorNote.Labels.UNKNOWN;
        }
        return new EditorNote.Labels() {
            @Override
            public boolean has(String label) {
                return labelInfo(label) != null;
            }

            @Override
            public boolean switchable(String label) {
                EditorPayloads.LabelInfo info = labelInfo(label);
                return info == null || info.switchable();
            }
        };
    }

    private EditorPayloads.@Nullable LabelInfo labelInfo(String label) {
        String key = EditorHost.get().labelKey(label);
        for (EditorPayloads.LabelInfo info : labels) {
            if (info.label().key().equals(key)) {
                return info;
            }
        }
        return null;
    }

    /** Draws {@code key}'s icon: {@code icon} (from {@link #icon}), or the sprite of a key of another stored kind. */
    static void drawKey(GuiGraphicsExtractor graphics, @Nullable LogicKey key, ItemStack icon, int x, int y) {
        if (icon.isEmpty() && key instanceof LogicKey.Stack stack) {
            EditorHost.get().draw(graphics, stack.key(), x, y);
        } else if (!icon.isEmpty()) {
            graphics.item(icon, x, y);
        }
    }

    static String keyName(LogicKey key) {
        return switch (key) {
            case LogicKey.Stack stack -> EditorHost.get().name(stack.key()).getString();
            case LogicKey.Tag tag -> "#" + tag.tag().location();
            case LogicKey.FluidTag tag -> "#" + tag.tag().location();
        };
    }

    static ItemStack icon(LogicKey key) {
        return switch (key) {
            // A kind the editor can't draw (an unknown one) shows as a barrier; another stored kind as its sprite
            // (drawKey), with no stack.
            case LogicKey.Stack stack -> EditorHost.get().movable(stack.key())
                    ? EditorHost.get().icon(stack.key())
                    : EditorHost.get().storable(stack.key()) ? ItemStack.EMPTY : new ItemStack(Items.BARRIER);
            case LogicKey.Tag tag -> BuiltInRegistries.ITEM.getTag(tag.tag()).filter(set -> set.size() > 0)
                    .map(set -> new ItemStack(set.get(0).value())).orElse(new ItemStack(Items.NAME_TAG));
            case LogicKey.FluidTag tag -> BuiltInRegistries.FLUID.getTag(tag.tag()).filter(set -> set.size() > 0)
                    .map(set -> EditorHost.get().icon(EditorHost.get().fluid(FluidKey.of(set.get(0).value()))))
                    .orElse(new ItemStack(Items.BUCKET));
        };
    }

    // ---- settings panel

    /** Whether the panel shows the selected node's current settings (same node, same visible and wired settings). */
    private boolean panelMatches() {
        LogicNode<LogicKey> node = selectedNode();
        EditorGraph<LogicKey> current = canvas.graph();
        if (node == null || current == null) {
            return panelNode == -1;
        }
        LogicGraph<LogicKey> snapshot = current.snapshot();
        int i = 0;
        for (SettingSpec spec : node.type().settings()) {
            if (!SettingRules.shows(node.type(), node.settings(), spec)) {
                continue;
            }
            if (i >= entries.size() || !entries.get(i).spec.equals(spec)
                    || entries.get(i).wired != SettingRules.wired(snapshot, node, spec)) {
                return false;
            }
            i++;
        }
        return i == entries.size() && panelNode == node.id();
    }

    private int panelNode = -1;

    private @Nullable LogicNode<LogicKey> selectedNode() {
        int selected = canvas.selected();
        return selected >= 0 ? canvas.node(selected) : null;
    }

    /** Makes the panel's text boxes for the selected node anew and lays the panel out. */
    private void rebuildPanel() {
        for (Entry entry : entries) {
            if (entry.box != null) {
                removeWidget(entry.box);
            }
            if (entry.search != null) {
                removeWidget(entry.search);
            }
        }
        entries.clear();
        LogicNode<LogicKey> node = showHistory ? null : selectedNode();
        EditorGraph<LogicKey> current = canvas.graph();
        panelNode = node == null ? -1 : node.id();
        if (node != null && current != null) {
            LogicGraph<LogicKey> snapshot = current.snapshot();
            for (SettingSpec spec : node.type().settings()) {
                if (!SettingRules.shows(node.type(), node.settings(), spec)) {
                    continue;
                }
                Entry entry = new Entry(spec, SettingRules.wired(snapshot, node, spec));
                entries.add(entry);
                if (entry.wired) {
                    continue;
                }
                switch (spec.kind()) {
                    case NUMBER -> entry.box = numberBox(node, spec);
                    case TEXT, LABEL -> entry.box = textBox(node, spec);
                    case ITEM, FLUID, TAG -> entry.search = searchBox(spec.kind());
                    default -> {
                    }
                }
            }
        }
        layoutPanel();
    }

    private EditBox box(String value, int maxLength) {
        EditBox box = new EditBox(font, 0, 0, panel.bodyWidth(), BUTTON_HEIGHT, Component.empty());
        box.setMaxLength(maxLength);
        box.setValue(value);
        box.setTextColor(AccentFrame.text());
        box.setEditable(!readOnly);
        return addRenderableWidget(box);
    }

    private EditBox numberBox(LogicNode<LogicKey> node, SettingSpec spec) {
        long value = node.settings().number(spec.name()).orElse(spec.defaultValue());
        EditBox box = box(Long.toString(value), 20);
        box.setFilter(text -> text.matches("-?[0-9]*"));
        int id = node.id();
        box.setResponder(text -> {
            try {
                setSetting(id, spec.name(), new SettingValue.Num<>(spec.clamp(Long.parseLong(text))), true);
            } catch (NumberFormatException e) {
                // Empty or a lone minus while typing: keep the last value.
            }
        });
        return box;
    }

    private EditBox textBox(LogicNode<LogicKey> node, SettingSpec spec) {
        int max = spec.kind() == SettingKind.LABEL ? NetworkRef.MAX_REF : SettingSpec.MAX_TEXT;
        EditBox box = box(node.settings().text(spec.name()).orElse(""), max);
        if (spec.kind() == SettingKind.LABEL) {
            // An empty label that is not required means the whole network.
            box.setHint(Component.translatable(spec.required() ? EditorTexts.LABEL_HINT : EditorTexts.WHOLE_NETWORK));
        }
        if (spec.kind() == SettingKind.TEXT && StorageActions.NOTIFY.equals(node.type())) {
            box.setHint(Component.translatable(EditorTexts.MARKUP_HINT));
            box.setTooltip(Tooltip.create(Component.translatable(EditorTexts.MARKUP_TIP)));
        } else if (spec.kind() == SettingKind.TEXT && StorageActions.WRITE_DISPLAY.equals(node.type())) {
            box.setHint(Component.translatable(EditorTexts.DISPLAY_TEXT_HINT));
            box.setTooltip(Tooltip.create(Component.translatable(EditorTexts.DISPLAY_TEXT_TIP)));
        }
        int id = node.id();
        box.setResponder(text -> {
            setSetting(id, spec.name(), new SettingValue.Text<>(text), true);
            if (spec.kind() == SettingKind.LABEL) {
                layoutPanel();
            }
        });
        return box;
    }

    private EditBox searchBox(SettingKind kind) {
        EditBox box = box(search, 64);
        box.setHint(Component.translatable(switch (kind) {
            case FLUID -> EditorTexts.SEARCH_FLUID_HINT;
            case TAG -> EditorTexts.SEARCH_TAG_HINT;
            default -> EditorTexts.SEARCH_HINT;
        }));
        box.setResponder(text -> {
            search = text;
            results = switch (kind) {
                case FLUID -> searchFluids(text);
                case TAG -> searchTags(text);
                default -> search(text);
            };
            layoutPanel();
        });
        return box;
    }

    /** Changes one setting of node {@code id}; typing into one box is one undo step. */
    private void setSetting(int id, String setting, SettingValue<LogicKey> value, boolean typed) {
        EditorGraph<LogicKey> current = canvas.graph();
        LogicNode<LogicKey> node = current == null ? null : current.node(id);
        if (current == null || node == null || readOnly) {
            return;
        }
        NodeSettings<LogicKey> next = node.settings().with(setting, value);
        String key = id + "/" + setting;
        if (typed && key.equals(lastTyped)) {
            if (current.setSettings(id, next)) {
                edited();
            }
            return;
        }
        if (change(g -> g.setSettings(id, next)) && typed) {
            lastTyped = key;
        }
    }

    /** Places the panel's controls and boxes in content coordinates. */
    private void layoutPanel() {
        controls.clear();
        panelLines.clear();
        LogicNode<LogicKey> node = selectedNode();
        int width = panel.bodyWidth();
        int y = 2;
        if (showHistory) {
            List<HistoryEntry> history = menu.history(index);
            shownHistory = history;
            if (history.isEmpty()) {
                for (FormattedCharSequence line : font.split(Component.translatable(EditorTexts.HISTORY_NONE), width)) {
                    y = line(y, line, AccentFrame.label());
                }
            }
            // Newest first.
            for (int i = history.size() - 1; i >= 0; i--) {
                HistoryEntry entry = history.get(i);
                for (FormattedCharSequence line : font.split(HistoryText.heading(entry), width)) {
                    y = line(y, line, AccentFrame.accent());
                }
                for (FormattedCharSequence line : font.split(HistoryText.summary(entry), width)) {
                    y = line(y, line, AccentFrame.text());
                }
                y += 3;
            }
            panel.setContentHeight(y);
            return;
        }
        if (node == null) {
            for (FormattedCharSequence line : font.split(Component.translatable(EditorTexts.NO_SELECTION), width)) {
                y = line(y, line, AccentFrame.label());
            }
            y = line(y, FormattedCharSequence.EMPTY, AccentFrame.label());
            for (FormattedCharSequence line : font.split(Component.translatable(EditorTexts.HELP), width)) {
                y = line(y, line, AccentFrame.label());
            }
            panel.setContentHeight(y);
            return;
        }
        List<EditorNote> nodeNotes = canvas.notes(node.id());
        if (nodeNotes != null) {
            for (EditorNote note : nodeNotes) {
                for (FormattedCharSequence line : font
                        .split(Component.literal(NodeCanvas.noteMark(note)).append(NodeCanvas.noteText(note)), width)) {
                    y = line(y, line, note.error() ? StatusPalette.bad() : StatusPalette.warn());
                }
            }
            y += 2;
        }
        if (entries.isEmpty()) {
            y = line(y, Component.translatable(EditorTexts.NO_SETTINGS).getVisualOrderText(), AccentFrame.label());
        }
        for (Entry entry : entries) {
            SettingSpec spec = entry.spec;
            int titleY = y;
            y = line(y, Component.translatable(spec.nameKey()).getVisualOrderText(), AccentFrame.label());
            if (entry.wired) {
                y = line(y, Component.translatable(EditorTexts.FROM_WIRE).getVisualOrderText(), AccentFrame.accent());
                y += 3;
                continue;
            }
            switch (spec.kind()) {
                case NUMBER, TEXT -> {
                    entry.boxY = y;
                    y += BUTTON_HEIGHT + 2;
                }
                case LABEL -> {
                    entry.boxY = y;
                    y += BUTTON_HEIGHT + 2;
                    y = labelChips(entry, y, width);
                }
                case FLAG -> {
                    boolean on = node.settings().flag(spec.name()).orElse(spec.defaultValue() != 0);
                    controls.add(control(ControlKind.FLAG, spec.name(), width - 26, titleY - 1, 26, 10, "",
                            Component.translatable(on ? EditorTexts.VALUE_YES : EditorTexts.VALUE_NO), null, 0, on));
                }
                case CHOICE -> {
                    String current = SettingRules.choice(node.type(), node.settings(), spec.name());
                    int chip = (width - 2) / 2;
                    for (int i = 0; i < spec.choices().size(); i++) {
                        String choice = spec.choices().get(i);
                        controls.add(control(ControlKind.CHOICE, spec.name(), (i % 2) * (chip + 2), y + (i / 2) * 12,
                                chip, 11, choice, Component.translatable(SettingSpec.choiceKey(choice)), null, 0,
                                choice.equals(current)));
                    }
                    y += (spec.choices().size() + 1) / 2 * 12;
                }
                case ITEM, FLUID, TAG -> y = itemControls(entry, node, y, width);
            }
            y += 3;
        }
        // Only the rule's own nodes pin; inside a sub-rule its nodes have ids of their own.
        if (!readOnly && maxPins > 0 && canvas.atRoot() && LiveLine.pin(node.type(), node.settings()).isPresent()) {
            boolean pinned = pins.contains(node.id());
            controls.add(control(ControlKind.PIN, "", 0, y, width, 11, "",
                    Component.translatable(pinned ? EditorTexts.UNPIN : EditorTexts.PIN), null, 0, pinned));
            y += 13;
        }
        if (!readOnly) {
            controls.add(control(ControlKind.DELETE, "", 0, y, width, 11, "",
                    Component.translatable(EditorTexts.DELETE), null, 0, false));
            y += 13;
        }
        panel.setContentHeight(y);
    }

    private int line(int y, FormattedCharSequence text, int colour) {
        controls.add(control(ControlKind.LINE, "", 0, y, panel.bodyWidth(), 9, "", null, null, colour, false));
        panelLines.add(text);
        return y + 9;
    }

    /** Lines in the panel, in the order of their LINE controls. */
    private final List<FormattedCharSequence> panelLines = new ArrayList<>();

    private int labelChips(Entry entry, int y, int width) {
        EditBox box = entry.box;
        String typed = box == null ? "" : EditorHost.get().labelKey(box.getValue());
        int chip = (width - 2) / 2;
        int shown = 0;
        for (EditorPayloads.LabelInfo info : labels) {
            if (shown == LABEL_CHIPS) {
                break;
            }
            if (!typed.isEmpty() && !info.label().key().contains(typed)) {
                continue;
            }
            DyeColor dye = info.label().colour();
            controls.add(control(ControlKind.LABEL, entry.spec.name(), (shown % 2) * (chip + 2), y + (shown / 2) * 11,
                    chip, 10, info.label().text(), null, null,
                    dye == null ? AccentFrame.accent() : dye.getTextureDiffuseColor(), false));
            shown++;
        }
        return y + (shown + 1) / 2 * 11;
    }

    private int itemControls(Entry entry, LogicNode<LogicKey> node, int y, int width) {
        LogicKey key = node.settings().item(entry.spec.name()).orElse(null);
        String none = switch (entry.spec.kind()) {
            case FLUID -> EditorTexts.NO_FLUID;
            case TAG -> EditorTexts.NO_TAG;
            default -> EditorTexts.NO_ITEM;
        };
        controls.add(control(ControlKind.ITEM, entry.spec.name(), 0, y, width, 18, "",
                key == null ? Component.translatable(none) : Component.literal(keyName(key)), key, 0, false));
        y += 20;
        if (entry.spec.kind() == SettingKind.ITEM) {
            controls.add(control(ControlKind.HELD, entry.spec.name(), 0, y, width, 11, "",
                    Component.translatable(EditorTexts.HELD_ITEM), null, 0, false));
            y += 13;
        }
        entry.searchY = y;
        y += BUTTON_HEIGHT + 2;
        int perRow = Math.max(1, width / 18);
        for (int i = 0; i < results.size(); i++) {
            controls.add(control(ControlKind.RESULT, entry.spec.name(), (i % perRow) * 18, y + (i / perRow) * 18, 18,
                    18, "", Component.literal(keyName(results.get(i))), results.get(i), 0, false));
        }
        return y + (results.size() + perRow - 1) / perRow * 18;
    }

    /**
     * Items whose id or name contains {@code text}, then resources of other stored kinds, or the tag {@code #text}; at
     * most {@link #ITEM_RESULTS}.
     */
    static List<LogicKey> search(String text) {
        String query = text.strip().toLowerCase(Locale.ROOT);
        List<LogicKey> found = new ArrayList<>();
        if (query.isEmpty()) {
            return found;
        }
        if (query.startsWith("#")) {
            ResourceLocation id = ResourceLocation.tryParse(query.substring(1));
            if (id != null) {
                TagKey<Item> tag = TagKey.create(Registries.ITEM, id);
                if (BuiltInRegistries.ITEM.getTag(tag).isPresent()) {
                    found.add(LogicKey.tag(tag));
                }
            }
            return found;
        }
        for (Item item : BuiltInRegistries.ITEM) {
            if (Items.AIR.equals(item)) {
                continue;
            }
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            if ((id != null && id.toString().contains(query))
                    || I18n.get(item.getDescriptionId()).toLowerCase(Locale.ROOT).contains(query)) {
                found.add(LogicKey.of(ItemKey.of(item)));
                if (found.size() == ITEM_RESULTS) {
                    return found;
                }
            }
        }
        addOthers(query, found);
        return found;
    }

    /**
     * Fluids (source fluids only) whose id or name contains {@code text}, then resources of other stored kinds, or the
     * fluid tag {@code #text}; at most {@link #ITEM_RESULTS}.
     */
    static List<LogicKey> searchFluids(String text) {
        String query = text.strip().toLowerCase(Locale.ROOT);
        List<LogicKey> found = new ArrayList<>();
        if (query.isEmpty()) {
            return found;
        }
        if (query.startsWith("#")) {
            ResourceLocation id = ResourceLocation.tryParse(query.substring(1));
            if (id != null) {
                TagKey<Fluid> tag = TagKey.create(Registries.FLUID, id);
                if (BuiltInRegistries.FLUID.getTag(tag).isPresent()) {
                    found.add(LogicKey.fluidTag(tag));
                }
            }
            return found;
        }
        for (Fluid fluid : BuiltInRegistries.FLUID) {
            // The empty fluid and flowing variants are no amounts anyone stores.
            if (!fluid.defaultFluidState().isSource()) {
                continue;
            }
            FluidKey key = FluidKey.of(fluid);
            ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
            if ((id != null && id.toString().contains(query)) || EditorHost.get().name(EditorHost.get().fluid(key))
                    .getString().toLowerCase(Locale.ROOT).contains(query)) {
                found.add(LogicKey.of(key));
                if (found.size() == ITEM_RESULTS) {
                    return found;
                }
            }
        }
        addOthers(query, found);
        return found;
    }

    /** Adds resources of other stored kinds (Mekanism's chemicals) whose id or name contains {@code query}. */
    private static void addOthers(String query, List<LogicKey> found) {
        List<StoredKey<?>> others = new ArrayList<>();
        EditorHost.get().searchOthers(query,
                key -> EditorHost.get().name(key).getString().toLowerCase(Locale.ROOT).contains(query),
                ITEM_RESULTS - found.size(), others);
        for (StoredKey<?> other : others) {
            found.add(LogicKey.of(other));
        }
    }

    /** Item tags whose id contains {@code text} (a leading {@code #} is ignored); at most {@link #ITEM_RESULTS}. */
    static List<LogicKey> searchTags(String text) {
        String query = text.strip().toLowerCase(Locale.ROOT);
        String plain = query.startsWith("#") ? query.substring(1) : query;
        List<LogicKey> found = new ArrayList<>();
        if (plain.isEmpty()) {
            return found;
        }
        // Allocates a stream per keystroke in the editor only; never on the server.
        BuiltInRegistries.ITEM.getTagNames().filter(tag -> tag.location().toString().contains(plain)).sorted((a, b) -> {
            // An exact match first, then by id.
            boolean exactA = a.location().toString().equals(plain);
            boolean exactB = b.location().toString().equals(plain);
            return exactA == exactB ? a.location().compareTo(b.location()) : exactA ? -1 : 1;
        }).limit(ITEM_RESULTS).forEach(tag -> found.add(LogicKey.tag(tag)));
        return found;
    }

    /** Puts the panel's text boxes where the scroll has them; hides those not wholly in the body. */
    private void placeBoxes() {
        for (Entry entry : entries) {
            place(entry.box, entry.boxY);
            place(entry.search, entry.searchY);
        }
    }

    private void place(@Nullable EditBox box, int contentY) {
        if (box == null) {
            return;
        }
        int y = panel.screenY(contentY);
        box.setX(panel.bodyLeft());
        box.setY(y);
        box.visible = canvas.graph() != null && y >= panel.bodyTop()
                && y + BUTTON_HEIGHT <= panel.bodyTop() + panel.bodyHeight() && !underMenu(box);
    }

    /** Whether {@code box} is under the open More menu, which is drawn first and would be covered by it. */
    private boolean underMenu(EditBox box) {
        EditorTopBar.Layout layout = bar;
        return moreOpen && layout != null && !menuButtons.isEmpty() && box.getX() < layout.menuX() + layout.menuWidth()
                && box.getX() + box.getWidth() > layout.menuX() && box.getY() < menuRowY(menuButtons.size());
    }

    private void clickControl(Control control) {
        if (readOnly) {
            return;
        }
        int id = canvas.selected();
        switch (control.kind()) {
            case CHOICE -> {
                setSetting(id, control.setting(), new SettingValue.Text<>(control.value()), false);
                rebuildPanel();
            }
            case FLAG -> {
                setSetting(id, control.setting(), new SettingValue.Flag<>(!control.on()), false);
                layoutPanel();
            }
            case LABEL -> {
                for (Entry entry : entries) {
                    EditBox box = entry.box;
                    if (entry.spec.name().equals(control.setting()) && box != null) {
                        lastTyped = "";
                        box.setValue(control.value());
                    }
                }
            }
            case HELD -> {
                ItemStack held = Minecraft.getInstance().player == null
                        ? ItemStack.EMPTY
                        : Minecraft.getInstance().player.getMainHandItem();
                if (!held.isEmpty()) {
                    setSetting(id, control.setting(), new SettingValue.Item<>(LogicKey.of(ItemKey.of(held.getItem()))),
                            false);
                    layoutPanel();
                }
            }
            case RESULT -> {
                LogicKey key = control.key();
                if (key != null) {
                    setSetting(id, control.setting(), new SettingValue.Item<>(key), false);
                    layoutPanel();
                }
            }
            case DELETE -> canvas.deleteSelection();
            case PIN -> togglePin(id);
            default -> {
            }
        }
    }

    // ---- drawing

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        canvas.beginFrame();
        double ux = scale.toUnits(mouseX);
        double uy = scale.toUnits(mouseY);
        int mx = (int) Math.floor(ux);
        int my = (int) Math.floor(uy);
        scale.push(graphics);
        int w = scale.width();
        int h = scale.height();
        graphics.fill(0, 0, w, h, AccentFrame.outline());
        graphics.fill(1, 1, w - 1, h - 1, AccentFrame.graphite());
        if (canvas.graph() == null) {
            TextScale.text(graphics, font, Component.translatable(EditorTexts.LOADING), canvas.view().viewX() + 4,
                    canvas.view().viewY() + 4, AccentFrame.label(), false);
        } else {
            drawStatus(graphics, mx, my);
            canvas.drawPalette(graphics, mx, my);
            canvas.drawCanvas(graphics, ux, uy);
            drawPanel(graphics, mx, my);
            canvas.drawWhy(graphics, mx, my);
        }
        for (AccentButton button : menuButtons) {
            button.visible = moreOpen;
        }
        EditorTopBar.Layout layout = bar;
        if (moreOpen && layout != null && !menuButtons.isEmpty()) {
            // A frame behind the open menu; the buttons are drawn over it with the other widgets.
            graphics.fill(layout.menuX() - 1, menuRowY(0) - 1, layout.menuX() + layout.menuWidth() + 1,
                    menuRowY(menuButtons.size()), AccentFrame.outline());
            if (overMenu(mx, my)) {
                canvas.setTooltip(null);
            }
        }
        placeBoxes();
        super.extractRenderState(graphics, mx, my, a);
        scale.pop(graphics);
        List<Component> lines = canvas.tooltip();
        if (lines != null) {
            // Long lines (a why reason, a whole status) wrap instead of running off the window.
            List<FormattedCharSequence> wrapped = new ArrayList<>(lines.size());
            int wrap = Math.max(TOOLTIP_MIN_WRAP, width / 2);
            for (Component line : lines) {
                wrapped.addAll(font.split(line, wrap));
            }
            graphics.setTooltipForNextFrame(font, wrapped, mouseX, mouseY);
        }
    }

    private void drawStatus(GuiGraphicsExtractor graphics, int mx, int my) {
        Component status;
        int colour = AccentFrame.label();
        if (readOnly && lockFree()) {
            status = editor.isEmpty()
                    ? Component.translatable(EditorTexts.EDITOR_LEFT_PLAIN)
                    : Component.translatable(EditorTexts.EDITOR_LEFT, editor);
            colour = StatusPalette.good();
        } else if (readOnly) {
            status = editor.isEmpty()
                    ? Component.translatable(EditorTexts.READ_ONLY_PLAIN)
                    : Component.translatable(EditorTexts.READ_ONLY, editor);
            colour = StatusPalette.warn();
        } else if (canvas.errors() > 0) {
            // A problem with the whole graph (too many nodes) has no node to sit on: it goes here.
            EditorNote wide = null;
            for (EditorNote note : canvas.notes()) {
                if (note.node() == GraphError.GRAPH) {
                    wide = note;
                }
            }
            status = wide == null
                    ? Component.translatable(EditorTexts.PROBLEMS, canvas.errors())
                    : NodeCanvas.noteText(wide);
            colour = StatusPalette.bad();
        } else if (dirty) {
            status = Component.translatable(EditorTexts.UNSAVED);
            colour = StatusPalette.warn();
        } else if (Boolean.TRUE.equals(savedPaused)) {
            status = Component.translatable(EditorTexts.SAVED_PAUSED);
            colour = StatusPalette.warn();
        } else if (debugPaused()) {
            status = Component.translatable(EditorTexts.DEBUG_PAUSED);
            colour = StatusPalette.warn();
        } else if (simulating()) {
            status = Component.translatable(EditorTexts.SIMULATING);
            colour = AccentFrame.accent();
        } else if (live != null) {
            status = Component.translatable(ControllerTexts.statusKey(LogicWorker.Status.byId(live.status())));
        } else {
            status = Component.empty();
        }
        EditorTopBar.Layout layout = bar;
        if (layout == null) {
            return;
        }
        int x = layout.statusX();
        AccentButton now = editNow;
        int room = now != null && now.visible ? layout.statusRoomBesideEditNow(GAP) : layout.statusWidth();
        String full = status.getString();
        TextScale.text(graphics, font, TextFit.fit(full, room, font::width), x, 4, colour, false);
        if (my >= 2 && my < 2 + BUTTON_HEIGHT) {
            if (mx >= x && mx < x + room && TextFit.cut(full, room, font::width)) {
                canvas.setTooltip(List.of(status));
            }
            EditBox box = nameBox;
            // The name box shows the start of a long name; its whole text is the tooltip while it is not edited.
            if (box != null && !box.isFocused() && mx >= layout.nameX() && mx < layout.nameX() + layout.nameWidth()
                    && TextFit.cut(box.getValue(), box.getInnerWidth(), font::width)) {
                canvas.setTooltip(List.of(Component.literal(box.getValue())));
            }
        }
    }

    private void drawPanel(GuiGraphicsExtractor graphics, int mx, int my) {
        LogicNode<LogicKey> node = selectedNode();
        Component heading = showHistory
                ? Component.translatable(EditorTexts.HISTORY)
                : node == null
                        ? Component.translatable(EditorTexts.SETTINGS)
                        : Component.literal(canvas.title(node.type()));
        panel.begin(graphics, font, heading, NodeCanvas.PANEL_STYLE);
        int lineIndex = 0;
        int left = panel.bodyLeft();
        for (Control control : controls) {
            if (control.kind() == ControlKind.LINE) {
                if (panel.shows(control.y(), control.height()) && lineIndex < panelLines.size()) {
                    TextScale.text(graphics, font, panelLines.get(lineIndex), left, panel.screenY(control.y()),
                            control.colour(), false);
                }
                lineIndex++;
                continue;
            }
            if (!panel.shows(control.y(), control.height())) {
                continue;
            }
            int x = left + control.x();
            int y = panel.screenY(control.y());
            boolean hovered = !readOnly && mx >= x && my >= y && mx < x + control.width() && my < y + control.height()
                    && panel.bodyContains(mx, my);
            drawControl(graphics, control, x, y, hovered);
            if (control.kind() != ControlKind.RESULT && !control.shown().equals(control.full()) && mx >= x && my >= y
                    && mx < x + control.width() && my < y + control.height() && panel.bodyContains(mx, my)) {
                canvas.setTooltip(List.of(Component.literal(control.full())));
            }
        }
        panel.end(graphics);
    }

    private void drawControl(GuiGraphicsExtractor graphics, Control control, int x, int y, boolean hovered) {
        int w = control.width();
        int h = control.height();
        String shown = control.shown();
        switch (control.kind()) {
            case CHOICE, FLAG, HELD, DELETE, PIN -> {
                boolean on = control.on();
                graphics.fill(x, y, x + w, y + h, hovered ? AccentFrame.text() : AccentFrame.slotEdge());
                graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1,
                        on
                                ? AccentFrame.accent()
                                : control.kind() == ControlKind.DELETE ? 0xFF5A2020 : AccentFrame.slot());
                TextScale.text(graphics, font, shown, x + (w - font.width(shown)) / 2, y + (h - 8) / 2 + 1,
                        on ? 0xFFFFFFFF : AccentFrame.text(), false);
            }
            case LABEL -> {
                graphics.fill(x, y, x + w, y + h, hovered ? AccentFrame.text() : AccentFrame.slotEdge());
                graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, AccentFrame.slot());
                graphics.fill(x + 2, y + 3, x + 6, y + 7, control.colour());
                TextScale.text(graphics, font, shown, x + 8, y + 1, AccentFrame.text(), false);
            }
            case ITEM -> {
                AccentFrame.slot(graphics, x + 1, y + 1);
                drawKey(graphics, control.key(), control.icon(), x + 1, y + 1);
                TextScale.text(graphics, font, shown, x + 21, y + 5,
                        control.key() == null ? AccentFrame.label() : AccentFrame.text(), false);
            }
            case RESULT -> {
                if (hovered) {
                    graphics.fill(x, y, x + w, y + h, HOVER);
                    canvas.setTooltip(List.of(Component.literal(shown)));
                }
                drawKey(graphics, control.key(), control.icon(), x + 1, y + 1);
            }
            case LINE -> {
            }
        }
    }

    /**
     * A panel control with its text cut to fit and its item icon made once, so drawing a frame makes neither. A label
     * chip shows {@code value}; the rest show {@code text}.
     */
    private Control control(ControlKind kind, String setting, int x, int y, int width, int height, String value,
            @Nullable Component text, @Nullable LogicKey key, int colour, boolean on) {
        String full = kind == ControlKind.LABEL ? value : text == null ? "" : text.getString();
        int room = switch (kind) {
            case LABEL -> width - 10;
            case ITEM -> width - 22;
            case RESULT -> Integer.MAX_VALUE;
            default -> width - 4;
        };
        String shown = room == Integer.MAX_VALUE ? full : TextFit.fit(full, Math.max(0, room), font::width);
        return new Control(kind, setting, x, y, width, height, value, shown, full, key,
                key == null ? ItemStack.EMPTY : icon(key), colour, on);
    }

    // ---- input

    private MouseButtonEvent units(MouseButtonEvent event) {
        return new MouseButtonEvent(scale.toUnits(event.x()), scale.toUnits(event.y()), event.buttonInfo());
    }

    @Override
    public void mouseMoved(double x, double y) {
        super.mouseMoved(scale.toUnits(x), scale.toUnits(y));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent raw, boolean doubleClick) {
        MouseButtonEvent event = units(raw);
        if (canvas.modalOpen()) {
            // The quick-add search and a group rename are modal: any click goes to them (a pick, or closing).
            canvas.mouseClicked(event.button(), event.x(), event.y(), false);
            return true;
        }
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        if (!moreOpen && event.button() == 0 && canvas.clickWhy(event.x(), event.y())) {
            return true;
        }
        if (moreOpen) {
            // A click on a greyed-out menu row does nothing; a click anywhere else only closes the menu.
            if (!overMenu(event.x(), event.y())) {
                moreOpen = false;
            }
            return true;
        }
        setFocused(null);
        if (canvas.graph() == null) {
            return false;
        }
        double ux = event.x();
        double uy = event.y();
        if (panel.bodyContains(ux, uy)) {
            if (event.button() == 0) {
                for (Control control : controls) {
                    int x = panel.bodyLeft() + control.x();
                    int y = panel.screenY(control.y());
                    if (control.kind() != ControlKind.LINE && control.kind() != ControlKind.ITEM && ux >= x && uy >= y
                            && ux < x + control.width() && uy < y + control.height()) {
                        clickControl(control);
                        return true;
                    }
                }
            }
            return true;
        }
        return canvas.mouseClicked(event.button(), ux, uy, doubleClick, Screen.hasShiftDown());
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent raw, double dx, double dy) {
        MouseButtonEvent event = units(raw);
        if (!canvas.dragging()) {
            return super.mouseDragged(event, scale.toUnits(dx), scale.toUnits(dy));
        }
        canvas.mouseDragged(event.x(), event.y(), scale.toUnits(dx), scale.toUnits(dy));
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent raw) {
        MouseButtonEvent event = units(raw);
        boolean ended = canvas.mouseReleased(event.x(), event.y());
        return super.mouseReleased(event) || ended;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        double ux = scale.toUnits(x);
        double uy = scale.toUnits(y);
        if (canvas.scrollPalette(ux, uy, scrollY) || panel.mouseScrolled(ux, uy, scrollY, Accent.ROW * 2)
                || canvas.scrollView(ux, uy, scrollX, scrollY)) {
            return true;
        }
        return super.mouseScrolled(ux, uy, scrollX, scrollY);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return canvas.charTyped(event.codepoint()) || super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (canvas.keyPressed(event.key())) {
            return true;
        }
        if (event.isEscape()) {
            if (moreOpen) {
                moreOpen = false;
                return true;
            }
            if (canvas.cancelPending()) {
                return true;
            }
            onClose();
            return true;
        }
        if (getFocused() instanceof EditBox box && box.isFocused()) {
            return super.keyPressed(event);
        }
        int key = event.key();
        if (event.hasControlDown()) {
            if (key == InputConstants.KEY_Z) {
                if (event.hasShiftDown()) {
                    redo();
                } else {
                    undo();
                }
                return true;
            }
            if (key == InputConstants.KEY_Y) {
                redo();
                return true;
            }
            if (key == InputConstants.KEY_S) {
                if (dirty) {
                    save();
                }
                return true;
            }
        }
        if (key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) {
            canvas.deleteSelection();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    @SuppressWarnings("ReferenceEquality") // the menu holds a new history list after each change
    public void tick() {
        super.tick();
        if (Minecraft.getInstance().player == null
                || Minecraft.getInstance().player.containerMenu.containerId != menu.containerId) {
            Minecraft.getInstance().setScreen(null);
            return;
        }
        canvas.tick();
        long run = wantedRun;
        if (run >= 0 && Minecraft.getInstance().level != null
                && Minecraft.getInstance().level.getGameTime() - lastReplayAsk >= LogicEditing.DEBUG_INTERVAL) {
            // At most one request per DEBUG_INTERVAL: a scrub asks only for the run it rests on.
            wantedRun = -1;
            debug(EditorPayloads.DEBUG_REPLAY, run);
        }
        AccentButton now = editNow;
        if (now != null) {
            now.visible = lockFree();
        }
        if (showHistory && menu.history(index) != shownHistory) {
            layoutPanel();
        }
        // The server leaves an open asked too soon after another unanswered (its rate limit): ask again.
        if (canvas.graph() == null && ++waited % ASK_AGAIN_TICKS == 0) {
            Platform.get().network().sendToServer(new EditorPayloads.Open(menu.containerId, index));
        }
    }

    /** Escape and Back go back to the controller screen; unsaved changes need a second press. */
    @Override
    public void onClose() {
        if (dirty && !readOnly && !leaveArmed) {
            leaveArmed = true;
            canvas.flash(Component.translatable(EditorTexts.LEAVE_UNSAVED), StatusPalette.warn());
            return;
        }
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public void removed() {
        super.removed();
        if (!closed) {
            closed = true;
            Platform.get().network().sendToServer(new EditorPayloads.Close(menu.containerId));
        }
    }
}
