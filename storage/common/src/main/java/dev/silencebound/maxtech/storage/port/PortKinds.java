package dev.silencebound.maxtech.storage.port;

import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import dev.silencebound.maxtech.lib.platform.CachedBlockLookup;
import dev.silencebound.maxtech.lib.platform.KindLookup;
import dev.silencebound.maxtech.lib.platform.KindStorage;
import dev.silencebound.maxtech.lib.platform.Platform;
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
 * A port's lanes to the faced block for every registered resource kind besides items and fluids (which keep their own
 * handlers in {@link PortWorker}) and energy (Lib's energy api): one per kind with a transfer bridge
 * ({@code Platform.transfer().kind}), such as Mekanism's chemicals. Each lane holds the kind's cached handler lookup,
 * its rate credit and where its next import looks first. The lanes are built once per port; the kinds and their lookups
 * once per game, after the kinds are frozen. Server thread only.
 */
final class PortKinds {
    private static final Lane<?>[] NONE = new Lane<?>[0];
    /** The bridged kinds and their lookups, once the kinds are frozen; null before. */
    private static @Nullable List<Bridged<?>> bridged;

    private Lane<?>[] lanes = NONE;
    /** Each lane by its kind's {@link ResourceKind#index()}; null where there is none. */
    private @Nullable Lane<?>[] byIndex = NONE;

    /** Caches the faced block's handlers of every bridged kind, as {@link PortWorker#start} does for items. */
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
    Lane<?> lane(ResourceKind<?> kind) {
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
        int count = ResourceKinds.count();
        for (int i = 0; i < count; i++) {
            add(found, ResourceKinds.byIndex(i));
        }
        // Before the kinds are frozen another mod may still add one: look again next time.
        if (ResourceKinds.isFrozen()) {
            bridged = List.copyOf(found);
        }
        return found;
    }

    private static <K> void add(List<Bridged<?>> found, ResourceKind<K> kind) {
        if (kind == ResourceKinds.ITEM || kind == ResourceKinds.FLUID || kind == ResourceKinds.ENERGY
                || kind == UnknownResource.KIND) {
            return;
        }
        Optional<KindLookup<K>> lookup = Platform.get().transfer().kind(kind);
        lookup.ifPresent(each -> found.add(new Bridged<>(kind, each)));
    }

    private record Bridged<K>(ResourceKind<K> kind, KindLookup<K> lookup) {
        Lane<K> lane(ServerLevel level, BlockPos target, Direction side, BooleanSupplier loaded,
                Runnable onInvalidate) {
            return new Lane<>(kind, lookup.cache(level, target, side, loaded, onInvalidate), level, target.asLong());
        }
    }

    /** One kind's lane: its handler cache, rate and import position, and the kind keys of the keys it met. */
    static final class Lane<K> {
        /** The most keys a lane remembers the kind key of before it forgets them all. */
        private static final int MAX_KEYS = 256;

        final ResourceKind<K> kind;
        private final CachedBlockLookup<KindStorage<K>> cache;
        /** The faced block's level and position, which the storage bus's {@link KindLedger} counts moves by. */
        final ServerLevel level;
        final long pos;
        final PortRate rate = new PortRate();
        /** Where the next import looks first. */
        int index;
        private final Object2ObjectOpenHashMap<K, KindKey<K>> keys = new Object2ObjectOpenHashMap<>();

        Lane(ResourceKind<K> kind, CachedBlockLookup<KindStorage<K>> cache, ServerLevel level, long pos) {
            this.kind = kind;
            this.cache = cache;
            this.level = level;
            this.pos = pos;
        }

        /** The faced block's handler of this kind, or null. */
        @Nullable
        KindStorage<K> find() {
            return cache.find();
        }

        /** The kind key of {@code key}; allocates only for a key the lane has not met. */
        KindKey<K> wrap(K key) {
            KindKey<K> known = keys.get(key);
            if (known != null) {
                return known;
            }
            if (keys.size() >= MAX_KEYS) {
                keys.clear();
            }
            KindKey<K> made = new KindKey<>(kind, key);
            keys.put(key, made);
            return made;
        }

        /** The key inside {@code key}, which must be of this lane's kind. */
        @SuppressWarnings("unchecked") // the caller checked that the key is of this lane's kind
        K unwrap(KindKey<?> key) {
            return (K) key.key();
        }
    }
}
