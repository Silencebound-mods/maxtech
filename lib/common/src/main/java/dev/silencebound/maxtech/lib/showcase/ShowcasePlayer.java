package dev.silencebound.maxtech.lib.showcase;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * One player's showcase marks, kept in their player data: the version of each station they last visited (a station
 * newer than that is marked new), their ticked steps per station and version, and where they entered the showroom from.
 * Immutable; the {@code with} methods return changed copies. Server thread.
 *
 * @param seen
 *            the station versions the player visited
 * @param ticks
 *            each station's ticked steps
 * @param back
 *            where the player entered the showroom from, or empty while they are not in it
 */
public record ShowcasePlayer(Map<ResourceLocation, Integer> seen, Map<ResourceLocation, Ticks> ticks,
        Optional<ReturnPoint> back) {
    public static final ShowcasePlayer EMPTY = new ShowcasePlayer(Map.of(), Map.of(), Optional.empty());
    /** Steps a station may have and still save its ticks: one bit each. */
    public static final int MAX_STEPS = 31;

    public static final Codec<ShowcasePlayer> CODEC = RecordCodecBuilder.create(i -> i
            .group(Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).optionalFieldOf("seen", Map.of())
                    .forGetter(ShowcasePlayer::seen),
                    Codec.unboundedMap(ResourceLocation.CODEC, Ticks.CODEC).optionalFieldOf("ticks", Map.of())
                            .forGetter(ShowcasePlayer::ticks),
                    ReturnPoint.CODEC.optionalFieldOf("back").forGetter(ShowcasePlayer::back))
            .apply(i, ShowcasePlayer::new));

    /** Ticked steps of one station version, one bit per step (bit 0 is step 1). */
    public record Ticks(int version, int bits) {
        static final Codec<Ticks> CODEC = RecordCodecBuilder
                .create(i -> i.group(Codec.INT.fieldOf("version").forGetter(Ticks::version),
                        Codec.INT.fieldOf("bits").forGetter(Ticks::bits)).apply(i, Ticks::new));
    }

    /** Where a player stood before entering the showroom. */
    public record ReturnPoint(ResourceKey<Level> dimension, Vec3 pos, float yaw, float pitch) {
        static final Codec<ReturnPoint> CODEC = RecordCodecBuilder.create(i -> i
                .group(ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(ReturnPoint::dimension),
                        Vec3.CODEC.fieldOf("pos").forGetter(ReturnPoint::pos),
                        Codec.FLOAT.fieldOf("yaw").forGetter(ReturnPoint::yaw),
                        Codec.FLOAT.fieldOf("pitch").forGetter(ReturnPoint::pitch))
                .apply(i, ReturnPoint::new));
    }

    /** Whether the station's {@code version} is newer than the one the player last visited. */
    public boolean isNew(ResourceLocation station, int version) {
        return seen.getOrDefault(station, 0) < version;
    }

    /** The ticked steps of the station's {@code version}; ticks of another version count as none. */
    public int ticks(ResourceLocation station, int version) {
        Ticks entry = ticks.get(station);
        return entry != null && entry.version() == version ? entry.bits() : 0;
    }

    public ShowcasePlayer withSeen(ResourceLocation station, int version) {
        Map<ResourceLocation, Integer> copy = new LinkedHashMap<>(seen);
        copy.put(station, version);
        return new ShowcasePlayer(copy, ticks, back);
    }

    /** With step {@code step} (from 0) of the station's {@code version} ticked or not. */
    public ShowcasePlayer withTick(ResourceLocation station, int version, int step, boolean ticked) {
        int bits = ticks(station, version);
        bits = ticked ? bits | 1 << step : bits & ~(1 << step);
        Map<ResourceLocation, Ticks> copy = new LinkedHashMap<>(ticks);
        copy.put(station, new Ticks(version, bits));
        return new ShowcasePlayer(seen, copy, back);
    }

    /** With every tick cleared. */
    public ShowcasePlayer withoutTicks() {
        return new ShowcasePlayer(seen, Map.of(), back);
    }

    public ShowcasePlayer withBack(Optional<ReturnPoint> point) {
        return new ShowcasePlayer(seen, ticks, point);
    }

    /**
     * Where players' marks are kept. Lib's NeoForge glue keeps them in a player attachment; until it is installed (unit
     * tests) they live in memory.
     */
    public interface Store {
        ShowcasePlayer get(ServerPlayer player);

        void set(ServerPlayer player, ShowcasePlayer data);
    }

    private static volatile Store store = new MemoryStore();

    /** Called once by the loader glue. */
    public static void install(Store source) {
        store = source;
    }

    public static ShowcasePlayer of(ServerPlayer player) {
        return store.get(player);
    }

    public static void save(ServerPlayer player, ShowcasePlayer data) {
        store.set(player, data);
    }

    private static final class MemoryStore implements Store {
        private final Map<UUID, ShowcasePlayer> players = new ConcurrentHashMap<>();

        @Override
        public ShowcasePlayer get(ServerPlayer player) {
            return players.getOrDefault(player.getUUID(), EMPTY);
        }

        @Override
        public void set(ServerPlayer player, ShowcasePlayer data) {
            players.put(player.getUUID(), data);
        }
    }
}
