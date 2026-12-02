package dev.silencebound.maxtech.storage.port;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import dev.silencebound.maxtech.lib.platform.CachedBlockLookup;
import dev.silencebound.maxtech.lib.platform.ResourceLookup;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.platform.Platform;
import it.unimi.dsi.fastutil.objects.Object2ByteOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * A port's lanes to the faced block for every registered resource type besides items and fluids (which keep their own
 * handlers in {@link PortWorker}) and energy (Lib's energy api): one per type with a transfer bridge
 * ({@code Platform.transfer().kind}), such as Mekanism's chemicals. Each lane holds the type's cached handler lookup,
 * its rate credit and where its next import looks first. The lanes are built once per port; the types and their lookups
 * once per game, after the types are frozen. Server thread only.
 */
final class PortResources {
    private static final Lane<?>[] NONE = new Lane<?>[0];
    /** The bridged types and their lookups, once the types are frozen; null before. */
    private static @Nullable List<Bridged<?>> bridged;

    private Lane<?>[] lanes = NONE;
    /** Each lane by its type's {@link ResourceType#index()}; null where there is none. */
    private @Nullable Lane<?>[] byIndex = NONE;

    /** Caches the faced block's handlers of every bridged type, as {@link PortWorker#start} does for items. */
    void start(ServerLevel level, BlockPos target, Direction side, BooleanSupplier loaded, Runnable onInvalidate) {
        List<Bridged<?>> kinds = kinds();
        if (kinds.isEmpty()) {
            return;
        }
        Lane<?>[] built = new Lane<?>[kinds.size()];
        int max = 0;
        for (int i = 0; i < built.length; i++) {
            built[i] = kinds.get(i).lane(level, target, side, loaded, onInvalidate);
            max = Math.max(max, built[i].kind.index());
        }
        @Nullable
        Lane<?>[] indexed = new Lane<?>[max + 1];
        for (Lane<?> lane : built) {
            indexed[lane.kind.index()] = lane;
        }
        lanes = built;
        byIndex = indexed;
    }

    /** How many lanes there are. */
    int size() {
        return lanes.length;
    }

    Lane<?> lane(int i) {
        return lanes[i];
    }

    /** The lane of {@code kind}, or null when the port has none (items, fluids, energy, or no bridge). */
    @Nullable
    Lane<?> lane(ResourceType<?> kind) {
        int index = kind.index();
        @Nullable
        Lane<?>[] indexed = byIndex;
        return index >= 0 && index < indexed.length ? indexed[index] : null;
    }

    private static List<Bridged<?>> kinds() {
        List<Bridged<?>> known = bridged;
        if (known != null) {
            return known;
        }
        List<Bridged<?>> found = new ArrayList<>();
        int count = ResourceTypes.count();
        for (int i = 0; i < count; i++) {
            add(found, ResourceTypes.byIndex(i));
        }
        // Before the types are frozen another mod may still add one: look again next time.
        if (ResourceTypes.isFrozen()) {
            bridged = List.copyOf(found);
        }
        return found;
    }

    private static <K> void add(List<Bridged<?>> found, ResourceType<K> kind) {
        if (kind == ResourceTypes.ITEM || kind == ResourceTypes.FLUID || kind == ResourceTypes.ENERGY
                || kind == UnknownResource.TYPE) {
            return;
        }
        Optional<ResourceLookup<K>> lookup = Platform.get().transfer().kind(kind);
        lookup.ifPresent(each -> found.add(new Bridged<>(kind, each)));
    }

    private record Bridged<K>(ResourceType<K> kind, ResourceLookup<K> lookup) {
        Lane<K> lane(ServerLevel level, BlockPos target, Direction side, BooleanSupplier loaded,
                Runnable onInvalidate) {
            return new Lane<>(kind, lookup, lookup.cache(level, target, side, loaded, onInvalidate), level,
                    target.immutable(), side, loaded);
        }
    }

    /** One type's lane: its handler cache, rate and import position, and the stored keys of the keys it met. */
    static final class Lane<K> {
        /** The most keys a lane remembers the stored key of before it forgets them all. */
        private static final int MAX_KEYS = 256;

        private static final Direction[] SIDES = Direction.values();

        final ResourceType<K> kind;
        private final ResourceLookup<K> lookup;
        private final CachedBlockLookup<ResourceStorage<K>> cache;
        private final ServerLevel level;
        private final BlockPos target;
        /** The faced block's side towards the port. */
        final Direction side;
        private final BooleanSupplier loaded;
        /** The faced block's handlers on each side, made when a storage bus first needs one to undo a move. */
        private final @Nullable CachedBlockLookup<ResourceStorage<K>>[] faces;
        /** The handler the undo sides below were found for; another handler starts without them. */
        private @Nullable ResourceStorage<K> undoing;
        /** Per key, the side of {@link #undoing} that stores back (undoes a take) and the one that takes back. */
        private final Object2ByteOpenHashMap<K> storesBack = noSides();
        private final Object2ByteOpenHashMap<K> takesBack = noSides();
        /**
         * The faces of {@link #undoing}'s block that let the type in and out by its configuration (the bridge's face
         * hint), read once per handler; {@link #UNREAD} before, -1 when the bridge cannot tell.
         */
        private int facesIn = UNREAD;
        private int facesOut = UNREAD;
        private static final int UNREAD = Integer.MIN_VALUE;
        final PortRate rate = new PortRate();
        /** Where the next import looks first. */
        int index;
        /** What an export of this type tries, in order, from the filter's entries of the type. */
        final PortExports exports;
        /** Where the next round-robin export starts in {@link #exports}. */
        int turn;
        private final Object2ObjectOpenHashMap<K, StoredKey<K>> keys = new Object2ObjectOpenHashMap<>();

        @SuppressWarnings("unchecked") // an array of a generic type
        Lane(ResourceType<K> kind, ResourceLookup<K> lookup, CachedBlockLookup<ResourceStorage<K>> cache,
                ServerLevel level, BlockPos target, Direction side, BooleanSupplier loaded) {
            this.kind = kind;
            this.lookup = lookup;
            this.cache = cache;
            this.level = level;
            this.target = target;
            this.side = side;
            this.loaded = loaded;
            this.faces = new CachedBlockLookup[SIDES.length];
            this.exports = new PortExports(kind);
        }

        /**
         * The faced block's handler on {@code face}, or null; null too once the port is gone. The bus face's is
         * {@link #find}'s. Its cache is made on first use; it wakes nothing when it changes.
         */
        @Nullable
        ResourceStorage<K> face(Direction face) {
            if (face == side) {
                return find();
            }
            if (!loaded.getAsBoolean()) {
                return null;
            }
            CachedBlockLookup<ResourceStorage<K>> made = faces[face.get3DDataValue()];
            if (made == null) {
                made = lookup.cache(level, target, face, loaded, Lane::unwatched);
                faces[face.get3DDataValue()] = made;
            }
            return made.find();
        }

        /** Forgets the undo sides when the faced block's handler is no longer the one they were found for. */
        // Handlers are compared by identity: the cache hands out the same instance while the capability stays.
        @SuppressWarnings("ReferenceEquality")
        void refusalsFor(ResourceStorage<K> handler) {
            if (undoing != handler) {
                undoing = handler;
                storesBack.clear();
                takesBack.clear();
                facesIn = UNREAD;
                facesOut = UNREAD;
            }
        }

        /** Reads the block's configured faces again at the next move (an undo or a check after a move failed). */
        void forgetFaces() {
            facesIn = UNREAD;
            facesOut = UNREAD;
        }

        /**
         * The faces of the faced block that let the type in ({@code insert}) or out by its configuration, as a mask of
         * {@code 1 << Direction.get3DDataValue()}; -1 when unknown. Read once per handler.
         */
        int faces(boolean insert) {
            int known = insert ? facesIn : facesOut;
            if (known == UNREAD) {
                known = lookup.faces(level, target, insert);
                if (insert) {
                    facesIn = known;
                } else {
                    facesOut = known;
                }
            }
            return known;
        }

        /** The side known to store back ({@code insert}) or take back {@code key}; {@link BusMoves#NO_SIDE} if none. */
        byte undoSide(K key, boolean insert) {
            return (insert ? storesBack : takesBack).getByte(key);
        }

        void rememberUndoSide(K key, boolean insert, byte side) {
            Object2ByteOpenHashMap<K> sides = insert ? storesBack : takesBack;
            if (sides.size() >= MAX_KEYS) {
                sides.clear();
            }
            sides.put(key, side);
        }

        void forgetUndoSide(K key, boolean insert) {
            (insert ? storesBack : takesBack).removeByte(key);
        }

        private static <K> Object2ByteOpenHashMap<K> noSides() {
            Object2ByteOpenHashMap<K> sides = new Object2ByteOpenHashMap<>();
            sides.defaultReturnValue(BusMoves.NO_SIDE);
            return sides;
        }

        /** A side cache's change listener: undos look their handler up when they run. */
        private static void unwatched() {
        }

        static Direction[] sides() {
            return SIDES;
        }

        /** The faced block's handler of this type, or null. */
        @Nullable
        ResourceStorage<K> find() {
            return cache.find();
        }

        /** The stored key of {@code key}; allocates only for a key the lane has not met. */
        StoredKey<K> wrap(K key) {
            StoredKey<K> known = keys.get(key);
            if (known != null) {
                return known;
            }
            if (keys.size() >= MAX_KEYS) {
                keys.clear();
            }
            StoredKey<K> made = new StoredKey<>(kind, key);
            keys.put(key, made);
            return made;
        }

        /** The key inside {@code key}, which must be of this lane's type. */
        @SuppressWarnings("unchecked") // the caller checked that the key is of this lane's type
        K unwrap(StoredKey<?> key) {
            return (K) key.key();
        }
    }
}
