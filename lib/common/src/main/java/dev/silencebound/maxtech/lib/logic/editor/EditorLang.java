package dev.silencebound.maxtech.lib.logic.editor;

import dev.silencebound.maxtech.lib.logic.LogicLang;

/**
 * The lang keys and English text of the node editor canvas ({@code lib.client.logic}): palette, wires, ports and the
 * why line. The keys keep the {@code gui.maxtech_storage.logic_editor.} prefix the editor had in Storage, so
 * translations and resource packs keep working; they reach datagen through {@link LogicLang#english()}. Plain
 * constants, safe on any side.
 */
public final class EditorLang {
    public static final String PALETTE_PICK = key("palette_pick", "Pick a node for the wire");
    public static final String PALETTE_COMMON = key("palette_common", "Nodes: Common");
    public static final String PALETTE_ALL = key("palette_all", "Nodes: All");
    public static final String SHOW_ALL = key("show_all", "Click to show every node");
    public static final String SHOW_COMMON = key("show_common", "Click to show only the common nodes");
    public static final String TAKES_NO = key("takes_no", "takes no %s");
    public static final String GIVES_NO = key("gives_no", "gives no %s");
    public static final String FULL = key("full", "A graph holds at most %s nodes");
    public static final String SAME_NODE = key("same_node", "A node can't feed itself");
    public static final String PORT = key("port", "%s (%s)");
    public static final String VALUE_YES = key("yes", "yes");
    public static final String VALUE_NO = key("no", "no");
    public static final String FIRED = key("fired", "fired in the last run");
    public static final String NOT_FIRED = key("not_fired", "did not fire in the last run");
    public static final String HELP = key("help",
            "Drag from a port to wire; drop on empty space to pick a node. Del deletes, Ctrl+Z undoes.");
    public static final String PINNED_MARK = key("pinned_mark", "Pinned to the controller screen");

    public static final String QUICK_SEARCH = key("quick_search", "Search nodes");
    public static final String QUICK_NONE = key("quick_none", "No node matches");
    public static final String ZOOM_IN = key("zoom_in", "Zoom in");
    public static final String ZOOM_OUT = key("zoom_out", "Zoom out");
    public static final String ZOOM_RESET = key("zoom_reset", "Click to reset the zoom");
    public static final String ZOOM_FIT_LABEL = key("zoom_fit_label", "Fit");
    public static final String ZOOM_FIT = key("zoom_fit", "Fit the whole rule in view");

    public static final String GROUP_DEFAULT = key("group_default", "Group");
    public static final String GROUP_TIP = key("group_tip",
            "Drag to move the group. Double-click to rename; the arrow folds it, the square changes its colour. Del removes the frame.");
    public static final String TOOL_GROUP = key("tool_group", "Group the selected nodes in a titled frame");
    public static final String TOOL_LEFT = key("tool_left", "Align the selected nodes to the left");
    public static final String TOOL_TOP = key("tool_top", "Align the selected nodes to the top");
    public static final String TOOL_SPREAD_H = key("tool_spread_h", "Space the selected nodes evenly across");
    public static final String TOOL_SPREAD_V = key("tool_spread_v", "Space the selected nodes evenly down");
    public static final String TOOL_TIDY = key("tool_tidy",
            "Tidy into columns, left to right (the selection, or the whole rule)");
    // Sub-rules (canvas batch 2).
    public static final String TOOL_SUBRULE = key("tool_subrule",
            "Make the selected nodes a sub-rule: one node whose ports are the wires crossing the selection");
    // Sticky notes and reroute points (canvas batch 3).
    public static final String TOOL_NOTE = key("tool_note",
            "Add a sticky note. Double-click a note to edit it, drag to move it, Del removes it. Double-click a wire to bend it; drag the point, double-click it to remove.");
    public static final String SUBRULE_DEFAULT = key("subrule_default", "Sub-rule %s");
    public static final String SUBRULE_MADE = key("subrule_made", "Made a sub-rule; double-click it to see inside");
    public static final String SUBRULES = key("subrules", "Sub-rules");
    public static final String SUBRULE_PORTS = key("subrule_ports", "This sub-rule");
    public static final String SUBRULE_ROOT = key("subrule_root", "Rule");
    public static final String SUBRULE_CRUMB = key("subrule_crumb", "Back out to here");
    public static final String SUBRULE_RENAME = key("subrule_rename",
            "Click to rename this sub-rule; the new name shows in every rule on the network that uses it");
    public static final String SUBRULE_SHARED = key("subrule_shared",
            "Changes inside reach every rule on this network that uses this sub-rule when you save");
    // Debugging on the canvas (canvas batch 3).
    public static final String REPLAY_LIVE = key("replay_live", "Live");
    public static final String REPLAY_PAUSED = key("replay_paused", "Paused");
    public static final String REPLAY_LIVE_TIP = key("replay_live_tip", "Show the rule as it is now");
    public static final String REPLAY_PAUSED_TIP = key("replay_paused_tip",
            "The rule is paused: it takes no actions until someone resumes it");
    public static final String REPLAY_RUN_TIP = key("replay_run_tip",
            "Run %s: show its values and the nodes it evaluated. Drag along the runs to scrub.");

    private EditorLang() {
    }

    /** Loads the class so its keys are declared. */
    public static void init() {
    }

    private static String key(String path, String english) {
        return LogicLang.declare("gui." + LogicLang.CORE_NAMESPACE + ".logic_editor." + path, english);
    }
}
