package dev.silencebound.maxtech.lib.client.logic;

import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentFrame;
import dev.silencebound.maxtech.lib.api.client.gui.StatusPalette;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.api.logic.LogicPort;
import dev.silencebound.maxtech.lib.api.logic.LogicPortType;
import dev.silencebound.maxtech.lib.api.text.TextFit;
import dev.silencebound.maxtech.lib.client.gui.PanView;
import dev.silencebound.maxtech.lib.client.gui.RightAngleWire;
import dev.silencebound.maxtech.lib.client.gui.SidePanel;
import dev.silencebound.maxtech.lib.logic.LogicCompiler;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Port;
import dev.silencebound.maxtech.lib.logic.PortType;
import dev.silencebound.maxtech.lib.logic.Sequences;
import dev.silencebound.maxtech.lib.logic.Wire;
import dev.silencebound.maxtech.lib.logic.editor.EditorGraph;
import dev.silencebound.maxtech.lib.logic.editor.EditorLang;
import dev.silencebound.maxtech.lib.logic.editor.EditorNote;
import dev.silencebound.maxtech.lib.logic.editor.LiveLine;
import dev.silencebound.maxtech.lib.logic.editor.NodeLayout;
import dev.silencebound.maxtech.lib.logic.editor.Palette;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The node editor's canvas, palette and why line, for a screen that hosts them (Storage's logic editor): a pannable
 * canvas ({@link PanView}) with compact nodes, typed ports and right-angled wires ({@link RightAngleWire}), the palette
 * by category ({@link SidePanel}) and the why line with its panel of steps under the canvas. Dragging from a port draws
 * a wire that joins only a port of the same type; dropped on empty space, it leaves the palette showing only the nodes
 * that take it. Errors and warnings show on their nodes (the compiler runs on the client too); live values on wires and
 * nodes come from the host.
 *
 * <p>
 * Nodes draw from the logic api ({@link NodeLook}, {@link NodeArt}), so another mod's nodes get their ports and
 * colours. The host owns the graph's undo, saving, the top bar and the settings panel, and hears about changes through
 * {@link Host}. Everything is in the host screen's units ({@code PixelScale}). Client thread only.
 *
 * @param <K>
 *            the host's item setting type
 */
public final class NodeCanvas<K> {
    /** What the canvas needs from the screen that hosts it. Client thread. */
    public interface Host<K> {
        /** Whether the graph may be changed now (it arrived and is not read-only). */
        boolean editable();

        /**
         * Runs {@code action} on the graph as one undoable step and, when it changed something, refreshes the canvas
         * ({@link NodeCanvas#refresh}); false when it changed nothing or editing is off.
         */
        boolean change(Predicate<EditorGraph<K>> action);

        /** The first move of a node drag changed the graph from {@code before}: one undo step, unsaved. */
        void moved(LogicGraph<K> before);

        /** The selected node is now {@code id} (-1 for none). */
        void selected(int id);

        /** The canvas rebuilt its caches from the graph ({@link NodeCanvas#refresh}). */
        void refreshed();

        /** The most nodes a graph may hold. */
        int maxNodes();

        /** The name of an item setting's value. */
        String keyName(K key);

        /** Whether node {@code id}'s value is pinned to the host's overview. */
        boolean pinned(int id);

        /** The device labels the compiler checks label settings against. */
        EditorNote.Labels labels();
    }

    private enum Drag {
        NONE, PAN, NODE, WIRE, PALETTE
    }

    /** The palette row's text starts this far into the body (after the category mark). */
    private static final int PALETTE_TEXT = 7;
    /** How many steps the why panel shows before it scrolls by clipping. */
    private static final int WHY_ROWS = 8;
    private static final int WHY_HEIGHT = EditorLayout.WHY_HEIGHT;
    /** A palette row: one line of text, 2 px clear above and below. */
    private static final int ROW = Accent.ROW;
    /** Where a palette row's text sits in it. */
    private static final int ROW_TEXT = (ROW - 8) / 2;
    private static final int GRID = 16;
    private static final int STUB = 6;
    private static final long FLASH_MILLIS = 3500;
    private static final int PIN_MARK = 0xFF40C8E0;

    // Colours: Accent Frame for the frame, the concept page's port colours for wires and ports.
    /** The canvas's background. */
    public static final int CANVAS = 0xFF101316;
    private static final int GRID_COLOUR = 0xFF191D21;
    /** The edge of the selected node or wire. */
    public static final int SELECTED = 0xFFFFFF55;
    /** The colour of the why line and of nodes on it. */
    public static final int WHY_MARK = 0xFFFF9F40;
    private static final int LIVE_BACK = 0xC0000000;
    private static final int HOVER = 0x30FFFFFF;
    /** The look of the palette and the host's settings panel. */
    public static final SidePanel.Style PANEL_STYLE = new SidePanel.Style(AccentFrame.graphite(), AccentFrame.outline(),
            AccentFrame.text());

    private final Host<K> host;
    private final Function<K, String> keyName;
    private Font font = Minecraft.getInstance().font;
    private final PanView view = new PanView();
    private final SidePanel palette = new SidePanel();
    /** Whether the palette lists every node type or only the common ones; remembered for the player. */
    private boolean paletteAll = LogicEditorPrefs.paletteAll();
    private List<Palette.Row> rows = Palette.rows(paletteAll);
    private final boolean[] accepts = new boolean[Palette.rows(true).size()];
    private final List<Component> reasons = new ArrayList<>(accepts.length);
    private boolean centred;

    private @Nullable EditorGraph<K> graph;

    // Caches rebuilt when the graph changes, so drawing a frame looks nothing up by name.
    private final Int2ObjectOpenHashMap<LogicNode<K>> byId = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectOpenHashMap<List<EditorNote>> notesByNode = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectOpenHashMap<String> summaries = new Int2ObjectOpenHashMap<>();
    private final Map<NodeType, String> titles = new HashMap<>();
    /** Full summaries, for the tooltip when the shown one is shortened. */
    private final Int2ObjectOpenHashMap<String> fullSummaries = new Int2ObjectOpenHashMap<>();
    /** Per node: its width ({@link NodeLayout#width}), height and its title fitted to it. */
    private final Int2IntOpenHashMap widths = new Int2IntOpenHashMap();
    private final Int2IntOpenHashMap heights = new Int2IntOpenHashMap();
    private final Int2ObjectOpenHashMap<String> nodeTitles = new Int2ObjectOpenHashMap<>();
    /** Per node: the ports it shows ({@link NodeLook}). */
    private final Int2ObjectOpenHashMap<List<LogicPort>> inPorts = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectOpenHashMap<List<LogicPort>> outPorts = new Int2ObjectOpenHashMap<>();
    /** Per node with a live line: the line fitted to the node, its colour and its tooltip. */
    private final Int2ObjectOpenHashMap<String> liveLines = new Int2ObjectOpenHashMap<>();
    private final Int2IntOpenHashMap liveColours = new Int2IntOpenHashMap();
    private final Int2ObjectOpenHashMap<List<Component>> liveTips = new Int2ObjectOpenHashMap<>();
    private boolean liveCountdown;
    /** Palette titles fitted to the palette's width, made once per layout. */
    private final Map<NodeType, String> paletteTitles = new HashMap<>();
    private List<EditorNote> notes = List.of();
    private int errors;
    private Wire[] wires = new Wire[0];
    private int[] wireOut = new int[0];
    private int[] wireIn = new int[0];
    private LogicPortType[] wireTypes = new LogicPortType[0];
    private @Nullable String[] wireLabels = new String[0];
    private boolean[] wireLit = new boolean[0];

    // Live values from the host.
    private boolean live;
    private long runs;
    private final Int2ObjectOpenHashMap<Object2LongOpenHashMap<String>> liveValues = new Int2ObjectOpenHashMap<>();
    private int[] whyNodes = new int[0];
    private @Nullable Component whyLine;
    /** Whether the why panel over the canvas's bottom lists every step; a row selects its node. */
    private boolean whyOpen;
    private List<Component> whyLines = List.of();

    // Selection and dragging.
    private int selected = -1;
    private @Nullable Wire selectedWire;
    private Drag drag = Drag.NONE;
    private int dragNode = -1;
    private double grabX;
    private double grabY;
    private @Nullable LogicGraph<K> dragBefore;
    private int wireNode = -1;
    private String wirePort = "";
    private LogicPortType wireType = LogicPortType.EVENT;
    private boolean wireFromOutput;
    private double wireX;
    private double wireY;
    private boolean pending;
    private @Nullable NodeType paletteType;
    private int paletteTypeHeight;
    private double pressX;
    private double pressY;

    private @Nullable Component flash;
    private int flashColour = StatusPalette.bad();
    private long flashUntil;
    private final int[] route = new int[RightAngleWire.MAX_POINTS * 2];
    private final int[] labelAt = new int[2];
    private @Nullable List<Component> tooltip;

    public NodeCanvas(Host<K> host) {
        this.host = host;
        this.keyName = host::keyName;
    }

    // ---- layout

    /** The palette's width for {@code font}: its widest row, heading or node name, within the layout's bounds. */
    public static int paletteWidth(Font font) {
        // Sized for every node type, so switching between Common and All keeps the layout.
        List<String> texts = new ArrayList<>();
        texts.add(I18n.get(EditorLang.PALETTE_COMMON));
        texts.add(I18n.get(EditorLang.PALETTE_ALL));
        for (Palette.Row row : Palette.rows(true)) {
            texts.add(row.type().map(type -> I18n.get(type.nameKey()))
                    .orElseGet(() -> I18n.get(row.category().nameKey())));
        }
        return TextFit.grow(TextFit.widest(texts, font::width) + PALETTE_TEXT + 6 + SidePanel.SCROLLBAR_WIDTH,
                EditorLayout.PALETTE_MIN, EditorLayout.PALETTE_MAX);
    }

    /** Places the palette and the canvas where {@code layout} has them and fits the titles to them. */
    public void layout(Font font, EditorLayout layout) {
        this.font = font;
        var box = layout.palette();
        palette.setBounds(box.x(), box.y(), box.width(), box.height());
        palette.setContentHeight(rows.size() * ROW);
        var shown = layout.view();
        view.setViewport(shown.x(), shown.y(), shown.width(), shown.height());
        for (NodeType type : NodeTypes.all()) {
            String title = I18n.get(type.nameKey());
            titles.put(type, title);
            paletteTitles.put(type, TextFit.fit(title, palette.bodyWidth() - PALETTE_TEXT - 1, font::width));
        }
        refresh();
    }

    /** The pannable canvas. */
    public PanView view() {
        return view;
    }

    /** The full title of {@code type}. */
    public String title(NodeType type) {
        String title = titles.get(type);
        return title == null ? type.id() : title;
    }

    // ---- the graph

    /** The graph being edited; null until it arrives. */
    public @Nullable EditorGraph<K> graph() {
        return graph;
    }

    /** Shows {@code loaded} in place of the graph; the host calls {@link #refresh} once it has set up around it. */
    public void load(LogicGraph<K> loaded) {
        EditorGraph<K> current = graph;
        if (current == null) {
            graph = new EditorGraph<>(loaded);
        } else {
            current.load(loaded);
        }
    }

    /**
     * Once, after the first graph: centres the view on node {@code focus} and selects it, or on the whole graph when
     * {@code focus} is -1 or not in the graph.
     */
    public void centreOnce(int focus) {
        if (centred || graph == null) {
            return;
        }
        centred = true;
        LogicNode<K> focused = focus >= 0 ? byId.get(focus) : null;
        if (focused == null) {
            centreView();
        } else {
            view.centreOn(focused.x() + width(focused) / 2, focused.y() + height(focused) / 2);
            select(focus);
        }
    }

    /** The node {@code id} as last refreshed, or null. */
    public @Nullable LogicNode<K> node(int id) {
        return byId.get(id);
    }

    /** The selected node's id, or -1. */
    public int selected() {
        return selected;
    }

    /** The notes of the last compile. */
    public List<EditorNote> notes() {
        return notes;
    }

    /** The notes on node {@code id}, or null. */
    public @Nullable List<EditorNote> notes(int id) {
        return notesByNode.get(id);
    }

    /** How many of the notes are errors. */
    public int errors() {
        return errors;
    }

    /** Selects node {@code id} (-1 for none); the host hears of a change. */
    public void select(int id) {
        if (selected != id) {
            selected = id;
            selectedWire = null;
            host.selected(id);
        }
    }

    /** Deletes the selected wire or node. */
    public void deleteSelection() {
        Wire wire = selectedWire;
        if (wire != null) {
            host.change(g -> g.remove(wire));
            selectedWire = null;
        } else if (selected >= 0) {
            int id = selected;
            if (host.change(g -> g.remove(id))) {
                selected = -1;
                host.selected(-1);
            }
        }
    }

    /** Rebuilds every cache from the graph: nodes by id, notes, summaries, ports, wires and the canvas bounds. */
    public void refresh() {
        EditorGraph<K> current = graph;
        byId.clear();
        notesByNode.clear();
        summaries.clear();
        fullSummaries.clear();
        widths.clear();
        heights.clear();
        nodeTitles.clear();
        inPorts.clear();
        outPorts.clear();
        if (current == null) {
            return;
        }
        for (LogicNode<K> node : current.nodes()) {
            byId.put(node.id(), node);
            inPorts.put(node.id(), NodeLook.inputs(node));
            outPorts.put(node.id(), NodeLook.outputs(node));
            heights.put(node.id(), NodeLayout.height(inPorts.get(node.id()).size(), outPorts.get(node.id()).size(),
                    LiveLine.has(node.type())));
            String summary = NodeArt.summary(node, keyName);
            String title = title(node.type());
            int width = NodeLayout.width(font.width(title),
                    Math.max(font.width(summary), NodeArt.liveSampleWidth(font, node)));
            widths.put(node.id(), width);
            nodeTitles.put(node.id(), NodeLayout.fitTitle(title, width, font::width));
            summaries.put(node.id(), NodeLayout.fitLine(summary, width, font::width));
            fullSummaries.put(node.id(), summary);
        }
        if (selected >= 0 && !byId.containsKey(selected)) {
            selected = -1;
        }
        LogicGraph<K> snapshot = current.snapshot();
        notes = EditorNote.of(LogicCompiler.compile(snapshot, host.maxNodes()), host.labels());
        errors = 0;
        for (EditorNote note : notes) {
            errors += note.error() ? 1 : 0;
            List<EditorNote> list = notesByNode.get(note.node());
            if (list == null) {
                list = new ArrayList<>(2);
                notesByNode.put(note.node(), list);
            }
            list.add(note);
        }
        List<Wire> list = current.wires();
        int n = list.size();
        wires = list.toArray(new Wire[0]);
        wireOut = new int[n];
        wireIn = new int[n];
        wireTypes = new LogicPortType[n];
        wireLabels = new String[n];
        wireLit = new boolean[n];
        for (int i = 0; i < n; i++) {
            Wire wire = wires[i];
            List<LogicPort> from = outPorts.get(wire.from());
            List<LogicPort> to = inPorts.get(wire.to());
            wireOut[i] = from == null ? -1 : NodeLook.index(from, wire.output());
            wireIn[i] = to == null ? -1 : NodeLook.index(to, wire.input());
            wireTypes[i] = from == null || wireOut[i] < 0 ? LogicPortType.EVENT : from.get(wireOut[i]).type();
        }
        Wire chosen = selectedWire;
        if (chosen != null && !list.contains(chosen)) {
            selectedWire = null;
        }
        updateBounds();
        refreshWireLabels();
        refreshLiveLines();
        host.refreshed();
    }

    private void updateBounds() {
        EditorGraph<K> current = graph;
        int minX = 0;
        int minY = 0;
        int maxX = view.viewWidth();
        int maxY = view.viewHeight();
        if (current != null && current.size() > 0) {
            minX = Integer.MAX_VALUE;
            minY = Integer.MAX_VALUE;
            maxX = Integer.MIN_VALUE;
            maxY = Integer.MIN_VALUE;
            for (LogicNode<K> node : current.nodes()) {
                minX = Math.min(minX, node.x());
                minY = Math.min(minY, node.y());
                maxX = Math.max(maxX, node.x() + width(node));
                maxY = Math.max(maxY, node.y() + height(node));
            }
        }
        int padX = view.viewWidth() / 2;
        int padY = view.viewHeight() / 2;
        view.setContent(minX - padX, minY - padY, maxX + padX, maxY + padY, 24);
    }

    private void centreView() {
        EditorGraph<K> current = graph;
        if (current == null || current.size() == 0) {
            view.centreOn(view.viewWidth() / 2, view.viewHeight() / 2);
            return;
        }
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (LogicNode<K> node : current.nodes()) {
            minX = Math.min(minX, node.x());
            minY = Math.min(minY, node.y());
            maxX = Math.max(maxX, node.x() + width(node));
            maxY = Math.max(maxY, node.y() + height(node));
        }
        view.centreOn((minX + maxX) / 2, (minY + maxY) / 2);
    }

    private int height(LogicNode<K> node) {
        return heights.getOrDefault(node.id(), NodeLayout.HEADER);
    }

    private int width(LogicNode<K> node) {
        return widths.getOrDefault(node.id(), NodeLayout.WIDTH);
    }

    /** A new node's width before it has settings: its title's. */
    private int width(NodeType type) {
        return NodeLayout.width(font.width(title(type)), 0);
    }

    // ---- live values

    /**
     * The values of the last run, read from the host's list with {@code reader}: run count {@code runs}, outputs and
     * live line entries {@code values}, the why line {@code line} and its steps {@code steps} (newest first), each on
     * the node in {@code stepNodes}.
     */
    public <V> void live(long runs, List<V> values, LiveReader<V> reader, @Nullable Component line,
            List<Component> steps, int[] stepNodes) {
        this.live = true;
        this.runs = runs;
        liveValues.clear();
        for (V value : values) {
            Object2LongOpenHashMap<String> outputs = liveValues.get(reader.node(value));
            if (outputs == null) {
                outputs = new Object2LongOpenHashMap<>(4);
                liveValues.put(reader.node(value), outputs);
            }
            outputs.put(reader.output(value), reader.value(value));
        }
        refreshLiveLines();
        whyLine = line;
        whyLines = steps;
        whyNodes = stepNodes.clone();
        refreshWireLabels();
    }

    /** Forgets the live values until the host sends new ones. */
    public void clearLive() {
        live = false;
    }

    /** Remakes the live lines while a delay counts down; call each tick. */
    public void tick() {
        if (liveCountdown) {
            refreshLiveLines();
        }
    }

    private void refreshWireLabels() {
        for (int i = 0; i < wires.length; i++) {
            wireLabels[i] = null;
            wireLit[i] = false;
            Object2LongOpenHashMap<String> outputs = liveValues.get(wires[i].from());
            if (!live || outputs == null || !outputs.containsKey(wires[i].output())) {
                continue;
            }
            long value = outputs.getLong(wires[i].output());
            switch (wireTypes[i]) {
                case NUMBER -> wireLabels[i] = InfoFormat.number(value);
                case YES_NO -> wireLabels[i] = I18n.get(value != 0 ? EditorLang.VALUE_YES : EditorLang.VALUE_NO);
                case EVENT -> wireLit[i] = runs > 0 && value == runs;
                default -> {
                }
            }
        }
    }

    /**
     * Rebuilds the live lines inside nodes from the last live values: the watched count or value, a state, the time a
     * delay has left. Called when values arrive, when the graph changes and every tick while a delay counts down.
     */
    private void refreshLiveLines() {
        liveLines.clear();
        liveColours.clear();
        liveTips.clear();
        liveCountdown = false;
        EditorGraph<K> current = graph;
        if (current == null || !live || Minecraft.getInstance().level == null) {
            return;
        }
        long now = Minecraft.getInstance().level.getGameTime();
        for (LogicNode<K> node : current.nodes()) {
            Optional<LiveLine.Spec> found = LiveLine.of(node.type());
            Object2LongOpenHashMap<String> values = liveValues.get(node.id());
            if (found.isEmpty() || values == null || !values.containsKey(found.get().entry())) {
                continue;
            }
            LiveLine.Spec spec = found.get();
            NodeArt.Live line = NodeArt.live(node, spec, values.getLong(spec.entry()), now);
            liveCountdown |= line.countdown();
            String text = line.text();
            int colour = line.colour();
            List<Component> tips = new ArrayList<>(line.tips());
            int room = NodeLayout.lineRoom(width(node));
            if (TextFit.cut(text, room, font::width) && spec.format() != LiveLine.Format.CROSSING) {
                tips.add(Component.literal(text));
            }
            liveLines.put(node.id(), TextFit.fit(text, room, font::width));
            liveColours.put(node.id(), colour);
            if (!tips.isEmpty()) {
                liveTips.put(node.id(), tips);
            }
        }
    }

    // ---- messages and tooltips

    /** Shows {@code message} on the why line for a few seconds, marked by its status colour. */
    public void flash(Component message, int colour) {
        String mark = colour == StatusPalette.bad()
                ? StatusPalette.mark(StatusPalette.Tone.BAD)
                : colour == StatusPalette.warn()
                        ? StatusPalette.mark(StatusPalette.Tone.WARN)
                        : colour == StatusPalette.good() ? StatusPalette.mark(StatusPalette.Tone.GOOD) : "";
        flash = mark.isEmpty() ? message : Component.literal(mark).append(message);
        flashColour = colour;
        flashUntil = Util.getMillis() + FLASH_MILLIS;
    }

    /** Starts a frame: no tooltip yet. */
    public void beginFrame() {
        tooltip = null;
    }

    /** The tooltip the frame shows, set by the parts drawn last; null for none. */
    public @Nullable List<Component> tooltip() {
        return tooltip;
    }

    /** Sets the frame's tooltip (the host's own parts use it too, so the last part drawn wins). */
    public void setTooltip(@Nullable List<Component> lines) {
        tooltip = lines;
    }

    /** A note's text. */
    public static Component noteText(EditorNote note) {
        return note.arg().isEmpty()
                ? Component.translatable(note.key())
                : Component.translatable(note.key(), note.arg());
    }

    /** A note's status mark. */
    public static String noteMark(EditorNote note) {
        return StatusPalette.mark(note.error() ? StatusPalette.Tone.BAD : StatusPalette.Tone.WARN);
    }

    // ---- drawing

    /** Whether ({@code x}, {@code y}) is on the palette's heading, which switches Common and All. */
    private boolean paletteHeading(double x, double y) {
        return palette.contains(x, y) && y < palette.bodyTop();
    }

    /** Draws the palette with the mouse at ({@code mx}, {@code my}). */
    public void drawPalette(GuiGraphicsExtractor graphics, int mx, int my) {
        boolean filtering = drag == Drag.WIRE || pending;
        String heading = filtering
                ? EditorLang.PALETTE_PICK
                : paletteAll ? EditorLang.PALETTE_ALL : EditorLang.PALETTE_COMMON;
        palette.begin(graphics, font, Component.translatable(heading), PANEL_STYLE);
        if (paletteHeading(mx, my)) {
            tooltip = List.of(Component.translatable(paletteAll ? EditorLang.SHOW_COMMON : EditorLang.SHOW_ALL));
        }
        int hovered = palette.bodyContains(mx, my) ? (int) Math.floor(palette.contentY(my) / ROW) : -1;
        for (int i = 0; i < rows.size(); i++) {
            if (!palette.shows(i * ROW, ROW)) {
                continue;
            }
            Palette.Row row = rows.get(i);
            int y = palette.screenY(i * ROW);
            int x = palette.bodyLeft();
            if (row.type().isEmpty()) {
                TextScale.text(graphics, font, I18n.get(row.category().nameKey()), x, y + ROW_TEXT,
                        NodeArt.categoryColour(NodeLook.category(row.category())), false);
                continue;
            }
            NodeType type = row.type().get();
            boolean usable = host.editable() && (!filtering || accepts[i]);
            if (i == hovered && usable) {
                graphics.fill(x - 1, y, x + palette.bodyWidth(), y + ROW, HOVER);
            }
            graphics.fill(x + 1, y + ROW_TEXT + 2, x + 4, y + ROW_TEXT + 5,
                    usable ? NodeArt.categoryColour(NodeLook.category(type)) : Accent.palette().dim());
            TextScale.text(graphics, font, paletteTitles.getOrDefault(type, ""), x + 7, y + ROW_TEXT,
                    usable ? AccentFrame.text() : Accent.palette().dim(), false);
            if (i == hovered && filtering && !accepts[i] && i < reasons.size()) {
                tooltip = List.of(Component.literal(title(type)), reasons.get(i));
            } else if (i == hovered) {
                // The whole name and what the node does.
                tooltip = List.of(Component.literal(title(type)),
                        Component.translatable(type.descriptionKey()).withStyle(ChatFormatting.GRAY));
            }
        }
        palette.end(graphics);
    }

    /** Works out which palette rows take the wire being dragged (or waiting), with the reason for the rest. */
    private void filterPalette() {
        reasons.clear();
        PortType type = NodeLook.portType(wireType);
        Component typeName = Component.translatable(type.nameKey());
        for (int i = 0; i < rows.size(); i++) {
            Optional<NodeType> row = rows.get(i).type();
            accepts[i] = row.isPresent() && Palette.joinPort(row.get(), type, wireFromOutput).isPresent();
            reasons.add(Component.translatable(wireFromOutput ? EditorLang.TAKES_NO : EditorLang.GIVES_NO, typeName));
        }
    }

    /** Draws the canvas with its nodes and wires, the mouse at ({@code ux}, {@code uy}). */
    public void drawCanvas(GuiGraphicsExtractor graphics, double ux, double uy) {
        EditorGraph<K> current = graph;
        if (current == null) {
            return;
        }
        int left = view.viewX();
        int top = view.viewY();
        int right = left + view.viewWidth();
        int bottom = top + view.viewHeight();
        graphics.fill(left - 1, top - 1, right + 1, bottom + 1, AccentFrame.outline());
        graphics.enableScissor(left, top, right, bottom);
        graphics.fill(left, top, right, bottom, CANVAS);
        int firstX = view.scrollX() - Math.floorMod(view.scrollX(), GRID);
        for (int x = view.screenX(firstX); x < right; x += GRID) {
            graphics.fill(x, top, x + 1, bottom, GRID_COLOUR);
        }
        int firstY = view.scrollY() - Math.floorMod(view.scrollY(), GRID);
        for (int y = view.screenY(firstY); y < bottom; y += GRID) {
            graphics.fill(left, y, right, y + 1, GRID_COLOUR);
        }
        double cx = view.canvasX(ux);
        double cy = view.canvasY(uy);
        boolean overCanvas = view.contains(ux, uy) && drag != Drag.PALETTE;
        for (int i = 0; i < wires.length; i++) {
            drawWire(graphics, i);
        }
        int hoverNode = overCanvas && drag == Drag.NONE ? nodeAt(cx, cy) : -1;
        for (LogicNode<K> node : current.nodes()) {
            drawNode(graphics, node, node.id() == hoverNode, cx, cy, overCanvas);
        }
        CanvasFade.draw(graphics, left, top, right, bottom, CANVAS);
        if (drag == Drag.WIRE || pending) {
            LogicNode<K> from = byId.get(wireNode);
            if (from != null) {
                int port = NodeLook.index(ports(from, wireFromOutput), wirePort);
                int px = view.screenX(from.x()) + NodeLayout.portX(wireFromOutput, width(from));
                int py = view.screenY(from.y()) + NodeLayout.portY(Math.max(0, port));
                int ex = view.screenX((int) Math.round(wireX));
                int ey = view.screenY((int) Math.round(wireY));
                int count = wireFromOutput
                        ? RightAngleWire.route(px, py, ex, ey, STUB, route)
                        : RightAngleWire.route(ex, ey, px, py, STUB, route);
                RightAngleWire.draw(graphics, route, count, NodeArt.thickness(wireType), NodeArt.portColour(wireType));
            }
        }
        NodeType dragged = paletteType;
        if (drag == Drag.PALETTE && dragged != null && view.contains(ux, uy)) {
            int x = (int) Math.floor(ux) - width(dragged) / 2;
            int y = (int) Math.floor(uy) - NodeLayout.HEADER / 2;
            graphics.outline(x, y, width(dragged), paletteTypeHeight,
                    NodeArt.categoryColour(NodeLook.category(dragged)));
        }
        graphics.disableScissor();
    }

    private List<LogicPort> ports(LogicNode<K> node, boolean output) {
        List<LogicPort> ports = (output ? outPorts : inPorts).get(node.id());
        return ports == null ? List.of() : ports;
    }

    private void drawWire(GuiGraphicsExtractor graphics, int i) {
        Wire wire = wires[i];
        LogicNode<K> from = byId.get(wire.from());
        LogicNode<K> to = byId.get(wire.to());
        if (from == null || to == null || wireOut[i] < 0 || wireIn[i] < 0) {
            return;
        }
        int count = route(from, wireOut[i], to, wireIn[i]);
        LogicPortType type = wireTypes[i];
        int colour = wireLit[i] ? 0xFFFFC070 : NodeArt.portColour(type);
        if (wire.equals(selectedWire)) {
            RightAngleWire.draw(graphics, route, count, NodeArt.thickness(type) + 2, SELECTED);
        }
        RightAngleWire.draw(graphics, route, count, NodeArt.thickness(type), colour);
        String label = wireLabels[i];
        if (label != null) {
            RightAngleWire.labelPoint(route, count, labelAt);
            int width = font.width(label);
            int x = labelAt[0] - width / 2;
            int y = labelAt[1] - 4;
            graphics.fill(x - 1, y - 1, x + width + 1, y + 8, LIVE_BACK);
            TextScale.text(graphics, font, label, x, y, 0xFFFFFFFF, false);
        }
    }

    /** Routes the wire from {@code from}'s output {@code out} to {@code to}'s input {@code in} into {@link #route}. */
    private int route(LogicNode<K> from, int out, LogicNode<K> to, int in) {
        return RightAngleWire.route(view.screenX(from.x()) + width(from) + 3,
                view.screenY(from.y()) + NodeLayout.portY(out), view.screenX(to.x()) - 3,
                view.screenY(to.y()) + NodeLayout.portY(in), STUB, route);
    }

    private void drawNode(GuiGraphicsExtractor graphics, LogicNode<K> node, boolean hovered, double cx, double cy,
            boolean overCanvas) {
        int x = view.screenX(node.x());
        int y = view.screenY(node.y());
        int height = height(node);
        int width = width(node);
        if (x > view.viewX() + view.viewWidth() + 8 || y > view.viewY() + view.viewHeight() + 8
                || x + width < view.viewX() - 8 || y + height < view.viewY() - 8) {
            return;
        }
        List<EditorNote> nodeNotes = notesByNode.get(node.id());
        boolean error = false;
        boolean warning = false;
        if (nodeNotes != null) {
            for (EditorNote note : nodeNotes) {
                error |= note.error();
                warning |= !note.error();
            }
        }
        boolean why = inWhy(node.id());
        int edge = node.id() == selected
                ? SELECTED
                : error ? StatusPalette.bad() : why ? WHY_MARK : warning ? StatusPalette.warn() : 0;
        if (edge != 0) {
            graphics.fill(x - 2, y - 2, x + width + 2, y + height + 2, edge);
        }
        String shownTitle = nodeTitles.getOrDefault(node.id(), "");
        String summary = summaries.get(node.id());
        NodeArt.body(graphics, font, x, y, width, height, NodeLook.category(node.type()), shownTitle, summary,
                liveLines.get(node.id()), liveColours.get(node.id()));
        Object2LongOpenHashMap<String> nodeValues = live ? liveValues.get(node.id()) : null;
        NodeArt.stepRows(graphics, font, x, y, width, node,
                nodeValues == null ? 0 : nodeValues.getOrDefault(Sequences.STEP, 0L));
        double ry = cy - node.y();
        boolean overBody = hovered && cx - node.x() >= 3 && cx - node.x() < width - 3;
        String fullSummary = fullSummaries.get(node.id());
        if (overBody && ry >= NodeLayout.SUMMARY_TOP - 1 && ry < NodeLayout.SUMMARY_TOP + 9 && fullSummary != null
                && !fullSummary.equals(summary)) {
            tooltip = List.of(Component.literal(fullSummary));
        }
        List<Component> liveTip = liveTips.get(node.id());
        if (overBody && liveTip != null && ry >= NodeLayout.LIVE_TOP - 1 && ry < NodeLayout.LIVE_TOP + 9) {
            tooltip = liveTip;
        }
        String fullTitle = title(node.type());
        if (hovered && !fullTitle.equals(shownTitle) && NodeLayout.onHeader(width, cx - node.x(), ry)) {
            tooltip = List.of(Component.literal(fullTitle));
        }
        if (host.pinned(node.id())) {
            // Pinned to the host's overview: a small mark at the title's right end, left of a note badge.
            int px = x + width - (error || warning ? 15 : 8);
            graphics.fill(px + 1, y + 3, px + 5, y + 7, PIN_MARK);
            graphics.fill(px + 2, y + 7, px + 4, y + NodeLayout.HEADER - 1, PIN_MARK);
            if (hovered && cx - node.x() >= px - x && cx - node.x() < px - x + 6 && cy - node.y() < NodeLayout.HEADER) {
                tooltip = List.of(Component.translatable(EditorLang.PINNED_MARK));
            }
        }
        if (error || warning) {
            int bx = x + width - 8;
            graphics.fill(bx, y + 2, bx + 6, y + NodeLayout.HEADER - 1,
                    error ? StatusPalette.bad() : StatusPalette.warn());
            if (error) {
                // A cross for an error, an exclamation mark for a warning, so the badge reads without colour.
                graphics.fill(bx + 1, y + 3, bx + 2, y + 4, 0xFF000000);
                graphics.fill(bx + 4, y + 3, bx + 5, y + 4, 0xFF000000);
                graphics.fill(bx + 2, y + 4, bx + 4, y + 6, 0xFF000000);
                graphics.fill(bx + 1, y + 6, bx + 2, y + 7, 0xFF000000);
                graphics.fill(bx + 4, y + 6, bx + 5, y + 7, 0xFF000000);
            } else {
                graphics.fill(bx + 2, y + 3, bx + 4, y + 6, 0xFF000000);
                graphics.fill(bx + 2, y + 7, bx + 4, y + 8, 0xFF000000);
            }
        }
        if (hovered && nodeNotes != null && NodeLayout.onHeader(width, cx - node.x(), cy - node.y())) {
            List<Component> lines = new ArrayList<>();
            if (!fullTitle.equals(shownTitle)) {
                lines.add(Component.literal(fullTitle));
            }
            for (EditorNote note : nodeNotes) {
                lines.add(Component.literal(noteMark(note)).append(noteText(note))
                        .withColor(note.error() ? StatusPalette.bad() : StatusPalette.warn()));
            }
            tooltip = lines;
        }
        List<LogicPort> inputs = ports(node, false);
        List<LogicPort> outputs = ports(node, true);
        int hit = overCanvas
                ? NodeLayout.portAt(inputs.size(), outputs.size(), width, cx - node.x(), cy - node.y())
                : NodeLayout.MISS;
        for (int i = 0; i < inputs.size(); i++) {
            LogicPort port = inputs.get(i);
            boolean bad = portError(nodeNotes, port.name());
            NodeArt.port(graphics, port.type(), x, y + NodeLayout.portY(i), bad);
            if (hit != NodeLayout.MISS && !NodeLayout.hitOutput(hit) && NodeLayout.hitIndex(hit) == i) {
                tooltip = portTooltip(node, port, false);
            }
        }
        for (int i = 0; i < outputs.size(); i++) {
            LogicPort port = outputs.get(i);
            NodeArt.port(graphics, port.type(), x + width, y + NodeLayout.portY(i), false);
            if (hit != NodeLayout.MISS && NodeLayout.hitOutput(hit) && NodeLayout.hitIndex(hit) == i) {
                tooltip = portTooltip(node, port, true);
            }
        }
    }

    private static boolean portError(@Nullable List<EditorNote> notes, String port) {
        if (notes == null) {
            return false;
        }
        for (EditorNote note : notes) {
            if (note.error() && note.port().equals(port)) {
                return true;
            }
        }
        return false;
    }

    private boolean inWhy(int id) {
        if (!live) {
            return false;
        }
        for (int node : whyNodes) {
            if (node == id) {
                return true;
            }
        }
        return false;
    }

    private List<Component> portTooltip(LogicNode<K> node, LogicPort port, boolean output) {
        List<Component> lines = new ArrayList<>(2);
        lines.add(Component
                .translatable(EditorLang.PORT, Component.translatable(port.nameKey()),
                        Component.translatable(NodeLook.portType(port.type()).nameKey()))
                .withColor(NodeArt.portColour(port.type())));
        Object2LongOpenHashMap<String> values = liveValues.get(node.id());
        if (output && values != null && live && values.containsKey(port.name())) {
            long value = values.getLong(port.name());
            lines.add(switch (port.type()) {
                case NUMBER -> Component.literal(InfoFormat.number(value));
                case YES_NO -> Component.translatable(value != 0 ? EditorLang.VALUE_YES : EditorLang.VALUE_NO);
                case EVENT ->
                    Component.translatable(runs > 0 && value == runs ? EditorLang.FIRED : EditorLang.NOT_FIRED);
                default -> Component.empty();
            });
        }
        return lines;
    }

    /** Draws the why line under the canvas (or a flashed message, or the help line) and its open panel. */
    public void drawWhy(GuiGraphicsExtractor graphics, int mx, int my) {
        int left = view.viewX() - 1;
        int top = view.viewY() + view.viewHeight() + 2;
        int width = view.viewWidth() + 2;
        graphics.fill(left, top, left + width, top + WHY_HEIGHT, AccentFrame.outline());
        graphics.fill(left + 1, top + 1, left + width - 1, top + WHY_HEIGHT - 1, AccentFrame.slot());
        Component text;
        int colour;
        boolean reasons = false;
        Component shown = flash;
        if (shown != null && Util.getMillis() < flashUntil) {
            text = shown;
            colour = flashColour;
        } else if (whyLine != null) {
            text = whyLine;
            colour = whyLines.isEmpty() ? StatusPalette.good() : WHY_MARK;
            reasons = !whyLines.isEmpty();
        } else {
            text = Component.translatable(EditorLang.HELP);
            colour = AccentFrame.label();
        }
        String full = text.getString();
        TextScale.text(graphics, font, TextFit.fit(full, width - 6, font::width), left + 3, top + 2, colour, false);
        if (whyOpen && !whyLines.isEmpty()) {
            drawWhyPanel(graphics, left, top, width, mx, my);
        }
        if (mx >= left && my >= top && mx < left + width && my < top + WHY_HEIGHT) {
            // The why line's tooltip lists every reason in full; any other line shortened here shows whole.
            if (reasons) {
                tooltip = whyLines;
            } else if (TextFit.cut(full, width - 6, font::width)) {
                tooltip = List.of(text);
            }
        }
    }

    /** The why panel's rows, newest step first as the host sent them, over the canvas bottom. */
    private void drawWhyPanel(GuiGraphicsExtractor graphics, int left, int whyTop, int width, int mx, int my) {
        int rows = Math.min(whyLines.size(), WHY_ROWS);
        int height = rows * ROW + 2;
        int top = whyTop - height - 2;
        graphics.fill(left, top, left + width, top + height, AccentFrame.outline());
        graphics.fill(left + 1, top + 1, left + width - 1, top + height - 1, AccentFrame.slot());
        for (int i = 0; i < rows; i++) {
            int y = top + 1 + i * ROW;
            boolean hovered = mx >= left && mx < left + width && my >= y && my < y + ROW;
            if (hovered) {
                graphics.fill(left + 1, y, left + width - 1, y + ROW, AccentFrame.accentDim());
            }
            String text = whyLines.get(i).getString();
            TextScale.text(graphics, font, TextFit.fit(text, width - 8, font::width), left + 4, y + (ROW - 8) / 2 + 1,
                    hovered ? AccentFrame.text() : WHY_MARK, false);
        }
    }

    // ---- hit tests

    /** The topmost node at canvas point ({@code cx}, {@code cy}), or -1. */
    private int nodeAt(double cx, double cy) {
        EditorGraph<K> current = graph;
        if (current == null) {
            return -1;
        }
        List<LogicNode<K>> nodes = current.nodes();
        for (int i = nodes.size() - 1; i >= 0; i--) {
            LogicNode<K> node = nodes.get(i);
            int inputs = ports(node, false).size();
            int outputs = ports(node, true).size();
            double x = cx - node.x();
            double y = cy - node.y();
            int width = width(node);
            if (NodeLayout.portAt(inputs, outputs, width, x, y) != NodeLayout.MISS
                    || NodeLayout.inside(inputs, outputs, LiveLine.has(node.type()), width, x, y)) {
                return node.id();
            }
        }
        return -1;
    }

    /** The wire near screen point ({@code ux}, {@code uy}), or null. */
    private @Nullable Wire wireAt(double ux, double uy) {
        for (int i = wires.length - 1; i >= 0; i--) {
            LogicNode<K> from = byId.get(wires[i].from());
            LogicNode<K> to = byId.get(wires[i].to());
            if (from == null || to == null || wireOut[i] < 0 || wireIn[i] < 0) {
                continue;
            }
            int count = route(from, wireOut[i], to, wireIn[i]);
            if (RightAngleWire.near(route, count, ux, uy, 2)) {
                return wires[i];
            }
        }
        return null;
    }

    // ---- input

    /** A click while the why line or panel is there: toggles the panel, or selects the node of the row clicked. */
    public boolean clickWhy(double x, double y) {
        int left = view.viewX() - 1;
        int whyTop = view.viewY() + view.viewHeight() + 2;
        int width = view.viewWidth() + 2;
        if (whyLines.isEmpty()) {
            whyOpen = false;
            return false;
        }
        if (x >= left && x < left + width && y >= whyTop && y < whyTop + WHY_HEIGHT) {
            whyOpen = !whyOpen;
            return true;
        }
        if (!whyOpen) {
            return false;
        }
        whyOpen = false;
        int rows = Math.min(whyLines.size(), WHY_ROWS);
        int top = whyTop - (rows * ROW + 2) - 2;
        if (x >= left && x < left + width && y >= top && y < whyTop) {
            int row = Math.clamp((int) (y - top - 1) / ROW, 0, rows - 1);
            int[] steps = live ? whyNodes : new int[0];
            if (graph != null && row < steps.length) {
                LogicNode<K> node = byId.get(steps[row]);
                if (node != null) {
                    select(node.id());
                    view.centreOn(node.x() + width(node) / 2, node.y() + height(node) / 2);
                }
            }
        }
        return true;
    }

    /**
     * A mouse press with {@code button} at ({@code ux}, {@code uy}) on the palette or the canvas; false when it was on
     * neither. The host handles its own widgets and panel first.
     */
    public boolean mouseClicked(int button, double ux, double uy) {
        EditorGraph<K> current = graph;
        if (current == null) {
            return false;
        }
        pressX = ux;
        pressY = uy;
        if (button == 0 && paletteHeading(ux, uy)) {
            // The heading switches between the common node types and all of them.
            paletteAll = !paletteAll;
            LogicEditorPrefs.setPaletteAll(paletteAll);
            rows = Palette.rows(paletteAll);
            palette.setContentHeight(rows.size() * ROW);
            if (drag == Drag.WIRE || pending) {
                filterPalette();
            }
            return true;
        }
        if (palette.bodyContains(ux, uy)) {
            int row = (int) Math.floor(palette.contentY(uy) / ROW);
            if (button == 0 && host.editable() && row >= 0 && row < rows.size()) {
                Optional<NodeType> type = rows.get(row).type();
                boolean filtering = pending;
                if (type.isPresent() && (!filtering || accepts[row])) {
                    paletteType = type.get();
                    paletteTypeHeight = NodeLayout.height(NodeLook.inputs(type.get(), NodeSettings.empty()).size(),
                            NodeLook.outputs(type.get(), NodeSettings.empty()).size(), LiveLine.has(type.get()));
                    drag = Drag.PALETTE;
                }
            }
            return true;
        }
        if (!view.contains(ux, uy)) {
            return false;
        }
        double cx = view.canvasX(ux);
        double cy = view.canvasY(uy);
        if (button != 0) {
            drag = Drag.PAN;
            return true;
        }
        pending = false;
        List<LogicNode<K>> nodes = current.nodes();
        for (int i = nodes.size() - 1; i >= 0; i--) {
            LogicNode<K> node = nodes.get(i);
            List<LogicPort> inputs = ports(node, false);
            List<LogicPort> outputs = ports(node, true);
            int hit = NodeLayout.portAt(inputs.size(), outputs.size(), width(node), cx - node.x(), cy - node.y());
            if (hit != NodeLayout.MISS) {
                if (host.editable()) {
                    startWire(current, node, hit, inputs, outputs, cx, cy);
                }
                return true;
            }
        }
        int id = nodeAt(cx, cy);
        if (id >= 0) {
            LogicNode<K> node = byId.get(id);
            select(id);
            current.raise(id);
            if (node != null && host.editable()) {
                drag = Drag.NODE;
                dragNode = id;
                grabX = cx - node.x();
                grabY = cy - node.y();
                dragBefore = current.snapshot();
            }
            return true;
        }
        Wire wire = wireAt(ux, uy);
        if (wire != null) {
            select(-1);
            selectedWire = wire;
            return true;
        }
        select(-1);
        selectedWire = null;
        drag = Drag.PAN;
        return true;
    }

    private void startWire(EditorGraph<K> current, LogicNode<K> node, int hit, List<LogicPort> inputs,
            List<LogicPort> outputs, double cx, double cy) {
        boolean output = NodeLayout.hitOutput(hit);
        LogicPort port = output ? outputs.get(NodeLayout.hitIndex(hit)) : inputs.get(NodeLayout.hitIndex(hit));
        Wire existing = output ? null : current.wireInto(node.id(), port.name());
        if (existing != null) {
            // Picking up a wire by its end: it comes off the input and follows the mouse from its source.
            host.change(g -> g.remove(existing));
            wireNode = existing.from();
            wirePort = existing.output();
            wireFromOutput = true;
        } else {
            wireNode = node.id();
            wirePort = port.name();
            wireFromOutput = output;
        }
        wireType = port.type();
        wireX = cx;
        wireY = cy;
        drag = Drag.WIRE;
        filterPalette();
    }

    /** Whether a drag the canvas started is under way. */
    public boolean dragging() {
        return drag != Drag.NONE;
    }

    /** Continues the drag with the mouse at ({@code ux}, {@code uy}), moved by ({@code dx}, {@code dy}) units. */
    public void mouseDragged(double ux, double uy, double dx, double dy) {
        switch (drag) {
            case PAN -> view.drag(dx, dy);
            case NODE -> moveDragged(ux, uy);
            case WIRE -> {
                wireX = view.canvasX(ux);
                wireY = view.canvasY(uy);
            }
            default -> {
            }
        }
    }

    /** Moves the dragged node under the mouse, snapped; the first move of a drag is one undo step. */
    private void moveDragged(double ux, double uy) {
        EditorGraph<K> current = graph;
        if (current == null) {
            return;
        }
        int x = NodeLayout.snap((int) Math.round(view.canvasX(ux) - grabX));
        int y = NodeLayout.snap((int) Math.round(view.canvasY(uy) - grabY));
        LogicGraph<K> before = dragBefore;
        if (!current.move(dragNode, x, y)) {
            return;
        }
        if (before != null) {
            dragBefore = null;
            host.moved(before);
        }
        LogicNode<K> moved = current.node(dragNode);
        if (moved != null) {
            byId.put(dragNode, moved);
        }
    }

    /** Ends a drag at ({@code ux}, {@code uy}); whether one was under way. */
    public boolean mouseReleased(double ux, double uy) {
        Drag ended = drag;
        drag = Drag.NONE;
        switch (ended) {
            case NODE -> {
                dragBefore = null;
                updateBounds();
            }
            case WIRE -> dropWire(ux, uy);
            case PALETTE -> dropPalette(ux, uy);
            default -> {
            }
        }
        return ended != Drag.NONE;
    }

    private void dropWire(double ux, double uy) {
        EditorGraph<K> current = graph;
        if (current == null) {
            return;
        }
        if (!view.contains(ux, uy)) {
            if (palette.contains(ux, uy)) {
                pending = true;
            }
            return;
        }
        double cx = view.canvasX(ux);
        double cy = view.canvasY(uy);
        List<LogicNode<K>> nodes = current.nodes();
        for (int i = nodes.size() - 1; i >= 0; i--) {
            LogicNode<K> node = nodes.get(i);
            List<LogicPort> inputs = ports(node, false);
            List<LogicPort> outputs = ports(node, true);
            int hit = NodeLayout.portAt(inputs.size(), outputs.size(), width(node), cx - node.x(), cy - node.y());
            if (hit == NodeLayout.MISS) {
                continue;
            }
            boolean output = NodeLayout.hitOutput(hit);
            LogicPort port = output ? outputs.get(NodeLayout.hitIndex(hit)) : inputs.get(NodeLayout.hitIndex(hit));
            if (output != wireFromOutput) {
                connect(current, node.id(), port);
            }
            // An output onto an output (or a click on a port without a drag) makes nothing.
            return;
        }
        int target = nodeAt(cx, cy);
        LogicNode<K> onto = target < 0 ? null : byId.get(target);
        if (onto == null) {
            // Dropped on empty space: the palette offers the nodes that take the wire, to place here.
            pending = true;
            wireX = cx;
            wireY = cy;
            return;
        }
        // Dropped on a node's body: join its first port that takes the wire.
        for (LogicPort port : ports(onto, !wireFromOutput)) {
            if (port.type() == wireType) {
                connect(current, onto.id(), port);
                return;
            }
        }
        flash(Component.literal(title(onto.type()) + " ")
                .append(Component.translatable(wireFromOutput ? EditorLang.TAKES_NO : EditorLang.GIVES_NO,
                        Component.translatable(NodeLook.portType(wireType).nameKey()))),
                StatusPalette.bad());
    }

    private void connect(EditorGraph<K> current, int node, LogicPort port) {
        int from = wireFromOutput ? wireNode : node;
        String output = wireFromOutput ? wirePort : port.name();
        int to = wireFromOutput ? node : wireNode;
        String input = wireFromOutput ? port.name() : wirePort;
        EditorGraph.Connect[] result = {EditorGraph.Connect.MISSING};
        host.change(g -> {
            result[0] = g.connect(from, output, to, input);
            return result[0].made();
        });
        if (result[0] == EditorGraph.Connect.WRONG_TYPE) {
            LogicNode<K> target = current.node(to);
            PortType fallback = NodeLook.portType(port.type());
            PortType type = target == null
                    ? fallback
                    : EditorGraph.input(target, input).map(Port::type).orElse(fallback);
            flash(Component.translatable(type.wrongTypeKey()), StatusPalette.bad());
        } else if (result[0] == EditorGraph.Connect.SAME_NODE) {
            flash(Component.translatable(EditorLang.SAME_NODE), StatusPalette.bad());
        }
    }

    private void dropPalette(double ux, double uy) {
        NodeType type = paletteType;
        paletteType = null;
        EditorGraph<K> current = graph;
        if (type == null || current == null) {
            return;
        }
        boolean click = Math.abs(ux - pressX) < 3 && Math.abs(uy - pressY) < 3;
        int x;
        int y;
        if (view.contains(ux, uy) && !click) {
            x = (int) Math.round(view.canvasX(ux)) - width(type) / 2;
            y = (int) Math.round(view.canvasY(uy)) - NodeLayout.HEADER / 2;
        } else if (click && pending) {
            x = (int) Math.round(wireX) - (wireFromOutput ? 0 : width(type));
            y = (int) Math.round(wireY) - NodeLayout.PORT_TOP;
        } else if (click) {
            x = view.scrollX() + view.viewWidth() / 2 - width(type) / 2;
            y = view.scrollY() + view.viewHeight() / 3;
        } else {
            return;
        }
        addNode(current, type, NodeLayout.snap(x), NodeLayout.snap(y));
    }

    private void addNode(EditorGraph<K> current, NodeType type, int x, int y) {
        int maxNodes = host.maxNodes();
        if (current.size() >= maxNodes) {
            flash(Component.translatable(EditorLang.FULL, maxNodes), StatusPalette.bad());
            return;
        }
        boolean joining = pending;
        pending = false;
        PortType joinType = NodeLook.portType(wireType);
        Optional<String> port = joining ? Palette.joinPort(type, joinType, wireFromOutput) : Optional.empty();
        NodeSettings<K> settings = port.isPresent() && !wireFromOutput
                ? Palette.settingsFor(type, joinType, NodeSettings.empty())
                : NodeSettings.empty();
        int[] added = {-1};
        host.change(g -> {
            added[0] = g.add(type, x, y, settings);
            if (port.isPresent()) {
                if (wireFromOutput) {
                    g.connect(wireNode, wirePort, added[0], port.get());
                } else {
                    g.connect(added[0], port.get(), wireNode, wirePort);
                }
            }
            return true;
        });
        if (added[0] >= 0) {
            select(added[0]);
        }
    }

    /** Scrolls the palette when the mouse is over it. */
    public boolean scrollPalette(double ux, double uy, double scrollY) {
        return palette.mouseScrolled(ux, uy, scrollY, ROW * 2);
    }

    /** Pans the canvas when the mouse is over it. */
    public boolean scrollView(double ux, double uy, double scrollX, double scrollY) {
        if (view.contains(ux, uy)) {
            view.drag(scrollX * GRID, scrollY * GRID);
            return true;
        }
        return false;
    }

    /** Drops a wire that waits for a palette pick; false when none waited. */
    public boolean cancelPending() {
        if (pending) {
            pending = false;
            return true;
        }
        return false;
    }
}
