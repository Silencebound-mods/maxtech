package dev.silencebound.maxtech.lib.level;

import dev.silencebound.maxtech.lib.platform.LifecycleEvents;
import dev.silencebound.maxtech.lib.platform.Platform;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * Lib's state per server level, in one place: each user holds a {@link Slot}, whose value for a level is made on first
 * use and dropped when that level unloads ({@code LevelEvent.Unload}, which also fires for every level when the server
 * stops) or, for anything left, when the server stops. State an api class keeps itself is dropped through
 * {@link #external}. Drops run in registration order and must not read another user's state. Server thread only; a
 * lookup is one identity-map read and one array read and allocates nothing.
 */
public final class LevelState {
    private static final Reference2ObjectOpenHashMap<ServerLevel, @Nullable Object[]> LEVELS = new Reference2ObjectOpenHashMap<>();
    private static final ObjectArrayList<Slot<?>> SLOTS = new ObjectArrayList<>();
    private static final ObjectArrayList<External> EXTERNALS = new ObjectArrayList<>();
    private static boolean bootstrapped;

    private LevelState() {
    }

    /** Hooks level unload and server stop; called once from Lib's init, before any user's own hooks. */
    public static void bootstrap() {
        if (bootstrapped) {
            return;
        }
        bootstrapped = true;
        LifecycleEvents lifecycle = Platform.get().lifecycle();
        lifecycle.onServerLevelUnloaded(LevelState::unload);
        lifecycle.onServerStopped(LevelState::clear);
    }

    /** A slot whose value is made by {@code factory} on first use in a level and simply forgotten when it goes. */
    public static <T> Slot<T> slot(Function<ServerLevel, T> factory) {
        return slot(factory, value -> {
        });
    }

    /** A slot whose value is made by {@code factory} and handed to {@code onDrop} when its level goes. */
    public static <T> Slot<T> slot(Function<ServerLevel, T> factory, Consumer<T> onDrop) {
        Slot<T> slot = new Slot<>(SLOTS.size(), factory, onDrop);
        SLOTS.add(slot);
        return slot;
    }

    /**
     * Per-level state an api class keeps in its own map: {@code onUnload} drops one level's, {@code onStop} the rest
     * when the server stops.
     */
    public static void external(Consumer<ServerLevel> onUnload, Consumer<MinecraftServer> onStop) {
        EXTERNALS.add(new External(onUnload, onStop));
    }

    /** Whether any slot holds a value for {@code level}; for tests. */
    public static boolean tracks(ServerLevel level) {
        return LEVELS.containsKey(level);
    }

    /** Drops every slot's value for {@code level} and the external state; the level unloads. */
    static void unload(ServerLevel level) {
        @Nullable
        Object[] values = LEVELS.remove(level);
        if (values != null) {
            drop(values);
        }
        for (int i = 0; i < EXTERNALS.size(); i++) {
            EXTERNALS.get(i).onUnload.accept(level);
        }
    }

    private static void clear(MinecraftServer server) {
        ObjectArrayList<@Nullable Object[]> left = new ObjectArrayList<>(LEVELS.values());
        LEVELS.clear();
        for (int i = 0; i < left.size(); i++) {
            drop(left.get(i));
        }
        for (int i = 0; i < EXTERNALS.size(); i++) {
            EXTERNALS.get(i).onStop.accept(server);
        }
    }

    private static void drop(@Nullable Object[] values) {
        for (int i = 0; i < values.length; i++) {
            Object value = values[i];
            if (value != null) {
                SLOTS.get(i).drop(value);
            }
        }
    }

    private static void store(ServerLevel level, int index, Object value) {
        @Nullable
        Object[] values = LEVELS.get(level);
        if (values == null || index >= values.length) {
            @Nullable
            Object[] grown = new Object[Math.max(SLOTS.size(), index + 1)];
            if (values != null) {
                System.arraycopy(values, 0, grown, 0, values.length);
            }
            values = grown;
            LEVELS.put(level, values);
        }
        values[index] = value;
    }

    /**
     * One user's value per level; see {@link LevelState}. The unchecked casts are safe: only this slot writes its index
     * of a level's array, always with a {@code T}.
     */
    public static final class Slot<T> {
        private final int index;
        private final Function<ServerLevel, T> factory;
        private final Consumer<T> onDrop;

        private Slot(int index, Function<ServerLevel, T> factory, Consumer<T> onDrop) {
            this.index = index;
            this.factory = factory;
            this.onDrop = onDrop;
        }

        /** The value of {@code level}, made on first use. */
        public T get(ServerLevel level) {
            T value = getIfPresent(level);
            if (value != null) {
                return value;
            }
            // The factory may make other slots' values of the same level, so store reads the level's array afterwards.
            value = factory.apply(level);
            store(level, index, value);
            return value;
        }

        /** The value of {@code level} if one was made, without making it. */
        @SuppressWarnings("unchecked")
        public @Nullable T getIfPresent(ServerLevel level) {
            @Nullable
            Object[] values = LEVELS.get(level);
            return values != null && index < values.length ? (T) values[index] : null;
        }

        /** Replaces the value of {@code level}, without dropping the old one. */
        public void set(ServerLevel level, T value) {
            store(level, index, value);
        }

        /** Runs {@code action} on the value of every level that has one. Not for hot paths. */
        @SuppressWarnings("unchecked")
        public void forEach(Consumer<T> action) {
            for (@Nullable
            Object[] values : LEVELS.values()) {
                if (index < values.length && values[index] != null) {
                    action.accept((T) values[index]);
                }
            }
        }

        @SuppressWarnings("unchecked")
        private void drop(Object value) {
            onDrop.accept((T) value);
        }
    }

    private record External(Consumer<ServerLevel> onUnload, Consumer<MinecraftServer> onStop) {
    }
}
