package dev.silencebound.maxtech.lib.client.tooltip;

import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The portrait mobs kept for one level: one per type, made on first use. A type that cannot be made (the factory
 * returns null or throws, a missing class included) is remembered as broken and not tried again. Asking with another
 * level, or {@link #clear()} on logout, drops everything, so no mob outlives its level. Generic so the bookkeeping is
 * testable without a game. Render thread only.
 *
 * @param <T>
 *            the mob type
 * @param <L>
 *            the level
 * @param <M>
 *            the mob
 */
final class PortraitMobs<T, L, M> {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Makes the mob of a type in a level; null when the type has none to draw. */
    interface Factory<T, L, M> {
        @Nullable
        M make(T type, L level);
    }

    private final Factory<T, L, M> factory;
    private final Map<T, M> mobs = new HashMap<>();
    private final Set<T> broken = new HashSet<>();
    private @Nullable L level;

    PortraitMobs(Factory<T, L, M> factory) {
        this.factory = factory;
    }

    /** The kept mob of {@code type} in {@code current}, made on first use; null when there is none to draw. */
    // Identity on purpose: a new level is a new object, and its mobs must not outlive the old one.
    @SuppressWarnings("ReferenceEquality")
    @Nullable
    M get(T type, @Nullable L current) {
        if (current != level) {
            clear();
            level = current;
        }
        if (current == null || broken.contains(type)) {
            return null;
        }
        M mob = mobs.get(type);
        if (mob != null) {
            return mob;
        }
        M made;
        try {
            made = factory.make(type, current);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("Can't make a {} for a tooltip portrait; showing its item instead", type, e);
            made = null;
        }
        if (made == null) {
            broken.add(type);
            return null;
        }
        mobs.put(type, made);
        return made;
    }

    /** Stops drawing {@code type} as a mob, after its renderer threw. */
    void markBroken(T type) {
        broken.add(type);
        mobs.remove(type);
    }

    /** Drops every kept mob and the level they belong to. */
    void clear() {
        mobs.clear();
        broken.clear();
        level = null;
    }
}
