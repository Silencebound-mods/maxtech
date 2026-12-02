package dev.silencebound.maxtech.lib.api.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.team.Teams;
import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.UUIDUtil;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * Every team's progress in one tree, saved in the Overworld's data folder ({@link TreeSpec#savedDataType}), and the
 * owner-to-team lookup research checks use. A player's or machine owner's team is asked from {@link Teams#teamOf} once
 * and remembered until {@link Teams} reports a change for that player, so a check is one map read. It also keeps the
 * tree's legacy teams ({@link LegacyImport}) until each of their members was looked up. Get it with
 * {@link Research#data}.
 * <p>
 * Threading: server thread only.
 */
@ApiStatus.Experimental
public final class ResearchData extends CodecSavedData {
    private static final UUID NIL = new UUID(0L, 0L);
    private final TreeSpec tree;
    private final Object2ObjectLinkedOpenHashMap<UUID, ResearchState> teams = new Object2ObjectLinkedOpenHashMap<>();
    private final Object2ObjectOpenHashMap<UUID, ResearchState> byOwner = new Object2ObjectOpenHashMap<>();
    private ResearchTree index;
    /** Rises whenever a remembered owner's team may have changed. */
    private int membershipVersion;
    /** Legacy teams not every member of which was looked up yet ({@link LegacyImport}), oldest first. */
    private final List<Legacy> legacy = new ArrayList<>();
    /** Each waiting member's legacy team, as the mod's old save decided it. */
    private final Object2ObjectOpenHashMap<UUID, Legacy> legacyOf = new Object2ObjectOpenHashMap<>();
    /** Made new because the world had no save of the tree, so its legacy progress may still need importing. */
    private boolean fresh;
    /** The legacy import failed; it is tried again on the next load. */
    private boolean importPending;
    /** Told when a team took a legacy team's progress; the live data wakes that team's waiting machines. */
    private @Nullable Consumer<ResearchState> adopted;

    /**
     * A legacy team kept until each of its members was looked up: the Lib teams that took its progress already and the
     * members not looked up yet.
     */
    record Legacy(LegacyImport.Team team, Set<UUID> adoptedBy, Set<UUID> waiting) {
        static final Codec<Legacy> CODEC = RecordCodecBuilder.create(instance -> instance
                .group(LegacyImport.Team.CODEC.fieldOf("team").forGetter(Legacy::team),
                        UUIDUtil.CODEC_SET.optionalFieldOf("adopted_by", Set.of()).forGetter(Legacy::adoptedBy),
                        UUIDUtil.CODEC_SET.optionalFieldOf("waiting", Set.of()).forGetter(Legacy::waiting))
                .apply(instance, (team, adoptedBy, waiting) -> new Legacy(team,
                        new ObjectLinkedOpenHashSet<>(adoptedBy), new ObjectLinkedOpenHashSet<>(waiting))));
    }

    ResearchData(TreeSpec tree, List<ResearchState.Saved> saved) {
        this(tree, saved, List.of());
    }

    private ResearchData(TreeSpec tree, List<ResearchState.Saved> saved, List<Legacy> legacy, boolean importPending) {
        this(tree, saved, legacy);
        this.importPending = importPending;
    }

    private ResearchData(TreeSpec tree, List<ResearchState.Saved> saved, List<Legacy> legacy) {
        this.tree = tree;
        this.index = tree.empty();
        for (ResearchState.Saved team : saved) {
            teams.put(team.team(), ResearchState.load(this, team));
        }
        for (Legacy team : legacy) {
            if (!team.waiting().isEmpty()) {
                this.legacy.add(team);
            }
        }
        mapLegacy();
    }

    /** The data of a world that had no save of {@code tree}. */
    static ResearchData fresh(TreeSpec tree) {
        ResearchData data = new ResearchData(tree, List.of());
        data.fresh = true;
        return data;
    }

    static Codec<ResearchData> codec(TreeSpec tree) {
        return RecordCodecBuilder.create(instance -> instance.group(
                ResearchState.Saved.CODEC.listOf().optionalFieldOf("teams", List.of()).forGetter(ResearchData::saved),
                Legacy.CODEC.listOf().optionalFieldOf("legacy", List.of()).forGetter(data -> List.copyOf(data.legacy)),
                Codec.BOOL.optionalFieldOf("import_pending", false).forGetter(data -> data.importPending))
                .apply(instance, (saved, legacy, pending) -> new ResearchData(tree, saved, legacy, pending)));
    }

    /**
     * Whether the tree's legacy progress should be imported now: the data was made new for a world without a save of
     * the tree, or an earlier import failed. True once per load.
     */
    boolean takeImport() {
        boolean due = fresh || importPending;
        fresh = false;
        return due;
    }

    /** Records whether the legacy import failed, so the next load tries again. */
    void importFailed(boolean failed) {
        if (importPending != failed) {
            importPending = failed;
            setDirty();
        }
    }

    /** Sets who is told when a team took a legacy team's progress. */
    void onAdopted(@Nullable Consumer<ResearchState> listener) {
        this.adopted = listener;
    }

    /**
     * Keeps {@code teams}, the progress the tree's mod saved before it moved to Lib, until their members are looked up:
     * then each member's Lib team takes their legacy team's progress ({@link LegacyImport}). Lib calls it when a world
     * first loads the tree; tests call it on live data.
     */
    @ApiStatus.Internal
    public void importLegacy(List<LegacyImport.Team> teams) {
        for (LegacyImport.Team team : teams) {
            if (!team.members().isEmpty() || !team.anchor().equals(NIL)) {
                Set<UUID> waiting = new ObjectLinkedOpenHashSet<>(team.members());
                waiting.add(team.anchor());
                legacy.add(new Legacy(team, new ObjectLinkedOpenHashSet<>(), waiting));
            }
        }
        mapLegacy();
        if (!teams.isEmpty()) {
            setDirty();
        }
    }

    /** How many legacy teams still wait for a member to be looked up; for tests. */
    public int legacyWaiting() {
        return legacy.size();
    }

    /**
     * Maps each waiting player to their legacy team as the old save did: a team listing them as a member (the newest
     * such), else the team anchored on them.
     */
    private void mapLegacy() {
        legacyOf.clear();
        for (Legacy team : legacy) {
            for (UUID member : team.team().members()) {
                if (!member.equals(team.team().anchor()) && team.waiting().contains(member)) {
                    legacyOf.put(member, team);
                }
            }
        }
        for (Legacy team : legacy) {
            UUID anchor = team.team().anchor();
            if (team.waiting().contains(anchor)) {
                legacyOf.putIfAbsent(anchor, team);
            }
        }
    }

    /**
     * {@code owner} was looked up for the first time since the import: {@code state}, their team, takes the progress of
     * their legacy team unless it took it already, and they no longer wait anywhere.
     */
    private void adopt(UUID owner, ResearchState state) {
        Legacy team = legacyOf.remove(owner);
        if (team == null) {
            return;
        }
        if (team.adoptedBy().add(state.team())) {
            LegacyImport.Team old = team.team();
            state.absorb(ResearchState.load(this, new ResearchState.Saved(state.team(), old.completed(), old.counters(),
                    old.points(), old.tokenProgress(), old.tokens(), old.seen())));
            membershipVersion++;
            Consumer<ResearchState> listener = adopted;
            if (listener != null) {
                listener.accept(state);
            }
        }
        for (int i = legacy.size() - 1; i >= 0; i--) {
            Legacy other = legacy.get(i);
            if (other.waiting().remove(owner) && other.waiting().isEmpty()) {
                legacy.remove(i);
            }
        }
        setDirty();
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
            if (!legacyOf.isEmpty()) {
                adopt(owner, state);
            }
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
