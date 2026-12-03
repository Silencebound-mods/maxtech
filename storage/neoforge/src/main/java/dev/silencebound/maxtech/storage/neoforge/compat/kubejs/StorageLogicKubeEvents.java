package dev.silencebound.maxtech.storage.neoforge.compat.kubejs;

import dev.silencebound.maxtech.storage.logic.nodes.ActionHost;
import dev.latvian.mods.kubejs.event.EventGroup;
import dev.latvian.mods.kubejs.event.EventHandler;
import dev.latvian.mods.kubejs.event.KubeEvent;
import dev.latvian.mods.kubejs.script.ScriptType;
import dev.silencebound.maxtech.lib.logic.LogicContext;
import dev.silencebound.maxtech.lib.neoforge.compat.kubejs.LogicKubeEvents;
import dev.silencebound.maxtech.storage.logic.controller.LogicEvents;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Storage's events in Lib's {@code MaxtechLogicEvents} KubeJS group ({@link LogicKubeEvents}, which holds
 * {@code registerNodeTypes}; guide page {@code logic_scripts.md}):
 * <ul>
 * <li>{@code notice} (server): a notify node posted a notice ({@link NoticeEvent}).</li>
 * <li>{@code ruleRan} (server): a rule ran ({@link RuleRanEvent}).</li>
 * </ul>
 * The server events are read-only and come after the fact; they carry plain values (the dimension's id, an immutable
 * position, names and numbers), never the live level, so a listener can't change the world through them. A script error
 * in a listener is logged by KubeJS (or here) and never stops the controller.
 */
public final class StorageLogicKubeEvents {
    /** Lib's group; loading this class adds Storage's handlers to it. */
    static final EventGroup GROUP = LogicKubeEvents.GROUP;
    static final EventHandler NOTICE = GROUP.server("notice", () -> NoticeEvent.class);
    static final EventHandler RULE_RAN = GROUP.server("ruleRan", () -> RuleRanEvent.class);

    private StorageLogicKubeEvents() {
    }

    /** The listener {@link LogicEvents} calls; posts only when a script listens. */
    static final class Listener implements LogicEvents.Listener {
        @Override
        public boolean wantsRuns() {
            return RULE_RAN.hasListeners();
        }

        @Override
        public void ruleRan(ServerLevel level, BlockPos pos, String rule, int index, int cost, int actions,
                boolean simulated, long gameTime) {
            post(RULE_RAN, new RuleRanEvent(level, pos, rule, index, cost, actions, simulated, gameTime));
        }

        @Override
        public void notice(ServerLevel level, BlockPos pos, String rule, String text, int channels, UUID team) {
            if (NOTICE.hasListeners()) {
                post(NOTICE, new NoticeEvent(level, pos, rule, text, channels, team));
            }
        }

        private static void post(EventHandler handler, KubeEvent event) {
            try {
                handler.post(ScriptType.SERVER, event);
            } catch (RuntimeException e) {
                // A broken listener script must never stop a controller.
                ScriptType.SERVER.console.error("A MaxtechLogicEvents listener failed", e);
            }
        }
    }

    /** {@code MaxtechLogicEvents.notice}: a notify node posted a notice. Read-only. */
    public static final class NoticeEvent implements KubeEvent {
        private final String dimension;
        private final BlockPos pos;
        private final String rule;
        private final String text;
        private final int channels;
        private final UUID team;

        NoticeEvent(ServerLevel level, BlockPos pos, String rule, String text, int channels, UUID team) {
            this.dimension = level.dimension().location().toString();
            this.pos = pos;
            this.rule = rule;
            this.text = text;
            this.channels = channels;
            this.team = team;
        }

        /** The id of the logic controller's dimension, such as {@code minecraft:overworld}. */
        public String getDimension() {
            return dimension;
        }

        /** The logic controller's position. */
        public BlockPos getPos() {
            return pos;
        }

        /** The name of the rule (graph) whose notify node posted it. */
        public String getRule() {
            return rule;
        }

        /** The notice's text as the player wrote it (display markup included). */
        public String getText() {
            return text;
        }

        public boolean isLog() {
            return (channels & ActionHost.CHANNEL_LOG) != 0;
        }

        public boolean isToast() {
            return (channels & ActionHost.CHANNEL_TOAST) != 0;
        }

        public boolean isChat() {
            return (channels & ActionHost.CHANNEL_CHAT) != 0;
        }

        public boolean isDisplays() {
            return (channels & ActionHost.CHANNEL_DISPLAYS) != 0;
        }

        /** The team the notice went to: an FTB party, or the owner's own team id when alone. */
        public UUID getTeam() {
            return team;
        }
    }

    /** {@code MaxtechLogicEvents.ruleRan}: a rule ran. Read-only. */
    public static final class RuleRanEvent implements KubeEvent {
        private final String dimension;
        private final BlockPos pos;
        private final String rule;
        private final int index;
        private final int cost;
        private final int actions;
        private final boolean simulated;
        private final long gameTime;

        RuleRanEvent(ServerLevel level, BlockPos pos, String rule, int index, int cost, int actions, boolean simulated,
                long gameTime) {
            this.dimension = level.dimension().location().toString();
            this.pos = pos;
            this.rule = rule;
            this.index = index;
            this.cost = cost;
            this.actions = actions;
            this.simulated = simulated;
            this.gameTime = gameTime;
        }

        /** The id of the logic controller's dimension. */
        public String getDimension() {
            return dimension;
        }

        public BlockPos getPos() {
            return pos;
        }

        /** The rule's name. */
        public String getRule() {
            return rule;
        }

        /** The rule's row in the controller, from 0. */
        public int getIndex() {
            return index;
        }

        /** Checks of the team budget the run cost. */
        public int getCost() {
            return cost;
        }

        /** Actions the run asked for. */
        public int getActions() {
            return actions;
        }

        /** Whether the rule simulates, so its actions were only recorded. */
        public boolean isSimulated() {
            return simulated;
        }

        public long getGameTime() {
            return gameTime;
        }
    }
}
