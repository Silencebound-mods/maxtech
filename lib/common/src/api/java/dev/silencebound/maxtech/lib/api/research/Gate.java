package dev.silencebound.maxtech.lib.api.research;

import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import java.util.BitSet;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * The research check for one unlock id of one tree, got once with {@link ResearchTrees#gate} and kept in a static
 * field. {@code unlock} is an entry id or an unlock id entries list: the gate is open for a team that completed any
 * enabled entry granting it. It is open for everyone when research is off, when no entry grants it, and when a disabled
 * entry has it as id or unlock. An unowned machine passes only when research is off, so a machine nobody placed cannot
 * bypass research.
 * <p>
 * A check is one owner-to-team map read and a bit test, with no allocation: the gate keeps the indices of its granting
 * entries, resolved once per loaded tree. A machine that checks often keeps a {@link Cache}; a machine that waits for
 * the unlock registers on {@link Waiters} instead of checking again.
 * <p>
 * Threading: the gate caches its resolved indices without locking, so every check that reads progress runs on the
 * server thread only: {@link #test(ServerLevel, OwnerRecord)}, {@link #test(ResearchState)} and {@link Cache}.
 * {@link #test(Player)} may also be called on the client, where it answers true without touching that state; the
 * client's display-only answer is {@link UnlockSnapshots#isUnlocked}. {@link #tree} and {@link #unlock} from any
 * thread.
 */
@ApiStatus.Experimental
public final class Gate {
    private final TreeSpec tree;
    private final ResourceLocation unlock;
    private @Nullable ResearchTree resolvedFor;
    private int[] indices = new int[0];
    private boolean open;

    Gate(TreeSpec tree, ResourceLocation unlock) {
        this.tree = tree;
        this.unlock = unlock;
    }

    /** The tree this gate checks. */
    public TreeSpec tree() {
        return tree;
    }

    /** The unlock id this gate checks. */
    public ResourceLocation unlock() {
        return unlock;
    }

    /** Whether the team of {@code owner} (a machine's or network's owner) has the unlock. */
    public boolean test(ServerLevel level, OwnerRecord owner) {
        if (!tree.active()) {
            return true;
        }
        if (!owner.isOwned()) {
            return false;
        }
        return test(ResearchTrees.data(level.getServer(), tree).stateOf(owner.owner()));
    }

    /**
     * Whether {@code player}'s team has the unlock. Authoritative on the server; true on the client, so client-side
     * predictions (slot placement) never refuse what the server allows.
     */
    public boolean test(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer) || !tree.active()) {
            return true;
        }
        return test(ResearchTrees.data(serverPlayer.serverLevel().getServer(), tree).stateOf(player.getUUID()));
    }

    /** Whether {@code team} has the unlock; {@code team} must belong to this gate's tree. */
    public boolean test(ResearchState team) {
        if (!tree.active()) {
            return true;
        }
        if (team.tree() != tree) {
            throw new IllegalArgumentException(team + " is not of " + tree);
        }
        ResearchTree index = team.data().index();
        resolve(index);
        if (open) {
            return true;
        }
        BitSet bits = team.bits(index);
        for (int bit : indices) {
            if (bits.get(bit)) {
                return true;
            }
        }
        return false;
    }

    /** Whether completing the entry at {@code bit} of {@code index} can open this gate. */
    boolean grants(ResearchTree index, int bit) {
        resolve(index);
        for (int granting : indices) {
            if (granting == bit) {
                return true;
            }
        }
        return false;
    }

    private void resolve(ResearchTree index) {
        if (resolvedFor != index) {
            open = index.openToAll(unlock);
            indices = index.grantingIndices(unlock);
            resolvedFor = index;
        }
    }

    /** A new cache of this gate's answer for one machine. */
    public Cache cache() {
        return new Cache(this);
    }

    @Override
    public String toString() {
        return "Gate[" + tree.id() + ", " + unlock + "]";
    }

    /**
     * One machine's last answer from a gate, kept until the owner, the owner's team, that team's progress or the mode
     * changes. Not thread-safe; server thread.
     */
    public static final class Cache {
        private final Gate gate;
        private @Nullable UUID owner;
        private @Nullable ResearchState team;
        private int revision;
        private int membershipVersion;
        private boolean answer;

        private Cache(Gate gate) {
            this.gate = gate;
        }

        /** The gate this cache asks. */
        public Gate gate() {
            return gate;
        }

        /** {@link Gate#test(ServerLevel, OwnerRecord)}, answered from the cache while nothing it depends on changed. */
        public boolean test(ServerLevel level, OwnerRecord owner) {
            TreeSpec tree = gate.tree;
            if (!tree.active()) {
                return true;
            }
            if (!owner.isOwned()) {
                return false;
            }
            return test(ResearchTrees.data(level.getServer(), tree), owner.owner());
        }

        // Callers have checked that research is on and the owner is set.
        boolean test(ResearchData data, UUID owner) {
            ResearchState last = team;
            if (last != null && last.data() == data && owner.equals(this.owner) && last.revision() == revision
                    && data.membershipVersion() == membershipVersion) {
                return answer;
            }
            ResearchState now = data.stateOf(owner);
            this.owner = owner;
            this.team = now;
            this.revision = now.revision();
            this.membershipVersion = data.membershipVersion();
            this.answer = gate.test(now);
            return answer;
        }
    }
}
