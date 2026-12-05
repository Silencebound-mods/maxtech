package dev.silencebound.maxtech.lib.api.research;

import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * The research rules, the same for every tree: an entry completes by any one of its options once every entry it
 * requires is complete. {@link CounterOption}s complete by themselves when the team's counter reaches the target
 * ({@link #count}); {@link PointsOption}s ({@link #spendPoints}) and the tree's player-action options
 * ({@link #complete}) are player actions, and a skip token ({@link #useToken}) completes any entry whose requirements
 * are done. Every {@link TreeSpec#pointsPerToken} points earned also give a skip token. At {@link ResearchMode#OFF}
 * nothing is counted and every action is refused, and every {@link Gate} is open.
 * <p>
 * Threading: server thread only.
 */
@ApiStatus.Experimental
public final class Research {
    /** The seen set of advancements a team was credited for ({@link TreeSpec.Builder#advancementPoints}). */
    public static final String SEEN_ADVANCEMENTS = "advancements";

    private Research() {
    }

    /** What a player action came to. */
    public enum Result {
        /** The entry was completed. */
        DONE,
        /** Research is off in this tree. */
        OFF,
        /** The tree has no enabled entry with that id. */
        UNKNOWN_ENTRY,
        /** The team had completed the entry already. */
        ALREADY_COMPLETE,
        /** An entry it requires is not complete. */
        REQUIRES_OTHERS,
        /** The entry does not list such an option. */
        NO_SUCH_OPTION,
        /** The team has too few points or no skip token. */
        NOT_ENOUGH
    }

    /** {@code server}'s progress in {@code tree}, loaded on first use. */
    public static ResearchData data(MinecraftServer server, TreeSpec tree) {
        return ResearchTrees.data(server, tree);
    }

    /** The progress of the team of {@code player} (or of a machine's owner) in {@code tree}. */
    public static ResearchState team(MinecraftServer server, TreeSpec tree, UUID player) {
        return data(server, tree).stateOf(player);
    }

    /** Adds a listener told about {@code tree}'s progress; call during mod construction or setup. */
    public static void addListener(TreeSpec tree, ResearchListener listener) {
        tree.listeners.add(listener);
    }

    /** Whether {@code entry} is complete for {@code team}: a start entry, or completed. */
    public static boolean isComplete(ResearchState team, ResearchTree.Entry entry) {
        return entry.start() || team.completed.contains(entry.id());
    }

    /** Whether every enabled entry {@code entry} requires is complete for {@code team}. */
    public static boolean isAvailable(ResearchState team, ResearchTree.Entry entry) {
        List<ResearchTree.Entry> requires = entry.requires();
        for (int i = 0; i < requires.size(); i++) {
            if (!isComplete(team, requires.get(i))) {
                return false;
            }
        }
        return true;
    }

    /** {@code base} scaled by {@code scale}, rounded up and at least 1. */
    static long scaled(long base, double scale) {
        double value = Math.ceil(base * scale);
        return value >= Long.MAX_VALUE ? Long.MAX_VALUE : Math.max(1L, (long) value);
    }

    /** What {@code option} costs in {@code tree} at its current scale. */
    public static long cost(TreeSpec tree, PointsOption option) {
        return scaled(option.cost(), tree.scale());
    }

    /** Whether {@code option} is offered and {@code team}'s counter reaches its target at the tree's current scale. */
    public static boolean met(ResearchState team, CounterOption option) {
        return option.offered() && team.counter(option.counter()) >= option.target(team.tree().scale());
    }

    /**
     * Counts {@code value} towards {@code team}'s counter {@code counter}: a {@link CounterOption#highest} counter
     * keeps the highest value, others add it. Completes the available entries whose options the new value meets. Does
     * nothing when research is off, the value is not above 0, or no option of the loaded tree reads the counter and the
     * spec does not declare it ({@link TreeSpec.Builder#counter}). Read the value back with
     * {@link ResearchState#counter}.
     */
    public static void count(ResearchState team, String counter, long value) {
        TreeSpec tree = team.tree();
        ResearchTree index = team.data().index();
        int at = index.counterIndex(counter);
        if (value <= 0 || at < 0 || !tree.active()) {
            return;
        }
        ResearchTree.Counter read = index.counters().get(at);
        long before = team.counters.getLong(counter);
        long after = read.highest() ? Math.max(before, value) : saturatedAdd(before, value);
        if (after == before) {
            return;
        }
        team.counters.put(counter, after);
        team.dirty();
        int completed = team.completed.size();
        List<ResearchTree.Entry> readers = read.readers();
        for (int i = 0; i < readers.size(); i++) {
            checkCounters(team, readers.get(i));
        }
        if (team.completed.size() != completed) {
            ResearchSync.changed(team);
        }
    }

    static long saturatedAdd(long a, long b) {
        long sum = a + b;
        return sum < a ? Long.MAX_VALUE : sum;
    }

    /** Completes {@code entry} when it is available, not complete, and one of its counter options is met. */
    private static void checkCounters(ResearchState team, ResearchTree.Entry entry) {
        if (isComplete(team, entry) || !isAvailable(team, entry)) {
            return;
        }
        List<ResearchOption> options = entry.entry().anyOf();
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i) instanceof CounterOption counter && met(team, counter)) {
                completeNow(team, entry);
                return;
            }
        }
    }

    /**
     * Completes {@code id} for {@code team} by {@code option}, a player-action option the entry lists (a solved puzzle,
     * a finished experiment); the mod has checked the action itself.
     */
    public static Result complete(ResearchState team, ResourceLocation id, ResearchOption option) {
        ResearchTree.Entry entry = team.data().index().find(id);
        Result refused = refusal(team, entry);
        if (refused != null || entry == null) {
            return refused == null ? Result.UNKNOWN_ENTRY : refused;
        }
        if (!entry.entry().anyOf().contains(option)) {
            return Result.NO_SUCH_OPTION;
        }
        completeAndSync(team, entry);
        return Result.DONE;
    }

    /** Completes {@code id} by spending the points of its cheapest points option. */
    public static Result spendPoints(ResearchState team, ResourceLocation id) {
        ResearchTree.Entry entry = team.data().index().find(id);
        Result refused = refusal(team, entry);
        if (refused != null || entry == null) {
            return refused == null ? Result.UNKNOWN_ENTRY : refused;
        }
        long cost = Long.MAX_VALUE;
        for (ResearchOption option : entry.entry().anyOf()) {
            if (option instanceof PointsOption points) {
                cost = Math.min(cost, cost(team.tree(), points));
            }
        }
        if (cost == Long.MAX_VALUE) {
            return Result.NO_SUCH_OPTION;
        }
        if (team.points < cost) {
            return Result.NOT_ENOUGH;
        }
        team.points -= cost;
        completeAndSync(team, entry);
        return Result.DONE;
    }

    /** Completes {@code id} with one of the team's skip tokens. */
    public static Result useToken(ResearchState team, ResourceLocation id) {
        ResearchTree.Entry entry = team.data().index().find(id);
        Result refused = refusal(team, entry);
        if (refused != null || entry == null) {
            return refused == null ? Result.UNKNOWN_ENTRY : refused;
        }
        if (team.tokens <= 0) {
            return Result.NOT_ENOUGH;
        }
        team.tokens--;
        completeAndSync(team, entry);
        return Result.DONE;
    }

    private static @Nullable Result refusal(ResearchState team, ResearchTree.@Nullable Entry entry) {
        if (!team.tree().active()) {
            return Result.OFF;
        }
        if (entry == null) {
            return Result.UNKNOWN_ENTRY;
        }
        if (isComplete(team, entry)) {
            return Result.ALREADY_COMPLETE;
        }
        return isAvailable(team, entry) ? null : Result.REQUIRES_OTHERS;
    }

    /**
     * Completes {@code id} for {@code team} whatever it requires and whatever the mode: a command or a quest reward.
     * Entries it makes available complete when their counters are met, as after any completion.
     */
    public static Result grant(ResearchState team, ResourceLocation id) {
        ResearchTree.Entry entry = team.data().index().find(id);
        if (entry == null) {
            return Result.UNKNOWN_ENTRY;
        }
        if (isComplete(team, entry)) {
            return Result.ALREADY_COMPLETE;
        }
        completeAndSync(team, entry);
        return Result.DONE;
    }

    /**
     * Takes back {@code team}'s completion of {@code id}, also of an entry the loaded tree lacks; entries completed
     * after it stay complete. Start entries cannot be taken back. Returns whether it was completed.
     */
    public static boolean revoke(ResearchState team, ResourceLocation id) {
        if (!team.completed.remove(id)) {
            return false;
        }
        ResearchTree index = team.data().index();
        ResearchTree.Entry entry = index.find(id);
        if (entry != null && !entry.start()) {
            team.revokedBit(index, entry.index());
        }
        team.dirty();
        ResearchSync.changed(team);
        return true;
    }

    /** Clears all of {@code team}'s progress in its tree: entries, counters, points, tokens and seen sets. */
    public static void reset(ResearchState team) {
        team.clear();
        team.dirty();
        ResearchSync.changed(team);
    }

    private static void completeAndSync(ResearchState team, ResearchTree.Entry entry) {
        completeNow(team, entry);
        ResearchSync.changed(team);
    }

    private static void completeNow(ResearchState team, ResearchTree.Entry entry) {
        ResearchTree index = team.data().index();
        team.completed.add(entry.id());
        team.completedBit(index, entry.index());
        team.dirty();
        for (ResearchListener listener : team.tree().listeners) {
            listener.completed(team, entry);
        }
        Waiters.completed(team, entry);
        List<ResearchTree.Entry> dependants = entry.dependants();
        for (int i = 0; i < dependants.size(); i++) {
            checkCounters(team, dependants.get(i));
        }
    }

    /**
     * Adds {@code points} to {@code team}, paying out a skip token for every {@link TreeSpec#pointsPerToken} earned.
     * Does nothing when research is off or {@code points} is not above 0.
     */
    public static void addPoints(ResearchState team, long points) {
        TreeSpec tree = team.tree();
        if (points <= 0 || !tree.active()) {
            return;
        }
        team.points = saturatedAdd(team.points, points);
        long perToken = tree.pointsPerToken();
        if (perToken > 0) {
            team.tokenProgress = saturatedAdd(team.tokenProgress, points);
            while (team.tokenProgress >= perToken) {
                team.tokenProgress -= perToken;
                team.tokens++;
                for (ResearchListener listener : tree.listeners) {
                    listener.tokenEarned(team);
                }
            }
        }
        team.dirty();
    }

    /** Gives {@code team} one skip token (a token item, a loot find). */
    public static void addToken(ResearchState team) {
        team.tokens++;
        team.dirty();
    }

    /**
     * Adds {@code id} to {@code team}'s seen set {@code set} (discovered kinds, credited advancements, scanned blocks);
     * whether it was new there. The caller decides what a first sighting is worth, usually {@link #addPoints}.
     */
    public static boolean see(ResearchState team, String set, ResourceLocation id) {
        Set<ResourceLocation> seen = team.seen.get(set);
        if (seen == null) {
            seen = new ObjectLinkedOpenHashSet<>();
            team.seen.put(set, seen);
        }
        if (!seen.add(id)) {
            return false;
        }
        team.dirty();
        return true;
    }
}
