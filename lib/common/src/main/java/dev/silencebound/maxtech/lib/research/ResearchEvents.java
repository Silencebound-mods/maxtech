package dev.silencebound.maxtech.lib.research;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchListener;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.TreeSpec;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

/**
 * Research completions of every tree for optional mods (KubeJS's {@code researchCompleted}, FTB Quests tasks): one
 * {@link ResearchListener} per tree, added when tree registration closes, hands each completion to the listeners added
 * here. No listener, no work beyond an empty list check. Server thread.
 */
public final class ResearchEvents {
    /** Told after a team completed an entry, by any option, a skip token, a command or a quest reward. */
    @FunctionalInterface
    public interface Listener {
        void completed(ResourceLocation tree, ResourceLocation entry, UUID team);
    }

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static final ResearchListener FORWARD = ResearchEvents::forward;

    private ResearchEvents() {
    }

    /** Adds {@code listener}; adding one twice adds it once. Mod construction, or the server thread in tests. */
    public static void addListener(Listener listener) {
        if (!LISTENERS.contains(listener)) {
            LISTENERS.add(listener);
        }
    }

    /** Removes {@code listener}; whether it was added. */
    public static boolean removeListener(Listener listener) {
        return LISTENERS.remove(listener);
    }

    /** Watches {@code tree}; the loader calls it once per tree when registration closes. */
    public static void watch(TreeSpec tree) {
        Research.addListener(tree, FORWARD);
    }

    private static void forward(ResearchState team, ResearchTree.Entry entry) {
        if (LISTENERS.isEmpty()) {
            return;
        }
        ResourceLocation tree = team.tree().id();
        for (Listener listener : LISTENERS) {
            try {
                listener.completed(tree, entry.id(), team.team());
            } catch (RuntimeException e) {
                // A broken script or quest hook must not stop the completion that is already done.
                LOGGER.error("Research listener {} failed for {} of team {}", listener, entry.id(), team.team(), e);
            }
        }
    }
}
