package dev.silencebound.maxtech.storage.logic.controller;

import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.api.team.Teams;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.TeamCaps;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * The logic budgets of each team, counted per second of game time across the server: checks
 * ({@code logic.teamChecksPerSecond}, 500 by default; M7L) for every node a graph runs and every sensor read, and
 * action points ({@code logic.teamActionPointsPerSecond}, 600 by default; M7L2 chunk 5) for the actions graphs send,
 * about 1 point per microsecond of server time an action takes. The two are separate, since an action costs two to
 * three orders of magnitude more than a node. A team's networks share it: the team is the owner's FTB team when FTB
 * Teams is installed and the owner is in a party, else the owner alone: the owner's Lib team ({@link TeamCaps#team}). A
 * device without an owner (placed by a machine, a command or a structure) counts against its network's owner's team; on
 * a network without one, all such devices share the {@link #UNOWNED} budget at the same limit, so nothing runs
 * unlimited.
 *
 * <p>
 * A graph's cost is known only after it ran, so a run may start while the team has any checks left ({@link #wait}) and
 * pays afterwards ({@link #spend}); what a second overspends is owed by the next one, so over any stretch of seconds a
 * team uses at most its budget per second plus one run. Action points work the same way: a graph that can act starts
 * only while its team also has action points left ({@link #waitActions}) and pays for the actions it sent afterwards
 * ({@link #spendActions}). Fixed costs known in advance, such as a sensor read, use {@link #charge}. Server thread
 * only; cleared when the server stops.
 */
public final class TeamBudget {
    /** Ticks per budget window. */
    public static final int SECOND = 20;
    /** The shared budget of devices with no owner on networks with no owner. */
    public static final UUID UNOWNED = new UUID(0, 0);
    private static final Object2ObjectOpenHashMap<UUID, Window> WINDOWS = new Object2ObjectOpenHashMap<>();
    /** Each owner's Lib team, kept until {@link Teams} reports a change for that owner; no allocation per run. */
    private static final Object2ObjectOpenHashMap<UUID, UUID> TEAMS = new Object2ObjectOpenHashMap<>();

    /**
     * One team's current second and the checks and action points used in it (more than the budget when a run
     * overspent). A caller that checks and spends many times in one tick (a controller's task, once per graph) keeps
     * the team's window from {@link #window} for that tick instead of looking it up each time.
     */
    static final class Window {
        long second;
        long used;
        long points;
        /** Every check charged since the server started, for tests and the perf budget. */
        long total;
        /** Every action point charged since the server started. */
        long pointsTotal;

        /**
         * {@link TeamBudget#wait} for this window (from {@link TeamBudget#window} for {@code gameTime}) under
         * {@code limit}.
         */
        int waitChecks(int limit, long gameTime) {
            return used < limit ? 0 : untilNextSecond(gameTime);
        }

        /**
         * {@link TeamBudget#waitActions} for this window (from {@link TeamBudget#window} for {@code gameTime}) under
         * {@code limit}.
         */
        int waitPoints(int limit, long gameTime) {
            return points < limit ? 0 : untilNextSecond(gameTime);
        }

        /** {@link TeamBudget#spend} for this window. */
        void spend(int checks) {
            used += checks;
            total += checks;
        }

        /** {@link TeamBudget#spendActions} for this window. */
        void spendPoints(int spent) {
            if (spent > 0) {
                points += spent;
                pointsTotal += spent;
            }
        }
    }

    private TeamBudget() {
    }

    /** Clears every team's count when the server stops, and forgets an owner's team when it changes. */
    static void init() {
        Platform.get().lifecycle().onServerStopped(server -> {
            WINDOWS.clear();
            TEAMS.clear();
        });
        Teams.addListener(TeamBudget::teamChanged);
    }

    /**
     * The team {@code device}'s logic counts against: its owner's, else its network's owner's, else {@link #UNOWNED}.
     */
    public static UUID team(ServerLevel level, NetworkDevice device) {
        OwnerRecord owner = device.ownerRecord();
        if (!owner.isOwned()) {
            NetworkState network = device.deviceLink().network();
            if (network != null) {
                owner = network.owner();
            }
        }
        return team(level, owner);
    }

    /**
     * The team {@code owner}'s logic counts against: the owner's Lib team ({@link Teams#teamOf}: a team mod's team,
     * else the owner alone); {@link #UNOWNED} for no owner. Cached per owner until the owner's team changes.
     */
    public static UUID team(ServerLevel level, OwnerRecord owner) {
        UUID team = TeamCaps.team(level, owner);
        return team == null ? UNOWNED : team;
    }

    /**
     * {@code player}'s team changed: their next lookup asks {@link Teams} again. Lib's team listener calls it; a
     * listener of its own that reads the new team calls it first, since listeners run in the order they were added.
     */
    public static void teamChanged(UUID player) {
        TEAMS.remove(player);
    }

    /** {@code player}'s Lib team, asked from {@link Teams} again only after it reported a change. Server thread. */
    public static UUID teamOf(UUID player) {
        UUID team = TEAMS.get(player);
        if (team == null) {
            team = Teams.teamOf(player);
            TEAMS.put(player, team);
        }
        return team;
    }

    /** The checks a team may use per second. */
    public static int limit() {
        return StorageServerConfig.LOGIC_TEAM_CHECKS.getAsInt();
    }

    /** The action points a team may use per second ({@code logic.teamActionPointsPerSecond}). */
    public static int actionLimit() {
        return StorageServerConfig.LOGIC_TEAM_ACTION_POINTS.getAsInt();
    }

    /**
     * 0 when {@code team} has checks left in the second of {@code gameTime}, so a run may start; otherwise the ticks
     * until the next second, when it may try again.
     */
    public static int wait(UUID team, long gameTime) {
        return window(team, gameTime).waitChecks(limit(), gameTime);
    }

    /**
     * 0 when {@code team} has action points left in the second of {@code gameTime}, so a run that may act can start;
     * otherwise the ticks until the next second.
     */
    public static int waitActions(UUID team, long gameTime) {
        return window(team, gameTime).waitPoints(actionLimit(), gameTime);
    }

    /** Counts {@code checks} a run used against {@code team}; an overspend is owed by the next second. */
    public static void spend(UUID team, int checks, long gameTime) {
        window(team, gameTime).spend(checks);
    }

    /** Counts {@code points} a run's actions cost against {@code team}; an overspend is owed by the next second. */
    public static void spendActions(UUID team, int points, long gameTime) {
        if (points > 0) {
            window(team, gameTime).spendPoints(points);
        }
    }

    /**
     * Charges {@code checks} known in advance: 0 when they fit in the second of {@code gameTime} (and are counted),
     * else the ticks until the next second, when the caller may try again.
     */
    public static int charge(UUID team, int checks, long gameTime) {
        Window window = window(team, gameTime);
        if (window.used + checks > limit()) {
            return untilNextSecond(gameTime);
        }
        window.used += checks;
        window.total += checks;
        return 0;
    }

    /** Checks {@code team} used in the second of {@code gameTime}, overspend from the last second included. */
    public static long used(UUID team, long gameTime) {
        Window window = WINDOWS.get(team);
        if (window == null) {
            return 0;
        }
        return roll(window, gameTime).used;
    }

    /** Action points {@code team} used in the second of {@code gameTime}, overspend from the last second included. */
    public static long actionsUsed(UUID team, long gameTime) {
        Window window = WINDOWS.get(team);
        if (window == null) {
            return 0;
        }
        return roll(window, gameTime).points;
    }

    /** Every check {@code team} was charged since the server started. */
    public static long total(UUID team) {
        Window window = WINDOWS.get(team);
        return window == null ? 0 : window.total;
    }

    /** Every action point {@code team} was charged since the server started. */
    public static long actionsTotal(UUID team) {
        Window window = WINDOWS.get(team);
        return window == null ? 0 : window.pointsTotal;
    }

    /** Forgets {@code team}'s count; for tests that need a fresh second. */
    public static void reset(@Nullable UUID team) {
        if (team != null) {
            WINDOWS.remove(team);
        }
    }

    /**
     * Sets what {@code team} used in the second of {@code gameTime}: {@code checks} and {@code points}; for tests that
     * need one budget used up and the other not.
     */
    public static void setUsed(UUID team, long checks, long points, long gameTime) {
        Window window = window(team, gameTime);
        window.used = checks;
        window.points = points;
    }

    private static int untilNextSecond(long gameTime) {
        return (int) (SECOND - Math.floorMod(gameTime, SECOND));
    }

    /**
     * {@code team}'s window, rolled to the second of {@code gameTime}: the object every method here counts in, so what
     * a caller spends through it is seen by all. Valid within the tick of {@code gameTime}.
     */
    static Window window(UUID team, long gameTime) {
        Window window = WINDOWS.get(team);
        if (window == null) {
            window = new Window();
            window.second = gameTime / SECOND;
            WINDOWS.put(team, window);
            return window;
        }
        return roll(window, gameTime);
    }

    /** Moves the window to the second of {@code gameTime}; the last second's overspend carries over. */
    private static Window roll(Window window, long gameTime) {
        long second = gameTime / SECOND;
        if (second != window.second) {
            boolean next = second == window.second + 1;
            long owed = next ? Math.max(0, window.used - limit()) : 0;
            long owedPoints = next ? Math.max(0, window.points - actionLimit()) : 0;
            window.second = second;
            window.used = owed;
            window.points = owedPoints;
        }
        return window;
    }
}
