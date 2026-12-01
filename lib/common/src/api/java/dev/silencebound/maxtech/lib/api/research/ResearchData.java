package dev.silencebound.maxtech.lib.api.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.team.Teams;
import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.ApiStatus;

/**
 * Every team's progress in one tree, saved in the Overworld's data folder ({@link TreeSpec#savedDataType}), and the
 * owner-to-team lookup research checks use. A player's or machine owner's team is asked from {@link Teams#teamOf} once
 * and remembered until {@link Teams} reports a change for that player, so a check is one map read. Get it with
 * {@link Research#data}.
 * <p>
 * Threading: server thread only.
 */
@ApiStatus.Experimental
public final class ResearchData extends CodecSavedData {
    private final TreeSpec tree;
    private final Object2ObjectLinkedOpenHashMap<UUID, ResearchState> teams = new Object2ObjectLinkedOpenHashMap<>();
    private final Object2ObjectOpenHashMap<UUID, ResearchState> byOwner = new Object2ObjectOpenHashMap<>();
    private ResearchTree index;
    /** Rises whenever a remembered owner's team may have changed. */
    private int membershipVersion;

    ResearchData(TreeSpec tree, List<ResearchState.Saved> saved) {
        this.tree = tree;
        this.index = tree.empty();
        for (ResearchState.Saved team : saved) {
            teams.put(team.team(), ResearchState.load(this, team));
        }
    }

    static Codec<ResearchData> codec(TreeSpec tree) {
        return RecordCodecBuilder
                .create(instance -> instance
                        .group(ResearchState.Saved.CODEC.listOf().optionalFieldOf("teams", List.of())
                                .forGetter(ResearchData::saved))
                        .apply(instance, saved -> new ResearchData(tree, saved)));
    }

    private List<ResearchState.Saved> saved() {
        List<ResearchState.Saved> saved = new ArrayList<>(teams.size());
        for (ResearchState state : teams.values()) {
            if (!state.empty()) {
                saved.add(state.save());
            }
        }
        return saved;
    }

    /** Uses {@code value} as the loaded tree; the server's data gets its registry's index when first looked up. */
    void index(ResearchTree value) {
        this.index = value;
    }

    /** The tree this data belongs to. */
    public TreeSpec tree() {
        return tree;
    }

    /** The tree as loaded in this world. */
    public ResearchTree index() {
        return index;
    }

    /**
     * The progress of the team {@code owner} (a player or a machine's owner) is on: {@link Teams#teamOf}, or the owner
     * themself in a {@link ResearchScope#PLAYER} tree. Remembered per owner until their team changes; a team with no
     * progress yet gets an empty state. The nil UUID (no owner) has a state of its own that gates never ask.
     */
    public ResearchState stateOf(UUID owner) {
        ResearchState state = byOwner.get(owner);
        if (state == null) {
            state = team(tree.scope() == ResearchScope.PLAYER ? owner : Teams.teamOf(owner));
            byOwner.put(owner, state);
        }
        return state;
    }

    /** The progress of team {@code team}, created empty when the team has none yet. */
    public ResearchState team(UUID team) {
        ResearchState state = teams.get(team);
        if (state == null) {
            state = new ResearchState(this, team);
            teams.put(team, state);
        }
        return state;
    }

    /** The progress of team {@code team}, or empty when it has none. */
    public Optional<ResearchState> existing(UUID team) {
        return Optional.ofNullable(teams.get(team));
    }

    /** Every team with a state, in the order first seen; unmodifiable view. */
    public Collection<ResearchState> teams() {
        return Collections.unmodifiableCollection(teams.values());
    }

    /** Rises whenever a remembered owner's team may have changed; cached answers compare it. */
    public int membershipVersion() {
        return membershipVersion;
    }

    /**
     * Looks {@code player}'s team up again now; whether it differs from the remembered one (then cached answers are
     * dropped as on a team change). A player not remembered yet is only looked up.
     */
    boolean recheck(UUID player) {
        ResearchState before = byOwner.remove(player);
        ResearchState now = stateOf(player);
        if (before == null || before == now) {
            return false;
        }
        membershipVersion++;
        return true;
    }

    /** {@code player}'s team may have changed: look it up again next time. */
    void teamChanged(UUID player) {
        byOwner.remove(player);
        membershipVersion++;
    }
}
