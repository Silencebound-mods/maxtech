package dev.silencebound.maxtech.lib.neoforge.compat.kubejs;

import dev.latvian.mods.kubejs.event.EventGroup;
import dev.latvian.mods.kubejs.event.EventHandler;
import dev.latvian.mods.kubejs.event.KubeEvent;
import dev.latvian.mods.kubejs.script.ScriptType;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

/**
 * The {@code MaxtechLibEvents} KubeJS group: {@code researchCompleted} (server), after a team completed a research
 * entry by any option, a skip token, a command or a quest reward. Read-only; it carries ids, never live objects. Fed by
 * {@link dev.silencebound.maxtech.lib.research.ResearchEvents}; nothing is built while no script listens.
 */
public final class LibKubeEvents {
    static final EventGroup GROUP = EventGroup.of("MaxtechLibEvents");
    static final EventHandler RESEARCH_COMPLETED = GROUP.server("researchCompleted",
            () -> ResearchCompletedEvent.class);

    private LibKubeEvents() {
    }

    static void researchCompleted(ResourceLocation tree, ResourceLocation entry, UUID team) {
        if (!RESEARCH_COMPLETED.hasListeners()) {
            return;
        }
        try {
            RESEARCH_COMPLETED.post(ScriptType.SERVER, new ResearchCompletedEvent(tree, entry, team));
        } catch (RuntimeException e) {
            // A broken listener script must not undo or stop the completion.
            ScriptType.SERVER.console.error("A MaxtechLibEvents listener failed", e);
        }
    }

    /** {@code MaxtechLibEvents.researchCompleted}. Read-only. */
    public static final class ResearchCompletedEvent implements KubeEvent {
        private final String tree;
        private final String entry;
        private final UUID team;

        ResearchCompletedEvent(ResourceLocation tree, ResourceLocation entry, UUID team) {
            this.tree = tree.toString();
            this.entry = entry.toString();
            this.team = team;
        }

        /** The research tree's id, such as {@code maxtech_storage:research}. */
        public String getTree() {
            return tree;
        }

        /** The completed entry's id. */
        public String getEntry() {
            return entry;
        }

        /** The Lib team that completed it (a solo team id for a player on their own). */
        public UUID getTeam() {
            return team;
        }
    }
}
