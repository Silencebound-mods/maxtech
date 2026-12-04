package dev.silencebound.maxtech.lib.client.logic;

import com.mojang.blaze3d.platform.InputConstants;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.AccentFrame;
import dev.silencebound.maxtech.lib.api.client.gui.LayoutCheck;
import dev.silencebound.maxtech.lib.api.client.gui.Motion;
import dev.silencebound.maxtech.lib.api.client.gui.StatusPalette;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.api.logic.LogicPort;
import dev.silencebound.maxtech.lib.api.logic.LogicPortType;
import dev.silencebound.maxtech.lib.api.text.TextFit;
import dev.silencebound.maxtech.lib.client.gui.PanView;
import dev.silencebound.maxtech.lib.client.gui.RightAngleWire;
import dev.silencebound.maxtech.lib.client.gui.SidePanel;
import dev.silencebound.maxtech.lib.logic.CanvasLayout;
import dev.silencebound.maxtech.lib.logic.LogicCompiler;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NodeGroup;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Op;
import dev.silencebound.maxtech.lib.logic.Port;
import dev.silencebound.maxtech.lib.logic.PortType;
import dev.silencebound.maxtech.lib.logic.Sequences;
import dev.silencebound.maxtech.lib.logic.SubRule;
import dev.silencebound.maxtech.lib.logic.SubRules;
import dev.silencebound.maxtech.lib.logic.Wire;
import dev.silencebound.maxtech.lib.logic.editor.CanvasEdits;
import dev.silencebound.maxtech.lib.logic.editor.EditorGraph;
import dev.silencebound.maxtech.lib.logic.editor.EditorLang;
import dev.silencebound.maxtech.lib.logic.editor.EditorNote;
import dev.silencebound.maxtech.lib.logic.editor.LiveLine;
import dev.silencebound.maxtech.lib.logic.editor.NodeArrange;
import dev.silencebound.maxtech.lib.logic.editor.NodeLayout;
import dev.silencebound.maxtech.lib.logic.editor.Palette;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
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

        /**
         * The player picked run {@code run} in the replay strip to look at (canvas batch 3), or -1 for the rule as it
         * is now. The host fetches the run and shows it with {@link NodeCanvas#replay}.
         */
        default void pickRun(long run) {
        }
    }

    private enum Drag {
        NONE, PAN, NODE, WIRE, PALETTE, MAP, BOX, SCRUB, NOTE, POINT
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
    /** The room a group's frame leaves around its nodes, and the height of its title bar. */
    private static final int GROUP_PAD = 6;
    private static final int GROUP_BAR = Accent.ROW;
    private static final int GLIDE_MILLIS = Motion.SLIDE_MS;
    // Sticky notes and reroute points (canvas batch 3).
    private static final int NOTE_WIDTH = 96;
    private static final int NOTE_PAD = 3;
    private static final int NOTE_LINE = 9;
    private static final int NOTE_BACK = 0xF03B3522;
    private static final int NOTE_EDGE = 0xFFE8C45A;
    private static final int NOTE_TEXT = 0xFFF2E8C9;
    /** Half the size of a reroute point's square, and how near a click must be to take it. */
    private static final int POINT_HALF = 2;
    private static final int[] NO_POINTS = new int[0];

    // Colours: Accent Frame for the frame, the concept page's port colours for wires and ports.
    /** The canvas's background. */
    public static final int CANVAS = 0xFF101316;
    private static final int GRID_COLOUR = 0xFF191D21;
    /** The edge of the selected node or wire. */
    public static final int SELECTED = 0xFFFFFF55;
    /** The colour of the why line and of nodes on it. */
    public static final int WHY_MARK = 0xFFFF9F40;
    /** The edge of a node the replayed run evaluated, and of the picked run's cell. */
    public static final int RAN_MARK = 0xFF4FD0FF;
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
    private boolean[] accepts = new boolean[Palette.rows(true).size()];
    /** Sub-rule rows' names fitted to the palette, by sub-rule id. */
    private final Map<Long, String> subRuleTitles = new HashMap<>();
    /** The sub-rule a palette drag places; 0 for a plain node type. */
    private long paletteSubRule;
    /** The sub-rule being renamed from the breadcrumb; 0 for none. */
    private long renamingRule;
    /** The breadcrumb as last laid out ({@link #layoutCrumbs}), and whether it must be laid out again. */
    private List<String> crumbLabels = List.of();
    private LayoutCheck.Box[] crumbBoxes = new LayoutCheck.Box[0];
    private boolean crumbsDirty = true;
    private int crumbViewX;
    private int crumbViewY;
    private int crumbViewWidth;
    private final List<Component> reasons = new ArrayList<>(accepts.length);
    private boolean centred;
    private final QuickAddMenu quick = new QuickAddMenu();
    /** The bounds of the nodes in canvas units, as last refreshed (empty graph: the view's). */
    private int boundsMinX;
    private int boundsMinY;
    private int boundsMaxX;
    private int boundsMaxY;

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
    /** Per wire, its reroute points as {@code x, y} pairs. */
    private int[][] wirePoints = new int[0][];

    // Sticky notes: the selected one, the one being typed into and its text so far, each note's wrapped lines.
    private int selectedNote = -1;
    private int editingNote = -1;
    private String noteBuffer = "";
    /**
     * The graph before the note being typed into was added, while it is new: adding it and its first text are then one
     * undo step, and a new note left empty leaves no step at all.
     */
    private @Nullable LogicGraph<K> noteAddedFrom;
    private final Int2ObjectOpenHashMap<List<String>> noteLines = new Int2ObjectOpenHashMap<>();
    private int dragNote = -1;
    // The reroute point being dragged: its wire and index.
    private @Nullable Wire pointWire;
    private int pointIndex = -1;

    // Live values from the host.
    private boolean live;
    private long runs;
    private final Int2ObjectOpenHashMap<Object2LongOpenHashMap<String>> liveValues = new Int2ObjectOpenHashMap<>();
    private int[] whyNodes = new int[0];
    private @Nullable Component whyLine;
    /** Whether the why panel over the canvas's bottom lists every step; a row selects its node. */
    private boolean whyOpen;
    private List<Component> whyLines = List.of();

    // Debugging (canvas batch 3): the runs the server keeps for replay, and the one shown.
    private long[] debugRuns = new long[0];
    private boolean debugPaused;
    /** The run shown from the replay strip, or -1 for the rule as it is now. */
    private long replaying = -1;
    private final IntOpenHashSet ranNodes = new IntOpenHashSet();

    // Selection and dragging.
    /** The single selected node, or -1 (none, or several: see {@link #selection}). */
    private int selected = -1;
    private final IntOpenHashSet selection = new IntOpenHashSet();
    private int selectedGroup = -1;
    /** The group whose title is being typed, or -1; the buffer is what is typed so far. */
    private int renaming = -1;
    private String renameBuffer = "";
    private Set<Integer> dragIds = Set.of();
    private double boxX0;
    private double boxY0;
    private double boxX1;
    private double boxY1;
    private boolean boxAdditive;
    /** Node ids hidden inside a collapsed group, with the group's id. */
    private final Int2IntOpenHashMap collapsedOf = new Int2IntOpenHashMap();
    /** Where nodes were before the last arrange, as offsets that shrink to zero while they glide. */
    private final Glide glide = new Glide(GLIDE_MILLIS);
    /** The untitled-group name, read once (the language does not change while a canvas is open). */
    private @Nullable String defaultGroupTitle;
    private final int[] rect = new int[4];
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
    private double zoomRest;

    private @Nullable Component flash;
    private int flashColour = StatusPalette.bad();
    private long flashUntil;
    private final int[] route = new int[RightAngleWire.MAX_POINTS * 2 * (CanvasLayout.MAX_POINTS + 1)];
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

    /** The full title of {@code node}: a sub-rule node shows its sub-rule's name. */
    public String nodeTitle(LogicNode<?> node) {
        if (node.type().op() == Op.SUBRULE) {
            String name = node.settings().text(SubRules.NAME).orElse("");
            if (!name.isEmpty()) {
                return name;
            }
        }
        return title(node.type());
    }

    /** The palette's rows now: the node types, then the sub-rule rows (canvas batch 2). */
    private void rebuildRows() {
        List<Palette.Row> next = new ArrayList<>(Palette.rows(paletteAll));
        EditorGraph<K> current = graph;
        subRuleTitles.clear();
        if (current != null) {
            List<Palette.Row> extra = Palette.subRuleRows(!current.path().isEmpty(), current.subRules(),
                    current.path());
            for (Palette.Row row : extra) {
                if (row.subRule() != 0) {
                    subRuleTitles.put(row.subRule(),
                            TextFit.fit(row.name(), palette.bodyWidth() - PALETTE_TEXT - 1, font::width));
                }
            }
            next.addAll(extra);
        }
        rows = next;
        if (accepts.length < rows.size()) {
            accepts = new boolean[rows.size()];
        }
        palette.setContentHeight(rows.size() * ROW);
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

    /** Selects node {@code id} alone (-1 for none); the host hears of a change. */
    public void select(int id) {
        selection.clear();
        if (id >= 0) {
            selection.add(id);
        }
        selectedGroup = -1;
        updatePrimary();
    }

    /** How many nodes are selected. */
    public int selectionSize() {
        return selection.size();
    }

    private void updatePrimary() {
        int next = selection.size() == 1 ? selection.iterator().nextInt() : -1;
        if (next != selected) {
            selected = next;
            selectedWire = null;
            host.selected(next);
        }
    }

    /** Deletes the selected wire, group frame (its nodes stay) or nodes. */
    public void deleteSelection() {
        Wire wire = selectedWire;
        if (selectedNote >= 0) {
            int id = selectedNote;
            host.change(g -> g.removeNote(id));
            selectedNote = -1;
        } else if (wire != null) {
            host.change(g -> g.remove(wire));
            selectedWire = null;
        } else if (selectedGroup >= 0) {
            int id = selectedGroup;
            host.change(g -> g.removeGroup(id));
            selectedGroup = -1;
        } else if (!selection.isEmpty()) {
            int[] ids = selection.toIntArray();
            if (host.change(g -> {
                boolean any = false;
                for (int id : ids) {
                    any |= g.remove(id);
                }
                return any;
            })) {
                selection.clear();
                updatePrimary();
            }
        }
    }

    /** Rebuilds every cache from the graph: nodes by id, notes, summaries, ports, wires and the canvas bounds. */
    public void refresh() {
        EditorGraph<K> current = graph;
        crumbsDirty = true;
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
            String title = nodeTitle(node);
            int width = NodeLayout.width(font.width(title),
                    Math.max(font.width(summary), NodeArt.liveSampleWidth(font, node)));
            widths.put(node.id(), width);
            nodeTitles.put(node.id(), NodeLayout.fitTitle(title, width, font::width));
            summaries.put(node.id(), NodeLayout.fitLine(summary, width, font::width));
            fullSummaries.put(node.id(), summary);
        }
        collapsedOf.clear();
        for (NodeGroup group : current.groups()) {
            if (group.collapsed()) {
                for (int member : group.members()) {
                    collapsedOf.put(member, group.id());
                }
            }
        }
        selection.removeIf(id -> !byId.containsKey(id) || collapsedOf.containsKey(id));
        if (selectedGroup >= 0 && current.group(selectedGroup) == null) {
            selectedGroup = -1;
        }
        selected = selection.size() == 1 ? selection.iterator().nextInt() : -1;
        if (renaming >= 0 && current.group(renaming) == null) {
            renaming = -1;
        }
        LogicGraph<K> snapshot = current.snapshot();
        if (current.path().isEmpty()) {
            notes = EditorNote.of(LogicCompiler.compile(snapshot, host.maxNodes()), host.labels());
        } else {
            // Inside a sub-rule: its own problems, on its own nodes.
            LogicGraph<K> level = new LogicGraph<>(current.nodes(), current.wires(), current.groups());
            notes = EditorNote.of(SubRules.bodyErrors(level, snapshot.subRules(), host.maxNodes()), level,
                    host.labels());
        }
        rebuildRows();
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
        refreshPoints(current);
        noteLines.clear();
        for (CanvasLayout.Note note : current.stickyNotes()) {
            noteLines.put(note.id(), wrapNote(note.text()));
        }
        if (selectedNote >= 0 && current.stickyNote(selectedNote) == null) {
            selectedNote = -1;
        }
        if (editingNote >= 0 && current.stickyNote(editingNote) == null) {
            editingNote = -1;
            noteAddedFrom = null;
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
        boundsMinX = 0;
        boundsMinY = 0;
        boundsMaxX = view.visibleWidth();
        boundsMaxY = view.visibleHeight();
        if (current != null && current.size() > 0) {
            boundsMinX = Integer.MAX_VALUE;
            boundsMinY = Integer.MAX_VALUE;
            boundsMaxX = Integer.MIN_VALUE;
            boundsMaxY = Integer.MIN_VALUE;
            for (LogicNode<K> node : current.nodes()) {
                boundsMinX = Math.min(boundsMinX, node.x());
                boundsMinY = Math.min(boundsMinY, node.y());
                boundsMaxX = Math.max(boundsMaxX, node.x() + width(node));
                boundsMaxY = Math.max(boundsMaxY, node.y() + height(node));
            }
            for (CanvasLayout.Note note : current.stickyNotes()) {
                boundsMinX = Math.min(boundsMinX, note.x());
                boundsMinY = Math.min(boundsMinY, note.y());
                boundsMaxX = Math.max(boundsMaxX, note.x() + NOTE_WIDTH);
                boundsMaxY = Math.max(boundsMaxY, note.y() + noteHeight(note.id()));
            }
        }
        int padX = view.visibleWidth() / 2;
        int padY = view.visibleHeight() / 2;
        view.setContent(boundsMinX - padX, boundsMinY - padY, boundsMaxX + padX, boundsMaxY + padY, 24);
    }

    private void centreView() {
        EditorGraph<K> current = graph;
        if (current == null || current.size() == 0) {
            view.centreOn(view.visibleWidth() / 2, view.visibleHeight() / 2);
            return;
        }
        view.centreOn((boundsMinX + boundsMaxX) / 2, (boundsMinY + boundsMaxY) / 2);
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

    // ---- groups and glide

    private int gx(LogicNode<K> node) {
        return glide.x(node, Motion.now());
    }

    private int gy(LogicNode<K> node) {
        return glide.y(node, Motion.now());
    }

    /** Starts the glide of the nodes {@code before} (ids to old x, y) to where they are now. */
    private void startGlide(Int2ObjectOpenHashMap<int[]> before) {
        glide.start(before, byId, Motion.now(), Motion.level().transitions());
    }

    private String groupTitle(NodeGroup group) {
        if (!group.title().isEmpty()) {
            return group.title();
        }
        String fallback = defaultGroupTitle;
        if (fallback == null) {
            fallback = I18n.get(EditorLang.GROUP_DEFAULT);
            defaultGroupTitle = fallback;
        }
        return fallback;
    }

    /** The colour of palette slot {@code index} (wraps). */
    public static int groupColour(int index) {
        return switch (Math.floorMod(index, 6)) {
            case 0 -> AccentFrame.accent();
            case 1 -> Accent.AMBER;
            case 2 -> Accent.GREEN;
            case 3 -> Accent.RED;
            case 4 -> 0xFF9B7BE0;
            default -> Accent.GOLD;
        };
    }

    /**
     * Puts the frame of {@code group} (its title bar when collapsed) into {@link #rect} as x, y, width, height in
     * canvas units; false when none of its nodes is on the canvas.
     */
    private boolean groupRect(NodeGroup group) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (int id : group.members()) {
            LogicNode<K> node = byId.get(id);
            if (node != null) {
                minX = Math.min(minX, gx(node));
                minY = Math.min(minY, gy(node));
                maxX = Math.max(maxX, gx(node) + width(node));
                maxY = Math.max(maxY, gy(node) + height(node));
            }
        }
        if (minX == Integer.MAX_VALUE) {
            return false;
        }
        rect[0] = minX - GROUP_PAD;
        rect[1] = minY - GROUP_PAD - GROUP_BAR;
        rect[2] = maxX - minX + 2 * GROUP_PAD;
        rect[3] = maxY - minY + 2 * GROUP_PAD + GROUP_BAR;
        if (group.collapsed()) {
            rect[2] = Math.min(rect[2], Math.max(64, font.width(groupTitle(group)) + 2 * GROUP_BAR + 4));
            rect[3] = GROUP_BAR;
        }
        return true;
    }

    /** The group whose title bar is at canvas point ({@code cx}, {@code cy}), or -1. */
    private int groupBarAt(double cx, double cy) {
        EditorGraph<K> current = graph;
        if (current == null) {
            return -1;
        }
        List<NodeGroup> groups = current.groups();
        for (int i = groups.size() - 1; i >= 0; i--) {
            if (groupRect(groups.get(i)) && cx >= rect[0] && cx < rect[0] + rect[2] && cy >= rect[1]
                    && cy < rect[1] + GROUP_BAR) {
                return groups.get(i).id();
            }
        }
        return -1;
    }

    private void drawGroup(GuiGraphicsExtractor graphics, NodeGroup group, double cx, double cy) {
        if (!groupRect(group)) {
            return;
        }
        int x = rect[0];
        int y = rect[1];
        int w = rect[2];
        int h = rect[3];
        int colour = groupColour(group.colour());
        int rgb = colour & 0xFFFFFF;
        boolean selectedFrame = group.id() == selectedGroup;
        if (!group.collapsed()) {
            graphics.fill(x, y, x + w, y + h, 0x28000000 | rgb);
        }
        graphics.fill(x, y, x + w, y + GROUP_BAR, 0xA0000000 | rgb);
        graphics.outline(x, y, w, h, selectedFrame ? SELECTED : 0xFF000000 | rgb);
        // Chevron (collapse), title and the colour swatch.
        int mid = y + GROUP_BAR / 2;
        if (group.collapsed()) {
            graphics.fill(x + 4, mid - 3, x + 5, mid + 4, 0xFF000000);
            graphics.fill(x + 5, mid - 2, x + 6, mid + 3, 0xFF000000);
            graphics.fill(x + 6, mid - 1, x + 7, mid + 2, 0xFF000000);
        } else {
            graphics.fill(x + 3, mid - 2, x + 10, mid - 1, 0xFF000000);
            graphics.fill(x + 4, mid - 1, x + 9, mid, 0xFF000000);
            graphics.fill(x + 5, mid, x + 8, mid + 1, 0xFF000000);
            graphics.fill(x + 6, mid + 1, x + 7, mid + 2, 0xFF000000);
        }
        String title = group.id() == renaming ? renameBuffer : groupTitle(group);
        int room = w - 2 * GROUP_BAR + 2;
        String fitted = TextFit.fit(title, room, font::width);
        TextScale.text(graphics, font, fitted, x + GROUP_BAR, y + (GROUP_BAR - 8) / 2 + 1, 0xFFFFFFFF, false);
        if (group.id() == renaming && (!Motion.level().transitions() || Motion.now() / 500 % 2 == 0)) {
            int caret = x + GROUP_BAR + font.width(fitted);
            graphics.fill(caret, y + 2, caret + 1, y + GROUP_BAR - 2, 0xFFFFFFFF);
        }
        graphics.fill(x + w - 9, y + 3, x + w - 3, y + GROUP_BAR - 3, 0xFF000000 | rgb);
        graphics.outline(x + w - 9, y + 3, 6, GROUP_BAR - 6, 0xFF000000);
        if (cy >= y && cy < y + GROUP_BAR && cx >= x && cx < x + w) {
            tooltip = List.of(Component.literal(groupTitle(group)),
                    Component.translatable(EditorLang.GROUP_TIP).withStyle(ChatFormatting.GRAY));
        }
    }

    // ---- live values

    /**
     * The values of the last run, read from the host's list with {@code reader}: run count {@code runs}, outputs and
     * live line entries {@code values}, the why line {@code line} and its steps {@code steps} (newest first), each on
     * the node in {@code stepNodes}.
     */
    public <V> void live(long runs, List<V> values, LiveReader<V> reader, @Nullable Component line,
            List<Component> steps, int[] stepNodes) {
        EditorGraph<K> current = graph;
        if (current != null && !current.path().isEmpty()) {
            // Values and steps name the rule's own nodes; inside a sub-rule none of them is shown.
            dropLive();
            return;
        }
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

    /** Drops the live values and the why line, which name the rule's own nodes, while a sub-rule is shown. */
    private void dropLive() {
        live = false;
        liveValues.clear();
        whyNodes = new int[0];
        whyLines = List.of();
        whyLine = null;
    }

    /** Remakes the live lines while a delay counts down; call each tick. */
    public void tick() {
        glide.finish(Motion.now());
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
                TextScale.text(graphics, font, I18n.get(row.name().isEmpty() ? row.category().nameKey() : row.name()),
                        x, y + ROW_TEXT, NodeArt.categoryColour(NodeLook.category(row.category())), false);
                continue;
            }
            NodeType type = row.type().get();
            boolean usable = host.editable() && (!filtering || accepts[i]);
            if (i == hovered && usable) {
                graphics.fill(x - 1, y, x + palette.bodyWidth(), y + ROW, HOVER);
            }
            graphics.fill(x + 1, y + ROW_TEXT + 2, x + 4, y + ROW_TEXT + 5,
                    usable ? NodeArt.categoryColour(NodeLook.category(type)) : Accent.palette().dim());
            String shown = row.subRule() != 0
                    ? subRuleTitles.getOrDefault(row.subRule(), "")
                    : paletteTitles.getOrDefault(type, "");
            TextScale.text(graphics, font, shown, x + 7, y + ROW_TEXT,
                    usable ? AccentFrame.text() : Accent.palette().dim(), false);
            String full = row.subRule() != 0 ? row.name() : title(type);
            if (i == hovered && filtering && !accepts[i] && i < reasons.size()) {
                tooltip = List.of(Component.literal(full), reasons.get(i));
            } else if (i == hovered) {
                // The whole name and what the node does.
                tooltip = List.of(Component.literal(full),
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
        EditorGraph<K> current = graph;
        for (int i = 0; i < rows.size(); i++) {
            Palette.Row each = rows.get(i);
            Optional<NodeType> row = each.type();
            if (each.subRule() != 0) {
                // A sub-rule node's ports come from its sub-rule, not from the bare type.
                accepts[i] = current != null && current.subRule(each.subRule()).flatMap(
                        rule -> Palette.joinPort(NodeTypes.SUBRULE, SubRules.callSettings(rule), type, wireFromOutput))
                        .isPresent();
            } else {
                accepts[i] = row.isPresent() && Palette.joinPort(row.get(), type, wireFromOutput).isPresent();
            }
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
        double cx = view.canvasX(ux);
        double cy = view.canvasY(uy);
        boolean overCanvas = view.contains(ux, uy) && drag != Drag.PALETTE && !overControls(ux, uy);
        // Everything on the canvas draws in canvas units under one pose: scroll and zoom are the pose, not per-call
        // maths.
        graphics.pose().pushMatrix();
        graphics.pose().translate(left, top);
        graphics.pose().scale((float) view.zoom());
        graphics.pose().translate(-view.scrollX(), -view.scrollY());
        int viewRight = view.scrollX() + view.visibleWidth();
        int viewBottom = view.scrollY() + view.visibleHeight();
        int firstX = view.scrollX() - Math.floorMod(view.scrollX(), GRID);
        for (int x = firstX; x < viewRight; x += GRID) {
            graphics.fill(x, view.scrollY(), x + 1, viewBottom, GRID_COLOUR);
        }
        int firstY = view.scrollY() - Math.floorMod(view.scrollY(), GRID);
        for (int y = firstY; y < viewBottom; y += GRID) {
            graphics.fill(view.scrollX(), y, viewRight, y + 1, GRID_COLOUR);
        }
        for (NodeGroup group : current.groups()) {
            drawGroup(graphics, group, cx, cy);
        }
        for (CanvasLayout.Note note : current.stickyNotes()) {
            drawNote(graphics, note);
        }
        for (int i = 0; i < wires.length; i++) {
            drawWire(graphics, i);
        }
        int hoverNode = overCanvas && drag == Drag.NONE && !quick.isOpen() ? nodeAt(cx, cy) : -1;
        for (LogicNode<K> node : current.nodes()) {
            if (!collapsedOf.containsKey(node.id())) {
                drawNode(graphics, node, node.id() == hoverNode, cx, cy, overCanvas && !quick.contains(ux, uy));
            }
        }
        if (drag == Drag.WIRE || pending) {
            LogicNode<K> from = byId.get(wireNode);
            if (from != null) {
                int port = NodeLook.index(ports(from, wireFromOutput), wirePort);
                int px = gx(from) + NodeLayout.portX(wireFromOutput, width(from));
                int py = gy(from) + NodeLayout.portY(Math.max(0, port));
                int ex = (int) Math.round(wireX);
                int ey = (int) Math.round(wireY);
                int count = wireFromOutput
                        ? RightAngleWire.route(px, py, ex, ey, STUB, route)
                        : RightAngleWire.route(ex, ey, px, py, STUB, route);
                RightAngleWire.draw(graphics, route, count, NodeArt.thickness(wireType), NodeArt.portColour(wireType));
            }
        }
        NodeType dragged = paletteType;
        if (drag == Drag.PALETTE && dragged != null && view.contains(ux, uy)) {
            int x = (int) Math.floor(cx) - width(dragged) / 2;
            int y = (int) Math.floor(cy) - NodeLayout.HEADER / 2;
            graphics.outline(x, y, width(dragged), paletteTypeHeight,
                    NodeArt.categoryColour(NodeLook.category(dragged)));
        }
        if (drag == Drag.BOX) {
            int bx = (int) Math.floor(Math.min(boxX0, boxX1));
            int by = (int) Math.floor(Math.min(boxY0, boxY1));
            int bw = (int) Math.ceil(Math.abs(boxX1 - boxX0));
            int bh = (int) Math.ceil(Math.abs(boxY1 - boxY0));
            graphics.fill(bx, by, bx + bw, by + bh, 0x283FC3E0);
            graphics.outline(bx, by, bw, bh, AccentFrame.accent());
        }
        graphics.pose().popMatrix();
        CanvasFade.draw(graphics, left, top, right, bottom, CANVAS);
        drawControls(graphics, (int) Math.floor(ux), (int) Math.floor(uy));
        quick.draw(graphics, font, (int) Math.floor(ux), (int) Math.floor(uy));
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
        int count = route(from, wireOut[i], to, wireIn[i], wirePoints[i]);
        if (count == 0) {
            return;
        }
        LogicPortType type = wireTypes[i];
        int colour = wireLit[i] ? 0xFFFFC070 : NodeArt.portColour(type);
        if (wire.equals(selectedWire)) {
            RightAngleWire.draw(graphics, route, count, NodeArt.thickness(type) + 2, SELECTED);
        }
        RightAngleWire.draw(graphics, route, count, NodeArt.thickness(type), colour);
        int[] points = wirePoints[i];
        for (int p = 0; p + 1 < points.length; p += 2) {
            int px = points[p];
            int py = points[p + 1];
            graphics.fill(px - POINT_HALF, py - POINT_HALF, px + POINT_HALF, py + POINT_HALF, colour);
            if (wire.equals(selectedWire)) {
                graphics.outline(px - POINT_HALF - 1, py - POINT_HALF - 1, POINT_HALF * 2 + 2, POINT_HALF * 2 + 2,
                        SELECTED);
            }
        }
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

    /**
     * Routes the wire from {@code from}'s output {@code out} to {@code to}'s input {@code in} into {@link #route}; a
     * node inside a collapsed group is reached at the group's title bar. 0 when both ends are in one collapsed group.
     */
    private int route(LogicNode<K> from, int out, LogicNode<K> to, int in, int[] via) {
        int sx = gx(from) + width(from) + 3;
        int sy = gy(from) + NodeLayout.portY(out);
        int ex = gx(to) - 3;
        int ey = gy(to) + NodeLayout.portY(in);
        int fromGroup = collapsedOf.getOrDefault(from.id(), -1);
        int toGroup = collapsedOf.getOrDefault(to.id(), -1);
        if (fromGroup >= 0 && fromGroup == toGroup) {
            return 0;
        }
        EditorGraph<K> current = graph;
        NodeGroup group;
        if (fromGroup >= 0 && current != null && (group = current.group(fromGroup)) != null && groupRect(group)) {
            sx = rect[0] + rect[2] + 3;
            sy = rect[1] + GROUP_BAR / 2;
        }
        if (toGroup >= 0 && current != null && (group = current.group(toGroup)) != null && groupRect(group)) {
            ex = rect[0] - 3;
            ey = rect[1] + GROUP_BAR / 2;
        }
        return RightAngleWire.routeVia(sx, sy, via, ex, ey, STUB, route);
    }

    private void drawNode(GuiGraphicsExtractor graphics, LogicNode<K> node, boolean hovered, double cx, double cy,
            boolean overCanvas) {
        int x = gx(node);
        int y = gy(node);
        int height = height(node);
        int width = width(node);
        if (x > view.scrollX() + view.visibleWidth() + 8 || y > view.scrollY() + view.visibleHeight() + 8
                || x + width < view.scrollX() - 8 || y + height < view.scrollY() - 8) {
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
        boolean ran = replaying >= 0 && ranNodes.contains(node.id());
        int edge = selection.contains(node.id())
                ? SELECTED
                : error ? StatusPalette.bad() : why ? WHY_MARK : ran ? RAN_MARK : warning ? StatusPalette.warn() : 0;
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
        String fullTitle = nodeTitle(node);
        if (hovered && !fullTitle.equals(shownTitle) && NodeLayout.onHeader(width, cx - node.x(), ry)) {
            tooltip = List.of(Component.literal(fullTitle));
        }
        if (atRoot() && host.pinned(node.id())) {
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
            if (collapsedOf.containsKey(node.id())) {
                continue;
            }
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

    /** The wire near canvas point ({@code cx}, {@code cy}), or null. */
    private @Nullable Wire wireAt(double cx, double cy) {
        for (int i = wires.length - 1; i >= 0; i--) {
            LogicNode<K> from = byId.get(wires[i].from());
            LogicNode<K> to = byId.get(wires[i].to());
            if (from == null || to == null || wireOut[i] < 0 || wireIn[i] < 0) {
                continue;
            }
            int count = route(from, wireOut[i], to, wireIn[i], wirePoints[i]);
            if (RightAngleWire.near(route, count, cx, cy, 2 / view.zoom())) {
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
        return mouseClicked(button, ux, uy, false);
    }

    /**
     * {@link #mouseClicked(int, double, double)} that also knows of a double click: on empty canvas it opens the
     * quick-add search with every node.
     */
    public boolean mouseClicked(int button, double ux, double uy, boolean doubleClick) {
        return mouseClicked(button, ux, uy, doubleClick, false);
    }

    /**
     * {@link #mouseClicked(int, double, double, boolean)} with the shift key: shift-click adds a node to the selection
     * or takes it out, and a box drawn with shift held adds to the selection.
     */
    public boolean mouseClicked(int button, double ux, double uy, boolean doubleClick, boolean shift) {
        EditorGraph<K> current = graph;
        if (current == null) {
            return false;
        }
        if (renaming >= 0) {
            commitRename();
            return true;
        }
        if (renamingRule != 0) {
            commitRuleRename();
            return true;
        }
        if (editingNote >= 0) {
            commitNote();
            return true;
        }
        if (quick.isOpen()) {
            NodeType picked = button == 0 ? quick.click(ux, uy) : null;
            if (picked != null) {
                placeQuick(picked);
            } else if (!quick.isOpen()) {
                pending = false;
            }
            return true;
        }
        pressX = ux;
        pressY = uy;
        if (button == 0 && paletteHeading(ux, uy)) {
            // The heading switches between the common node types and all of them.
            paletteAll = !paletteAll;
            LogicEditorPrefs.setPaletteAll(paletteAll);
            rebuildRows();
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
                    paletteSubRule = rows.get(row).subRule();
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
        if (clickControls(ux, uy)) {
            return true;
        }
        pending = false;
        selectedNote = -1;
        List<LogicNode<K>> nodes = current.nodes();
        for (int i = nodes.size() - 1; i >= 0; i--) {
            LogicNode<K> node = nodes.get(i);
            if (collapsedOf.containsKey(node.id())) {
                continue;
            }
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
            selectedGroup = -1;
            if (shift) {
                if (!selection.remove(id)) {
                    selection.add(id);
                }
                updatePrimary();
            } else if (!selection.contains(id)) {
                select(id);
            }
            if (doubleClick && node != null && node.type().op() == Op.SUBRULE && enter(id)) {
                return true;
            }
            current.raise(id);
            if (node != null && host.editable() && selection.contains(id)) {
                startDrag(current, id, cx, cy, selection);
            }
            return true;
        }
        if (clickPoint(current, cx, cy, doubleClick)) {
            return true;
        }
        int note = noteAt(cx, cy);
        if (note >= 0) {
            clickNote(current, note, cx, cy, doubleClick);
            return true;
        }
        int bar = groupBarAt(cx, cy);
        if (bar >= 0) {
            clickGroupBar(current, bar, cx, cy, doubleClick);
            return true;
        }
        Wire wire = wireAt(cx, cy);
        if (wire != null) {
            select(-1);
            selectedWire = wire;
            if (doubleClick && host.editable()) {
                addPoint(wire, cx, cy);
            }
            return true;
        }
        if (!shift) {
            select(-1);
        }
        selectedWire = null;
        if (doubleClick && host.editable()) {
            openQuick(Palette.allTypes(), false, 0, cx, cy, ux, uy);
            return true;
        }
        // Empty canvas: a drag draws a selection box (the right button pans).
        drag = Drag.BOX;
        boxX0 = cx;
        boxY0 = cy;
        boxX1 = cx;
        boxY1 = cy;
        boxAdditive = shift;
        return true;
    }

    private void startDrag(EditorGraph<K> current, int reference, double cx, double cy, Collection<Integer> ids) {
        LogicNode<K> node = byId.get(reference);
        if (node == null) {
            return;
        }
        drag = Drag.NODE;
        dragNode = reference;
        dragIds = new HashSet<>(ids);
        grabX = cx - node.x();
        grabY = cy - node.y();
        dragBefore = current.snapshot();
    }

    /**
     * A click on group {@code id}'s title bar: the chevron collapses, the swatch recolours, else it drags or renames.
     */
    private void clickGroupBar(EditorGraph<K> current, int id, double cx, double cy, boolean doubleClick) {
        NodeGroup group = current.group(id);
        if (group == null || !groupRect(group)) {
            return;
        }
        boolean chevron = cx < rect[0] + GROUP_BAR - 2;
        boolean swatch = cx >= rect[0] + rect[2] - GROUP_BAR;
        if (host.editable() && chevron) {
            host.change(g -> g.collapseGroup(id, !group.collapsed()));
        } else if (host.editable() && swatch) {
            host.change(g -> g.recolourGroup(id, Math.floorMod(group.colour() + 1, 6)));
        } else if (host.editable() && doubleClick) {
            startRename(group);
        } else {
            selection.clear();
            selectedGroup = id;
            updatePrimary();
            selectedWire = null;
            if (host.editable() && !group.members().isEmpty()) {
                startDrag(current, group.members().get(0), cx, cy, group.members());
            }
        }
    }

    private void startRename(NodeGroup group) {
        selectedGroup = group.id();
        renaming = group.id();
        renameBuffer = group.title();
    }

    private void commitRename() {
        int id = renaming;
        String title = renameBuffer.strip();
        renaming = -1;
        host.change(g -> g.renameGroup(id, title));
    }

    // ---- sticky notes and reroute points (canvas batch 3)

    /** Refreshes {@link #wirePoints} from the graph. */
    private void refreshPoints(EditorGraph<K> current) {
        if (wirePoints.length != wires.length) {
            wirePoints = new int[wires.length][];
        }
        for (int i = 0; i < wires.length; i++) {
            List<Integer> points = current.points(wires[i]);
            int[] flat = points.isEmpty() ? NO_POINTS : new int[points.size()];
            for (int p = 0; p < flat.length; p++) {
                flat[p] = points.get(p);
            }
            wirePoints[i] = flat;
        }
    }

    /** {@code text} broken into lines that fit a note, at spaces where it can; one empty line for no text. */
    private List<String> wrapNote(String text) {
        int room = NOTE_WIDTH - 2 * NOTE_PAD;
        List<String> lines = new ArrayList<>();
        String rest = text;
        while (!rest.isEmpty()) {
            String line = font.plainSubstrByWidth(rest, room);
            if (line.isEmpty()) {
                line = rest.substring(0, 1);
            }
            int space = line.lastIndexOf(' ');
            if (line.length() < rest.length() && space > 0) {
                line = line.substring(0, space);
            }
            lines.add(line);
            rest = rest.substring(line.length()).stripLeading();
        }
        if (lines.isEmpty()) {
            lines.add("");
        }
        return lines;
    }

    private int noteHeight(int id) {
        List<String> lines = noteLines.get(id);
        return NOTE_PAD * 2 + (lines == null ? 1 : lines.size()) * NOTE_LINE;
    }

    private void drawNote(GuiGraphicsExtractor graphics, CanvasLayout.Note note) {
        int x = note.x();
        int y = note.y();
        int h = noteHeight(note.id());
        graphics.fill(x, y, x + NOTE_WIDTH, y + h, NOTE_BACK);
        graphics.fill(x, y, x + 2, y + h, NOTE_EDGE);
        if (note.id() == selectedNote || note.id() == editingNote) {
            graphics.outline(x - 1, y - 1, NOTE_WIDTH + 2, h + 2, SELECTED);
        }
        List<String> lines = noteLines.get(note.id());
        if (lines == null) {
            return;
        }
        int lineY = y + NOTE_PAD + 1;
        for (String line : lines) {
            TextScale.text(graphics, font, line, x + NOTE_PAD + 1, lineY, NOTE_TEXT, false);
            lineY += NOTE_LINE;
        }
        if (note.id() == editingNote && (!Motion.level().transitions() || Motion.now() / 500 % 2 == 0)) {
            int caret = x + NOTE_PAD + 1 + font.width(lines.get(lines.size() - 1));
            int caretY = lineY - NOTE_LINE;
            graphics.fill(caret, caretY - 1, caret + 1, caretY + 8, NOTE_TEXT);
        }
    }

    /** The topmost note at canvas point ({@code cx}, {@code cy}), or -1. */
    private int noteAt(double cx, double cy) {
        EditorGraph<K> current = graph;
        if (current == null) {
            return -1;
        }
        List<CanvasLayout.Note> notes = current.stickyNotes();
        for (int i = notes.size() - 1; i >= 0; i--) {
            CanvasLayout.Note note = notes.get(i);
            if (cx >= note.x() && cx < note.x() + NOTE_WIDTH && cy >= note.y()
                    && cy < note.y() + noteHeight(note.id())) {
                return note.id();
            }
        }
        return -1;
    }

    /** A click on note {@code id}: selects it and drags it, or opens its text on a double click. */
    private void clickNote(EditorGraph<K> current, int id, double cx, double cy, boolean doubleClick) {
        CanvasLayout.Note note = current.stickyNote(id);
        if (note == null) {
            return;
        }
        select(-1);
        selectedWire = null;
        selectedNote = id;
        if (!host.editable()) {
            return;
        }
        if (doubleClick) {
            editingNote = id;
            noteBuffer = note.text();
            return;
        }
        drag = Drag.NOTE;
        dragNote = id;
        grabX = cx - note.x();
        grabY = cy - note.y();
        dragBefore = current.snapshot();
    }

    private void moveNote(double ux, double uy) {
        EditorGraph<K> current = graph;
        if (current == null) {
            return;
        }
        int x = CanvasLayout.coord(NodeLayout.snap((int) Math.round(view.canvasX(ux) - grabX)));
        int y = CanvasLayout.coord(NodeLayout.snap((int) Math.round(view.canvasY(uy) - grabY)));
        CanvasLayout.Note note = current.stickyNote(dragNote);
        if (note == null || (note.x() == x && note.y() == y)) {
            return;
        }
        LogicGraph<K> before = dragBefore;
        if (before != null) {
            host.moved(before);
            dragBefore = null;
        }
        current.moveNote(dragNote, x, y);
    }

    /**
     * Adds an empty note in the middle of the view and starts typing into it. The note goes into the undo history only
     * with its text ({@link #commitNote}).
     */
    private void addNote() {
        EditorGraph<K> current = graph;
        if (current == null || !host.editable()) {
            return;
        }
        int x = CanvasLayout.coord(NodeLayout.snap(view.scrollX() + view.visibleWidth() / 2 - NOTE_WIDTH / 2));
        int y = CanvasLayout.coord(NodeLayout.snap(view.scrollY() + view.visibleHeight() / 2 - NOTE_LINE));
        LogicGraph<K> before = current.snapshot();
        int added = current.addNote(x, y, "");
        if (added < 0) {
            return;
        }
        refresh();
        select(-1);
        selectedWire = null;
        selectedNote = added;
        editingNote = added;
        noteBuffer = "";
        noteAddedFrom = before;
    }

    /** Keeps the typed text; a note left empty is removed. */
    private void commitNote() {
        int id = editingNote;
        String text = noteBuffer.strip();
        LogicGraph<K> addedFrom = noteAddedFrom;
        EditorGraph<K> current = graph;
        editingNote = -1;
        noteBuffer = "";
        noteAddedFrom = null;
        if (addedFrom != null && current != null) {
            // A new note: it and its text are one undo step; left empty it goes without one.
            if (text.isEmpty()) {
                current.removeNote(id);
            } else if (current.setNoteText(id, text)) {
                host.moved(addedFrom);
            }
            refresh();
        } else if (text.isEmpty()) {
            host.change(g -> g.removeNote(id));
        } else if (!host.change(g -> g.setNoteText(id, text))) {
            refresh();
        }
    }

    /** Drops what was typed; a note that is still empty is removed. */
    private void cancelNote() {
        int id = editingNote;
        LogicGraph<K> addedFrom = noteAddedFrom;
        editingNote = -1;
        noteBuffer = "";
        noteAddedFrom = null;
        EditorGraph<K> current = graph;
        CanvasLayout.Note note = current == null ? null : current.stickyNote(id);
        if (addedFrom != null && current != null) {
            current.removeNote(id);
            refresh();
        } else if (note != null && note.text().isEmpty()) {
            host.change(g -> g.removeNote(id));
        } else {
            refresh();
        }
    }

    /**
     * A click on a reroute point at canvas point ({@code cx}, {@code cy}): selects its wire and drags the point, or
     * removes it on a double click. False when no point is there.
     */
    private boolean clickPoint(EditorGraph<K> current, double cx, double cy, boolean doubleClick) {
        double near = POINT_HALF + 1 + 1 / view.zoom();
        for (int i = wires.length - 1; i >= 0; i--) {
            int[] points = wirePoints[i];
            for (int p = 0; p + 1 < points.length; p += 2) {
                if (Math.abs(cx - points[p]) <= near && Math.abs(cy - points[p + 1]) <= near) {
                    Wire wire = wires[i];
                    select(-1);
                    selectedWire = wire;
                    if (!host.editable()) {
                        return true;
                    }
                    int index = p / 2;
                    if (doubleClick) {
                        host.change(g -> g.removePoint(wire, index));
                    } else {
                        drag = Drag.POINT;
                        pointWire = wire;
                        pointIndex = index;
                        dragBefore = current.snapshot();
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private void movePoint(double ux, double uy) {
        EditorGraph<K> current = graph;
        Wire wire = pointWire;
        if (current == null || wire == null) {
            return;
        }
        int x = CanvasLayout.coord(NodeLayout.snap((int) Math.round(view.canvasX(ux))));
        int y = CanvasLayout.coord(NodeLayout.snap((int) Math.round(view.canvasY(uy))));
        List<Integer> points = current.points(wire);
        if (pointIndex * 2 + 1 >= points.size()
                || (points.get(pointIndex * 2) == x && points.get(pointIndex * 2 + 1) == y)) {
            return;
        }
        LogicGraph<K> before = dragBefore;
        if (before != null) {
            host.moved(before);
            dragBefore = null;
        }
        current.movePoint(wire, pointIndex, x, y);
        refreshPoints(current);
    }

    /**
     * Bends {@code wire} at canvas point ({@code cx}, {@code cy}): the new point goes between the points (or ends) of
     * the leg the click was on.
     */
    private void addPoint(Wire wire, double cx, double cy) {
        EditorGraph<K> current = graph;
        int i = -1;
        for (int k = 0; k < wires.length; k++) {
            if (wires[k].equals(wire)) {
                i = k;
            }
        }
        LogicNode<K> from = i < 0 ? null : byId.get(wire.from());
        LogicNode<K> to = i < 0 ? null : byId.get(wire.to());
        if (current == null || i < 0 || from == null || to == null) {
            return;
        }
        // The wire's ends, from its route without points.
        int count = route(from, wireOut[i], to, wireIn[i], NO_POINTS);
        if (count == 0) {
            return;
        }
        int[] points = wirePoints[i];
        int legs = points.length / 2 + 1;
        int ax = route[0];
        int ay = route[1];
        int endX = route[count * 2 - 2];
        int endY = route[count * 2 - 1];
        int[] leg = new int[RightAngleWire.MAX_POINTS * 2];
        int at = legs - 1;
        for (int k = 0; k < legs; k++) {
            int bx = k < legs - 1 ? points[k * 2] : endX;
            int by = k < legs - 1 ? points[k * 2 + 1] : endY;
            int written = RightAngleWire.route(ax, ay, bx, by, k == 0 || k == legs - 1 ? STUB : 0, leg);
            if (RightAngleWire.near(leg, written, cx, cy, 2 / view.zoom())) {
                at = k;
                break;
            }
            ax = bx;
            ay = by;
        }
        int x = CanvasLayout.coord(NodeLayout.snap((int) Math.round(cx)));
        int y = CanvasLayout.coord(NodeLayout.snap((int) Math.round(cy)));
        int index = at;
        host.change(g -> g.addPoint(wire, index, x, y));
    }

    // ---- quick-add

    private void openQuick(List<NodeType> types, boolean wire, int mark, double dropX, double dropY, double ux,
            double uy) {
        quick.open(types, wire, mark, dropX, dropY, (int) ux + 4, (int) uy + 4, view.viewX(), view.viewY(),
                view.viewWidth(), view.viewHeight(), this::title);
    }

    /**
     * Whether the quick-add search is open or a group is being renamed; the host then sends keys, characters and clicks
     * to the canvas first.
     */
    public boolean modalOpen() {
        return quick.isOpen() || renaming >= 0 || renamingRule != 0 || editingNote >= 0;
    }

    /** A typed character for the quick-add search or a group title; whether it took it. */
    public boolean charTyped(int codepoint) {
        if (renamingRule != 0) {
            if (codepoint >= ' ' && codepoint != 127 && codepoint != 167 && codepoint != '%'
                    && renameBuffer.length() < SubRule.MAX_NAME) {
                renameBuffer += Character.toString(codepoint);
                crumbsDirty = true;
            }
            return true;
        }
        if (renaming >= 0) {
            if (codepoint >= ' ' && codepoint != 127 && codepoint != 167
                    && renameBuffer.length() < NodeGroup.MAX_TITLE) {
                renameBuffer += Character.toString(codepoint);
            }
            return true;
        }
        if (editingNote >= 0) {
            String typed = Character.toString(codepoint);
            if (codepoint >= ' ' && codepoint != 127 && codepoint != 167
                    && noteBuffer.length() + typed.length() <= CanvasLayout.MAX_TEXT) {
                noteBuffer += typed;
                noteLines.put(editingNote, wrapNote(noteBuffer));
            }
            return true;
        }
        return quick.charTyped(codepoint);
    }

    /** A key for the quick-add search or a group title (they take every key while open); whether it took it. */
    public boolean keyPressed(int key) {
        if (renamingRule != 0) {
            crumbsDirty = true;
            if (key == InputConstants.KEY_ESCAPE) {
                renamingRule = 0;
            } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                commitRuleRename();
            } else if (key == InputConstants.KEY_BACKSPACE && !renameBuffer.isEmpty()) {
                renameBuffer = renameBuffer.substring(0, renameBuffer.offsetByCodePoints(renameBuffer.length(), -1));
            }
            return true;
        }
        if (renaming >= 0) {
            if (key == InputConstants.KEY_ESCAPE) {
                renaming = -1;
            } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                commitRename();
            } else if (key == InputConstants.KEY_BACKSPACE && !renameBuffer.isEmpty()) {
                renameBuffer = renameBuffer.substring(0, renameBuffer.offsetByCodePoints(renameBuffer.length(), -1));
            }
            return true;
        }
        if (editingNote >= 0) {
            if (key == InputConstants.KEY_ESCAPE) {
                cancelNote();
            } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                commitNote();
            } else if (key == InputConstants.KEY_BACKSPACE && !noteBuffer.isEmpty()) {
                // One code point back, so an emoji's surrogate pair goes whole.
                noteBuffer = noteBuffer.substring(0, noteBuffer.offsetByCodePoints(noteBuffer.length(), -1));
                noteLines.put(editingNote, wrapNote(noteBuffer));
            }
            return true;
        }
        if (!quick.isOpen()) {
            return false;
        }
        NodeType picked = quick.key(key);
        if (picked != null) {
            placeQuick(picked);
        } else if (!quick.isOpen()) {
            pending = false;
        }
        return true;
    }

    /** Places the picked node at the drop point and, from a wire, joins it. */
    private void placeQuick(NodeType type) {
        EditorGraph<K> current = graph;
        if (current == null) {
            pending = false;
            return;
        }
        int x;
        int y;
        if (quick.fromWire()) {
            x = (int) Math.round(quick.dropX()) - (wireFromOutput ? 0 : width(type));
            y = (int) Math.round(quick.dropY()) - NodeLayout.PORT_TOP;
        } else {
            pending = false;
            x = (int) Math.round(quick.dropX()) - width(type) / 2;
            y = (int) Math.round(quick.dropY()) - NodeLayout.HEADER / 2;
        }
        addNode(current, type, NodeLayout.snap(x), NodeLayout.snap(y));
    }

    // ---- zoom bar and minimap

    private LayoutCheck.Box bar(int part) {
        return CanvasOverlay.bar(view.viewX(), view.viewY(), view.viewWidth(), part);
    }

    private LayoutCheck.Box mapBox() {
        return CanvasOverlay.map(view.viewX(), view.viewY(), view.viewWidth(), view.viewHeight());
    }

    /** Whether the minimap shows: the rule is larger than what the view shows, and the view has room for it. */
    public boolean mapShown() {
        return graph != null && graph.size() > 0 && CanvasOverlay.roomForMap(view.viewWidth(), view.viewHeight())
                && (boundsMaxX - boundsMinX > view.visibleWidth() || boundsMaxY - boundsMinY > view.visibleHeight());
    }

    private CanvasOverlay.Map mapping(LayoutCheck.Box box) {
        return CanvasOverlay.Map.of(box.width() - 2, box.height() - 2, Math.min(boundsMinX, view.scrollX()),
                Math.min(boundsMinY, view.scrollY()), Math.max(boundsMaxX, view.scrollX() + view.visibleWidth()),
                Math.max(boundsMaxY, view.scrollY() + view.visibleHeight()));
    }

    private boolean overControls(double ux, double uy) {
        LayoutCheck.Box first = bar(CanvasOverlay.MINUS);
        LayoutCheck.Box last = bar(CanvasOverlay.FIT);
        if (uy >= first.y() && uy < first.y() + CanvasOverlay.BUTTON && ux >= first.x()
                && ux < last.x() + last.width()) {
            return true;
        }
        LayoutCheck.Box firstTool = tool(0);
        LayoutCheck.Box lastTool = tool(CanvasOverlay.TOOLS - 1);
        if (uy >= firstTool.y() && uy < firstTool.y() + CanvasOverlay.BUTTON && ux >= firstTool.x()
                && ux < lastTool.x() + lastTool.width()) {
            return true;
        }
        if (crumbAt(ux, uy) >= 0 || stripAt(ux, uy) != STRIP_MISS) {
            return true;
        }
        return mapShown() && inBox(mapBox(), ux, uy);
    }

    // ---- debugging (canvas batch 3)

    /** {@link #stripAt} when the point is on no cell of the replay strip. */
    private static final long STRIP_MISS = Long.MIN_VALUE;

    /**
     * The runs the server keeps for replay, oldest first, and whether the rule is paused for debugging; the strip next
     * to the tools shows them. A run shown that is no longer kept goes back to the rule as it is now.
     */
    public void debugRuns(long[] runs, boolean paused) {
        debugRuns = runs.clone();
        debugPaused = paused;
        if (replaying >= 0 && !contains(debugRuns, replaying)) {
            endReplay();
            host.pickRun(-1);
        }
    }

    private static boolean contains(long[] values, long value) {
        for (long each : values) {
            if (each == value) {
                return true;
            }
        }
        return false;
    }

    /**
     * Shows run {@code run} from the replay strip: its nodes in {@code evaluated} get an edge; the host hands its
     * values and why line through {@link #live} as for live values.
     */
    public void replay(long run, Collection<Integer> evaluated) {
        replaying = run;
        ranNodes.clear();
        ranNodes.addAll(evaluated);
    }

    /** Back to the rule as it is now. */
    public void endReplay() {
        replaying = -1;
        ranNodes.clear();
    }

    /** The run shown from the replay strip, or -1 for the rule as it is now. */
    public long replaying() {
        return replaying;
    }

    private void pickRun(long run) {
        if (run == replaying) {
            return;
        }
        if (run < 0) {
            endReplay();
        } else {
            replaying = run;
        }
        host.pickRun(run);
    }

    /** The right end the replay strip must stay left of: the minimap, else the view's edge. */
    private int stripRight() {
        return mapShown() ? mapBox().x() - CanvasOverlay.GAP : view.viewX() + view.viewWidth() - CanvasOverlay.INSET;
    }

    /** The run under ({@code ux}, {@code uy}) in the replay strip, -1 for its live cell, else {@link #STRIP_MISS}. */
    private long stripAt(double ux, double uy) {
        if (debugRuns.length == 0 && !debugPaused) {
            return STRIP_MISS;
        }
        int cells = CanvasOverlay.stripCells(view.viewX(), stripRight(), debugRuns.length);
        int first = debugRuns.length - cells;
        for (int i = 0; i < cells; i++) {
            if (inBox(CanvasOverlay.runCell(view.viewX(), view.viewY(), view.viewHeight(), i), ux, uy)) {
                return debugRuns[first + i];
            }
        }
        return inBox(CanvasOverlay.liveCell(view.viewX(), view.viewY(), view.viewHeight(), cells), ux, uy)
                ? -1
                : STRIP_MISS;
    }

    /** The replay strip: a cell per kept run (newest right), then the live cell, which says when the rule is paused. */
    private void drawStrip(GuiGraphicsExtractor graphics, int mx, int my) {
        if (debugRuns.length == 0 && !debugPaused) {
            return;
        }
        int cells = CanvasOverlay.stripCells(view.viewX(), stripRight(), debugRuns.length);
        int first = debugRuns.length - cells;
        for (int i = 0; i < cells; i++) {
            LayoutCheck.Box box = CanvasOverlay.runCell(view.viewX(), view.viewY(), view.viewHeight(), i);
            long run = debugRuns[first + i];
            boolean hovered = inBox(box, mx, my) && !quick.contains(mx, my);
            int fill = run == replaying ? RAN_MARK : hovered ? AccentFrame.text() : Accent.palette().dim();
            graphics.fill(box.x(), box.y(), box.x() + box.width(), box.y() + box.height(), fill);
            if (hovered) {
                tooltip = List.of(Component.translatable(EditorLang.REPLAY_RUN_TIP, run));
            }
        }
        LayoutCheck.Box live = CanvasOverlay.liveCell(view.viewX(), view.viewY(), view.viewHeight(), cells);
        boolean hovered = inBox(live, mx, my) && !quick.contains(mx, my);
        Accent.button(graphics, font, live.x(), live.y(), live.width(), live.height(),
                Component.translatable(debugPaused ? EditorLang.REPLAY_PAUSED : EditorLang.REPLAY_LIVE),
                hovered || replaying < 0);
        if (debugPaused) {
            graphics.outline(live.x(), live.y(), live.width(), live.height(), StatusPalette.warn());
        }
        if (hovered) {
            tooltip = debugPaused
                    ? List.of(Component.translatable(EditorLang.REPLAY_LIVE_TIP),
                            Component.translatable(EditorLang.REPLAY_PAUSED_TIP).withStyle(ChatFormatting.GRAY))
                    : List.of(Component.translatable(EditorLang.REPLAY_LIVE_TIP));
        }
    }

    // ---- sub-rules (canvas batch 2)

    /**
     * Shows the inside of sub-rule node {@code id}; false when it is no sub-rule node or its sub-rule is unknown or
     * already open. The breadcrumb at the top left leads back out.
     */
    public boolean enter(int id) {
        EditorGraph<K> current = graph;
        if (current == null || !current.enter(id)) {
            return false;
        }
        levelChanged();
        return true;
    }

    /** Goes back out to {@code depth} sub-rules deep (0: the rule itself). */
    public boolean leave(int depth) {
        EditorGraph<K> current = graph;
        if (current == null || !current.leave(depth)) {
            return false;
        }
        levelChanged();
        return true;
    }

    /** Whether the rule itself is shown, not a sub-rule's inside. */
    public boolean atRoot() {
        EditorGraph<K> current = graph;
        return current == null || current.path().isEmpty();
    }

    private void levelChanged() {
        dropLive();
        renaming = -1;
        renamingRule = 0;
        selectedWire = null;
        select(-1);
        refresh();
        fitAll();
    }

    /**
     * The breadcrumb's labels and parts, worked out again only after the graph, the level, the rename text or the view
     * changed ({@link #crumbsDirty}), not per frame or mouse move.
     */
    private void layoutCrumbs() {
        if (!crumbsDirty && crumbViewX == view.viewX() && crumbViewY == view.viewY()
                && crumbViewWidth == view.viewWidth()) {
            return;
        }
        crumbsDirty = false;
        crumbViewX = view.viewX();
        crumbViewY = view.viewY();
        crumbViewWidth = view.viewWidth();
        EditorGraph<K> current = graph;
        if (current == null || current.path().isEmpty()) {
            crumbLabels = List.of();
            crumbBoxes = new LayoutCheck.Box[0];
            return;
        }
        List<String> labels = new ArrayList<>(current.path().size() + 1);
        labels.add(I18n.get(EditorLang.SUBRULE_ROOT));
        for (long id : current.path()) {
            labels.add(current.subRule(id).map(SubRule::name).orElse("?"));
        }
        if (renamingRule != 0) {
            labels.set(labels.size() - 1, renameBuffer + "_");
        }
        int[] widths = new int[labels.size()];
        for (int i = 0; i < widths.length; i++) {
            widths[i] = font.width(labels.get(i));
        }
        crumbBoxes = CanvasOverlay.crumbs(view.viewX(), view.viewY(), view.viewWidth(), widths);
        List<String> fitted = new ArrayList<>(labels.size());
        for (int i = 0; i < widths.length; i++) {
            fitted.add(TextFit.fit(labels.get(i), crumbBoxes[i].width() - CanvasOverlay.CRUMB_PAD, font::width));
        }
        crumbLabels = fitted;
    }

    /** The breadcrumb segment at screen point ({@code ux}, {@code uy}); -1 for none. */
    private int crumbAt(double ux, double uy) {
        layoutCrumbs();
        for (int i = 0; i < crumbBoxes.length; i++) {
            if (inBox(crumbBoxes[i], ux, uy)) {
                return i;
            }
        }
        return -1;
    }

    private void drawCrumbs(GuiGraphicsExtractor graphics, int mx, int my) {
        layoutCrumbs();
        for (int i = 0; i < crumbBoxes.length; i++) {
            LayoutCheck.Box box = crumbBoxes[i];
            boolean last = i == crumbBoxes.length - 1;
            boolean hovered = inBox(box, mx, my) && !quick.contains(mx, my);
            Accent.button(graphics, font, box.x(), box.y(), box.width(), box.height(),
                    Component.literal(crumbLabels.get(i)), hovered && (!last || host.editable()));
            if (hovered) {
                tooltip = last
                        ? List.of(Component.translatable(EditorLang.SUBRULE_RENAME),
                                Component.translatable(EditorLang.SUBRULE_SHARED).withStyle(ChatFormatting.GRAY))
                        : List.of(Component.translatable(EditorLang.SUBRULE_CRUMB));
            }
        }
    }

    /** A click on breadcrumb segment {@code i}: back out to it, or rename the sub-rule shown (the last one). */
    private void clickCrumb(int i) {
        EditorGraph<K> current = graph;
        if (current == null) {
            return;
        }
        if (i < current.path().size()) {
            leave(i);
        } else if (host.editable()) {
            long id = current.path().get(current.path().size() - 1);
            renamingRule = id;
            renameBuffer = current.subRule(id).map(SubRule::name).orElse("");
            crumbsDirty = true;
        }
    }

    private void commitRuleRename() {
        long id = renamingRule;
        String name = renameBuffer.strip();
        renamingRule = 0;
        crumbsDirty = true;
        host.change(g -> g.renameSubRule(id, name));
    }

    /** Makes the selection a sub-rule, or says why not. */
    private void makeSubRule(EditorGraph<K> current) {
        Set<Integer> ids = new HashSet<>(selection);
        long id = ThreadLocalRandom.current().nextLong();
        while (id == 0 || current.subRule(id).isPresent()) {
            id = ThreadLocalRandom.current().nextLong();
        }
        long made = id;
        String name = I18n.get(EditorLang.SUBRULE_DEFAULT, current.subRules().size() + 1);
        List<String> refusal = new ArrayList<>();
        if (host.change(g -> {
            refusal.addAll(g.makeSubRule(ids, made, name));
            return refusal.isEmpty();
        })) {
            selection.clear();
            updatePrimary();
            flash(Component.translatable(EditorLang.SUBRULE_MADE), StatusPalette.good());
        } else if (!refusal.isEmpty()) {
            flash(Component.translatable(refusal.get(0), refusal.subList(1, refusal.size()).toArray()),
                    StatusPalette.bad());
        }
    }

    private LayoutCheck.Box tool(int part) {
        return CanvasOverlay.tool(view.viewX(), view.viewY(), view.viewHeight(), part);
    }

    private boolean toolEnabled(int part) {
        EditorGraph<K> current = graph;
        if (current == null || !host.editable()) {
            return false;
        }
        return switch (part) {
            case CanvasOverlay.TOOL_GROUP, CanvasOverlay.TOOL_SUBRULE -> !selection.isEmpty();
            case CanvasOverlay.TOOL_LEFT, CanvasOverlay.TOOL_TOP -> selection.size() >= 2;
            case CanvasOverlay.TOOL_SPREAD_H, CanvasOverlay.TOOL_SPREAD_V -> selection.size() >= 3;
            case CanvasOverlay.TOOL_NOTE -> current.stickyNotes().size() < CanvasLayout.MAX_NOTES;
            default -> current.size() >= 2;
        };
    }

    private static boolean inBox(LayoutCheck.Box box, double x, double y) {
        return x >= box.x() && y >= box.y() && x < box.x() + box.width() && y < box.y() + box.height();
    }

    /** Zooms by {@code steps} levels around screen point ({@code ux}, {@code uy}). */
    private void zoomBy(int steps, double ux, double uy) {
        double level = PanView.stepped(view.zoom(), steps);
        view.zoomAt(level, ux, uy);
        updateBounds();
    }

    private void zoomTo(double level) {
        view.setZoom(level);
        updateBounds();
    }

    /** Zooms out as far as needed for the whole rule and centres it. */
    public void fitAll() {
        view.setZoom(PanView.fitting(boundsMaxX - boundsMinX + 24, boundsMaxY - boundsMinY + 24, view.viewWidth(),
                view.viewHeight()));
        updateBounds();
        centreView();
    }

    private boolean clickControls(double ux, double uy) {
        int crumb = crumbAt(ux, uy);
        if (crumb >= 0) {
            clickCrumb(crumb);
            return true;
        }
        double centreX = view.viewX() + view.viewWidth() / 2.0;
        double centreY = view.viewY() + view.viewHeight() / 2.0;
        for (int part = CanvasOverlay.MINUS; part <= CanvasOverlay.FIT; part++) {
            if (inBox(bar(part), ux, uy)) {
                switch (part) {
                    case CanvasOverlay.MINUS -> zoomBy(-1, centreX, centreY);
                    case CanvasOverlay.PLUS -> zoomBy(1, centreX, centreY);
                    case CanvasOverlay.READ -> zoomTo(1.0);
                    default -> fitAll();
                }
                return true;
            }
        }
        for (int part = 0; part < CanvasOverlay.TOOLS; part++) {
            if (inBox(tool(part), ux, uy)) {
                if (toolEnabled(part)) {
                    runTool(part);
                }
                return true;
            }
        }
        if (mapShown() && inBox(mapBox(), ux, uy)) {
            drag = Drag.MAP;
            moveToMap(ux, uy);
            return true;
        }
        long run = stripAt(ux, uy);
        if (run != STRIP_MISS) {
            drag = Drag.SCRUB;
            pickRun(run);
            return true;
        }
        return false;
    }

    /** Groups the selection, or aligns, spreads or tidies it (the whole rule for a tidy of fewer than two nodes). */
    private void runTool(int part) {
        EditorGraph<K> current = graph;
        if (current == null) {
            return;
        }
        if (part == CanvasOverlay.TOOL_SUBRULE) {
            makeSubRule(current);
            return;
        }
        if (part == CanvasOverlay.TOOL_NOTE) {
            addNote();
            return;
        }
        if (part == CanvasOverlay.TOOL_GROUP) {
            int[] added = {-1};
            Set<Integer> ids = new HashSet<>(selection);
            if (host.change(g -> {
                added[0] = g.addGroup(ids, "", current.groups().size());
                return added[0] >= 0;
            })) {
                NodeGroup group = current.group(added[0]);
                if (group != null) {
                    selection.clear();
                    updatePrimary();
                    startRename(group);
                }
            }
            return;
        }
        boolean whole = part == CanvasOverlay.TOOL_TIDY && selection.size() < 2;
        List<NodeArrange.Box> boxes = new ArrayList<>();
        Int2ObjectOpenHashMap<int[]> before = new Int2ObjectOpenHashMap<>();
        for (LogicNode<K> node : current.nodes()) {
            if (whole || selection.contains(node.id())) {
                boxes.add(new NodeArrange.Box(node.id(), node.x(), node.y(), width(node), height(node)));
                before.put(node.id(), new int[]{node.x(), node.y()});
            }
        }
        List<NodeArrange.Box> moved = switch (part) {
            case CanvasOverlay.TOOL_LEFT -> NodeArrange.alignLeft(boxes);
            case CanvasOverlay.TOOL_TOP -> NodeArrange.alignTop(boxes);
            case CanvasOverlay.TOOL_SPREAD_H -> NodeArrange.distributeHorizontally(boxes);
            case CanvasOverlay.TOOL_SPREAD_V -> NodeArrange.distributeVertically(boxes);
            default -> NodeArrange.tidy(boxes, current.wires());
        };
        if (CanvasEdits.place(host::change, moved)) {
            startGlide(before);
        }
    }

    /** Centres the view on the canvas point under minimap point ({@code ux}, {@code uy}). */
    private void moveToMap(double ux, double uy) {
        LayoutCheck.Box box = mapBox();
        CanvasOverlay.Map map = mapping(box);
        view.centreOn((int) Math.round(map.toCanvasX(ux - box.x() - 1)),
                (int) Math.round(map.toCanvasY(uy - box.y() - 1)));
    }

    private void drawControls(GuiGraphicsExtractor graphics, int mx, int my) {
        Component[] labels = {Component.literal("-"), Component.literal(Math.round(view.zoom() * 100) + "%"),
                Component.literal("+"), Component.translatable(EditorLang.ZOOM_FIT_LABEL)};
        String[] tips = {EditorLang.ZOOM_OUT, EditorLang.ZOOM_RESET, EditorLang.ZOOM_IN, EditorLang.ZOOM_FIT};
        for (int part = 0; part < labels.length; part++) {
            LayoutCheck.Box box = bar(part);
            boolean hovered = inBox(box, mx, my) && !quick.contains(mx, my);
            boolean atLimit = (part == CanvasOverlay.MINUS && view.zoom() <= PanView.MIN_ZOOM)
                    || (part == CanvasOverlay.PLUS && view.zoom() >= PanView.MAX_ZOOM);
            Accent.button(graphics, font, box.x(), box.y(), box.width(), box.height(), labels[part],
                    hovered && !atLimit);
            if (hovered) {
                tooltip = List.of(Component.translatable(tips[part]));
            }
        }
        String[] toolTips = {EditorLang.TOOL_GROUP, EditorLang.TOOL_LEFT, EditorLang.TOOL_TOP, EditorLang.TOOL_SPREAD_H,
                EditorLang.TOOL_SPREAD_V, EditorLang.TOOL_TIDY, EditorLang.TOOL_SUBRULE, EditorLang.TOOL_NOTE};
        for (int part = 0; part < CanvasOverlay.TOOLS; part++) {
            LayoutCheck.Box box = tool(part);
            boolean enabled = toolEnabled(part);
            boolean hovered = inBox(box, mx, my) && !quick.contains(mx, my);
            Accent.button(graphics, font, box.x(), box.y(), box.width(), box.height(), Component.empty(),
                    hovered && enabled);
            drawToolIcon(graphics, part, box.x(), box.y(), enabled ? AccentFrame.text() : Accent.palette().dim());
            if (hovered) {
                tooltip = List.of(Component.translatable(toolTips[part]));
            }
        }
        if (mapShown()) {
            drawMap(graphics);
        }
        drawStrip(graphics, mx, my);
        drawCrumbs(graphics, mx, my);
    }

    /** The tool's picture in the 14 x 12 button at ({@code x}, {@code y}), drawn with fills. */
    private static void drawToolIcon(GuiGraphicsExtractor g, int part, int x, int y, int c) {
        switch (part) {
            case CanvasOverlay.TOOL_GROUP -> {
                g.outline(x + 2, y + 2, 10, 8, c);
                g.fill(x + 5, y + 5, x + 9, y + 7, c);
            }
            case CanvasOverlay.TOOL_LEFT -> {
                g.fill(x + 3, y + 2, x + 4, y + 10, c);
                g.fill(x + 5, y + 3, x + 11, y + 5, c);
                g.fill(x + 5, y + 7, x + 9, y + 9, c);
            }
            case CanvasOverlay.TOOL_TOP -> {
                g.fill(x + 2, y + 3, x + 12, y + 4, c);
                g.fill(x + 3, y + 5, x + 5, y + 10, c);
                g.fill(x + 7, y + 5, x + 9, y + 8, c);
            }
            case CanvasOverlay.TOOL_SPREAD_H -> {
                g.fill(x + 2, y + 2, x + 3, y + 10, c);
                g.fill(x + 11, y + 2, x + 12, y + 10, c);
                g.fill(x + 6, y + 3, x + 8, y + 9, c);
            }
            case CanvasOverlay.TOOL_SPREAD_V -> {
                g.fill(x + 2, y + 2, x + 12, y + 3, c);
                g.fill(x + 2, y + 9, x + 12, y + 10, c);
                g.fill(x + 3, y + 5, x + 11, y + 7, c);
            }
            case CanvasOverlay.TOOL_NOTE -> {
                // A note with a folded corner and two lines of text.
                g.outline(x + 3, y + 1, 8, 10, c);
                g.fill(x + 9, y + 1, x + 11, y + 3, CANVAS);
                g.fill(x + 9, y + 2, x + 10, y + 3, c);
                g.fill(x + 5, y + 4, x + 9, y + 5, c);
                g.fill(x + 5, y + 7, x + 9, y + 8, c);
            }
            case CanvasOverlay.TOOL_SUBRULE -> {
                // Three small nodes folding into one box.
                g.outline(x + 6, y + 2, 7, 8, c);
                g.fill(x + 8, y + 4, x + 11, y + 8, c);
                g.fill(x + 1, y + 3, x + 4, y + 5, c);
                g.fill(x + 1, y + 7, x + 4, y + 9, c);
                g.fill(x + 4, y + 4, x + 6, y + 5, c);
                g.fill(x + 4, y + 7, x + 6, y + 8, c);
            }
            default -> {
                g.fill(x + 2, y + 5, x + 5, y + 8, c);
                g.fill(x + 9, y + 2, x + 12, y + 5, c);
                g.fill(x + 9, y + 7, x + 12, y + 10, c);
                g.fill(x + 5, y + 6, x + 7, y + 7, c);
                g.fill(x + 7, y + 3, x + 8, y + 9, c);
                g.fill(x + 8, y + 3, x + 9, y + 4, c);
                g.fill(x + 8, y + 8, x + 9, y + 9, c);
            }
        }
    }

    private void drawMap(GuiGraphicsExtractor graphics) {
        EditorGraph<K> current = graph;
        if (current == null) {
            return;
        }
        LayoutCheck.Box box = mapBox();
        graphics.fill(box.x() - 1, box.y() - 1, box.x() + box.width() + 1, box.y() + box.height() + 1,
                AccentFrame.outline());
        graphics.fill(box.x(), box.y(), box.x() + box.width(), box.y() + box.height(), AccentFrame.slot());
        CanvasOverlay.Map map = mapping(box);
        int left = box.x() + 1;
        int top = box.y() + 1;
        graphics.enableScissor(left, top, box.x() + box.width() - 1, box.y() + box.height() - 1);
        for (LogicNode<K> node : current.nodes()) {
            int x0 = left + (int) Math.floor(map.toMapX(node.x()));
            int y0 = top + (int) Math.floor(map.toMapY(node.y()));
            int x1 = left + (int) Math.ceil(map.toMapX(node.x() + width(node)));
            int y1 = top + (int) Math.ceil(map.toMapY(node.y() + height(node)));
            graphics.fill(x0, y0, Math.max(x1, x0 + 2), Math.max(y1, y0 + 2),
                    NodeArt.categoryColour(NodeLook.category(node.type())));
        }
        int vx = left + (int) Math.round(map.toMapX(view.scrollX()));
        int vy = top + (int) Math.round(map.toMapY(view.scrollY()));
        int vw = Math.max(3, (int) Math.round(view.visibleWidth() * map.scale()));
        int vh = Math.max(3, (int) Math.round(view.visibleHeight() * map.scale()));
        graphics.outline(vx, vy, vw, vh, AccentFrame.accent());
        graphics.disableScissor();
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
            case MAP -> moveToMap(ux, uy);
            case SCRUB -> {
                long run = stripAt(ux, uy);
                if (run != STRIP_MISS) {
                    pickRun(run);
                }
            }
            case NOTE -> moveNote(ux, uy);
            case POINT -> movePoint(ux, uy);
            case BOX -> {
                boxX1 = view.canvasX(ux);
                boxY1 = view.canvasY(uy);
            }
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
        LogicNode<K> reference = current.node(dragNode);
        if (reference == null) {
            return;
        }
        if (!CanvasEdits.drag(current, dragIds, x - reference.x(), y - reference.y(), dragBefore, host::moved)) {
            return;
        }
        dragBefore = null;
        for (int id : dragIds) {
            LogicNode<K> moved = current.node(id);
            if (moved != null) {
                byId.put(id, moved);
            }
        }
    }

    /** Ends a drag at ({@code ux}, {@code uy}); whether one was under way. */
    public boolean mouseReleased(double ux, double uy) {
        Drag ended = drag;
        drag = Drag.NONE;
        switch (ended) {
            case NODE, NOTE -> {
                dragBefore = null;
                updateBounds();
            }
            case POINT -> dragBefore = null;
            case WIRE -> dropWire(ux, uy);
            case PALETTE -> dropPalette(ux, uy);
            case BOX -> finishBox();
            default -> {
            }
        }
        return ended != Drag.NONE;
    }

    /** Selects the nodes the box covers (added to the selection when shift was held). */
    private void finishBox() {
        EditorGraph<K> current = graph;
        double x0 = Math.min(boxX0, boxX1);
        double x1 = Math.max(boxX0, boxX1);
        double y0 = Math.min(boxY0, boxY1);
        double y1 = Math.max(boxY0, boxY1);
        if (current == null || (x1 - x0 < 3 && y1 - y0 < 3)) {
            return;
        }
        if (!boxAdditive) {
            selection.clear();
        }
        for (LogicNode<K> node : current.nodes()) {
            if (!collapsedOf.containsKey(node.id()) && node.x() < x1 && node.x() + width(node) > x0 && node.y() < y1
                    && node.y() + height(node) > y0) {
                selection.add(node.id());
            }
        }
        selectedGroup = -1;
        updatePrimary();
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
            if (collapsedOf.containsKey(node.id())) {
                continue;
            }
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
            // Dropped on empty space: the quick-add search offers the nodes that take the wire, to place here.
            pending = true;
            wireX = cx;
            wireY = cy;
            if (host.editable()) {
                openQuick(Palette.compatible(NodeLook.portType(wireType), wireFromOutput), true,
                        NodeArt.portColour(wireType), cx, cy, ux, uy);
            }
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
        long subRule = paletteSubRule;
        paletteType = null;
        paletteSubRule = 0;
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
            x = view.scrollX() + view.visibleWidth() / 2 - width(type) / 2;
            y = view.scrollY() + view.visibleHeight() / 3;
        } else {
            return;
        }
        if (subRule != 0) {
            addSubRule(current, subRule, NodeLayout.snap(x), NodeLayout.snap(y));
            return;
        }
        addNode(current, type, NodeLayout.snap(x), NodeLayout.snap(y));
    }

    /** Places a node running known sub-rule {@code id}. */
    private void addSubRule(EditorGraph<K> current, long id, int x, int y) {
        int maxNodes = host.maxNodes();
        if (current.size() >= maxNodes) {
            flash(Component.translatable(EditorLang.FULL, maxNodes), StatusPalette.bad());
            return;
        }
        boolean joining = pending;
        pending = false;
        Optional<String> port = joining
                ? current.subRule(id)
                        .flatMap(rule -> Palette.joinPort(NodeTypes.SUBRULE, SubRules.callSettings(rule),
                                NodeLook.portType(wireType), wireFromOutput))
                : Optional.empty();
        int[] added = {-1};
        host.change(g -> {
            added[0] = g.addSubRule(id, x, y);
            if (added[0] >= 0 && port.isPresent()) {
                if (wireFromOutput) {
                    g.connect(wireNode, wirePort, added[0], port.get());
                } else {
                    g.connect(added[0], port.get(), wireNode, wirePort);
                }
            }
            return added[0] >= 0;
        });
        if (added[0] >= 0) {
            select(added[0]);
        }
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

    /**
     * Over the canvas the wheel zooms around the pointer (one level per notch; a smooth wheel adds up) and a sideways
     * wheel pans; over the quick-add list it scrolls the list.
     */
    public boolean scrollView(double ux, double uy, double scrollX, double scrollY) {
        if (quick.contains(ux, uy)) {
            quick.scrolled(scrollY);
            return true;
        }
        if (view.contains(ux, uy)) {
            if (scrollX != 0) {
                view.drag(scrollX * GRID, 0);
            }
            zoomRest += scrollY;
            int steps = (int) zoomRest;
            if (steps != 0) {
                zoomRest -= steps;
                zoomBy(steps, ux, uy);
            }
            return true;
        }
        return false;
    }

    /** Drops a wire that waits for a palette pick; false when none waited. */
    public boolean cancelPending() {
        quick.close();
        if (pending) {
            pending = false;
            return true;
        }
        return false;
    }
}
