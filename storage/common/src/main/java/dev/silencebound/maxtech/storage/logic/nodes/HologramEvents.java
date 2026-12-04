package dev.silencebound.maxtech.storage.logic.nodes;

import static dev.silencebound.maxtech.lib.logic.NodeTypes.DEVICE_LABEL;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.IN_LABEL;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.LABEL_NAME;
import static dev.silencebound.maxtech.lib.logic.NodeTypes.NETWORK_LABEL;
import static dev.silencebound.maxtech.lib.logic.PortType.EVENT;
import static dev.silencebound.maxtech.lib.logic.PortType.NUMBER;
import static dev.silencebound.maxtech.lib.logic.PortType.YES_NO;

import dev.silencebound.maxtech.lib.api.logic.LogicWatch;
import dev.silencebound.maxtech.lib.api.logic.NodeBehaviour;
import dev.silencebound.maxtech.lib.api.logic.NodeContext;
import dev.silencebound.maxtech.lib.logic.NodeCategory;
import dev.silencebound.maxtech.lib.logic.NodeHints;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Port;
import java.util.List;

/**
 * Logic events from hologram projectors (owner 2026-12-04, {@code holograms-logic.html}): a player with access pressed
 * a button panel, and a player came within a projector's "Player near" range or left it. Both are about the
 * controller's own network only. The click is a signal the network passes on ({@link StorageWatch#HOLOGRAM_CLICKED});
 * the players near a projector are a value the controller looks at on its player timer, only while a rule watches it
 * ({@link StorageWatch#HOLOGRAM_PLAYERS}), and the node fires once per change between nobody and somebody.
 */
public final class HologramEvents {
    public static final String CLICKED = "clicked";
    public static final String CAME = "came";
    public static final String LEFT = "left";
    public static final String NEAR = "near";
    public static final String PLAYERS = "players";

    /** Fires when a player with access presses a labelled hologram button (any button when no label is set). */
    public static final NodeType HOLOGRAM_CLICKED = NodeTypes.registerHosted("hologram_clicked", "Hologram clicked",
            NodeCategory.EVENTS, List.of(IN_LABEL), List.of(Port.output(CLICKED, EVENT, "Clicked")),
            List.of(NETWORK_LABEL), 1, 0, false,
            List.of(LogicWatch.of(StorageWatch.HOLOGRAM_CLICKED).label(LABEL_NAME)), context -> {
                if (context.signalled(0)) {
                    context.fire(CLICKED);
                }
            }, NodeHints.NONE);
    /**
     * Players within the "Player near" range a labelled projector sets: fires "came" when the first one comes and
     * "left" when the last one leaves. The first look after a rule starts only sets "near" and "players".
     */
    public static final NodeType PLAYER_NEAR = NodeTypes.registerHosted("hologram_player_near", "Player near projector",
            NodeCategory.EVENTS, List.of(IN_LABEL),
            List.of(Port.output(CAME, EVENT, "A player came"), Port.output(LEFT, EVENT, "A player left"),
                    Port.output(NEAR, YES_NO, "Anyone near"), Port.output(PLAYERS, NUMBER, "Players")),
            List.of(DEVICE_LABEL), 1, 1, false, List.of(LogicWatch.of(StorageWatch.HOLOGRAM_PLAYERS).label(LABEL_NAME)),
            new NodeBehaviour() {
                @Override
                public void evaluate(NodeContext context) {
                    playerNear(context);
                }
            }, NodeHints.NONE);

    static {
        NodeTypes.describeHosted(HOLOGRAM_CLICKED, "Fires when a player with access clicks a labelled hologram button.",
                "when hologram {label} is clicked");
        NodeTypes.describeHosted(PLAYER_NEAR,
                "Fires when a player comes within a labelled hologram projector's Player near range, or leaves it.",
                "when a player comes near hologram {label}");
    }

    private HologramEvents() {
    }

    /** Loads the class, which registers the node types; during mod construction, with {@link StorageNodes#init}. */
    public static void init() {
    }

    /**
     * Memory slot 0 holds the last count plus one (0 before the first look), so "came" and "left" fire once per change
     * between nobody and somebody, never on the first look.
     */
    private static void playerNear(NodeContext context) {
        long players = Math.max(0, context.watched(0));
        long last = context.memory(0);
        boolean near = players > 0;
        if (last != 0 && near != last > 1) {
            context.fire(near ? CAME : LEFT);
        }
        context.setMemory(0, players + 1);
        context.setYes(NEAR, near);
        context.setNumber(PLAYERS, players);
    }
}
