package dev.silencebound.maxtech.lib.api.team;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import com.mojang.logging.LogUtils;
import org.jetbrains.annotations.ApiStatus;
import org.slf4j.Logger;

/**
 * The team of each player, from the registered {@link TeamSource}s. Precedence: sources are asked in order of priority,
 * highest first, and in registration order within one priority; the first that answers wins. Lib registers one source
 * of its own: FTB Teams at {@link #DEFAULT_PRIORITY} when FTB Teams is installed, else vanilla scoreboard teams
 * ({@code /team}, ids {@code UUID.nameUUIDFromBytes("scoreboard:" + name)}) below it, never both.
 * <p>
 * A team id never equals a player's UUID, so a stored team id and a lone player's UUID cannot be mixed up: without a
 * source, or when none answers, a player is a team of their own whose id is {@link #soloTeam}, a version 8 UUID derived
 * from the player's (player UUIDs are version 4, or version 3 in offline mode). The nil UUID, used for "no player", is
 * its own team and never reaches a source.
 * <p>
 * Threading: {@link #teamOf}, {@link #sharedTeam} and {@link #changed} on the server thread; registering sources and
 * listeners is safe from any thread, normally during mod construction or setup.
 */
@ApiStatus.Experimental
public final class Teams {
    /** The priority of {@link #register(TeamSource)} and of Lib's FTB Teams source. */
    public static final int DEFAULT_PRIORITY = 0;

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final UUID NIL = new UUID(0L, 0L);
    // Fixed salts, so a solo id does not look like the player's UUID; the low one keeps the variant bits.
    private static final long SOLO_MSB_SALT = 0x6d61787465636821L;
    private static final long SOLO_LSB_SALT = 0x1e616d5f736f6c6fL;
    private static final long VERSION_MASK = 0xF000L;
    private static final long VERSION_8 = 0x8000L;
    private static final Object LOCK = new Object();
    private static final List<TeamListener> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile Entry[] sources = new Entry[0];

    private record Entry(TeamSource source, int priority) {
    }

    private Teams() {
    }

    /** Adds {@code source} at {@link #DEFAULT_PRIORITY}. */
    public static void register(TeamSource source) {
        register(source, DEFAULT_PRIORITY);
    }

    /**
     * Adds {@code source}, asked before every source of a lower priority and after those registered earlier at the same
     * priority. Registering a source twice adds it once.
     */
    public static void register(TeamSource source, int priority) {
        synchronized (LOCK) {
            Entry[] current = sources;
            for (Entry entry : current) {
                if (entry.source.equals(source)) {
                    return;
                }
            }
            int at = current.length;
            while (at > 0 && current[at - 1].priority < priority) {
                at--;
            }
            Entry[] next = new Entry[current.length + 1];
            System.arraycopy(current, 0, next, 0, at);
            next[at] = new Entry(source, priority);
            System.arraycopy(current, at, next, at + 1, current.length - at);
            sources = next;
        }
    }

    /** Removes {@code source}; whether it was registered. */
    public static boolean unregister(TeamSource source) {
        synchronized (LOCK) {
            Entry[] current = sources;
            for (int i = 0; i < current.length; i++) {
                if (current[i].source.equals(source)) {
                    Entry[] next = Arrays.copyOf(current, current.length - 1);
                    System.arraycopy(current, i + 1, next, i, current.length - i - 1);
                    sources = next;
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * The id of the shared team {@code player} is on, the first answer by precedence; empty when no source puts the
     * player on a shared team, and for the nil UUID.
     */
    public static Optional<UUID> sharedTeam(UUID player) {
        if (player.equals(NIL)) {
            return Optional.empty();
        }
        for (Entry entry : sources) {
            Optional<UUID> team = entry.source.teamOf(player);
            if (team.isPresent()) {
                return team;
            }
        }
        return Optional.empty();
    }

    /**
     * The id of the team {@code player} is on: their {@link #sharedTeam}, else their {@link #soloTeam}; the nil UUID
     * for the nil UUID. Never a player's UUID otherwise, never null.
     */
    public static UUID teamOf(UUID player) {
        if (player.equals(NIL)) {
            return player;
        }
        Optional<UUID> team = sharedTeam(player);
        return team.isPresent() ? team.get() : soloTeam(player);
    }

    /** Whether {@link #teamOf} puts both players on one team. */
    public static boolean sameTeam(UUID a, UUID b) {
        return a.equals(b) || teamOf(a).equals(teamOf(b));
    }

    /**
     * The id of the team of {@code player} alone: the same for the same player in every world and release, a version 8
     * UUID, so never a player's UUID. Allocates one UUID; no source is asked.
     */
    public static UUID soloTeam(UUID player) {
        long msb = ((player.getMostSignificantBits() ^ SOLO_MSB_SALT) & ~VERSION_MASK) | VERSION_8;
        return new UUID(msb, player.getLeastSignificantBits() ^ SOLO_LSB_SALT);
    }

    /** Adds a listener for team changes; adding one twice adds it once. */
    public static void addListener(TeamListener listener) {
        synchronized (LOCK) {
            if (!LISTENERS.contains(listener)) {
                LISTENERS.add(listener);
            }
        }
    }

    /** Removes a listener; whether it was added. */
    public static boolean removeListener(TeamListener listener) {
        return LISTENERS.remove(listener);
    }

    /**
     * Called by a source after {@code player}'s team changed in its team mod (joined, left, kicked, team deleted), once
     * its {@link TeamSource#teamOf} answers the new team; tells every listener, in the order they were added. A
     * listener that throws is logged and skipped, so the others and the team mod's own handlers still run.
     */
    public static void changed(UUID player) {
        for (TeamListener listener : LISTENERS) {
            try {
                listener.teamChanged(player);
            } catch (RuntimeException e) {
                // The call runs inside the team mod's own event; one broken listener must not stop the rest or it.
                LOGGER.error("Team listener {} failed for player {}, team {}", listener, player, teamOf(player), e);
            }
        }
    }
}
