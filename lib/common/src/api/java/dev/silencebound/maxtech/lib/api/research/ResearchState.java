package dev.silencebound.maxtech.lib.api.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import java.util.BitSet;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * One team's progress in one tree: completed entries, counters, points, skip tokens and named "seen" sets (for example
 * the kinds a team discovered or the advancements already credited). The team is a
 * {@link dev.silencebound.maxtech.lib.api.team.Teams} team id, or a player's UUID in a {@link ResearchScope#PLAYER}
 * tree. Completed ids of entries a data pack removed are kept, so they count again when the entry comes back.
 * <p>
 * Threading: server thread only. Read here; changes go through {@link Research}, which marks the save dirty and raises
 * {@link #revision}.
 */
@ApiStatus.Experimental
public final class ResearchState {
    private final UUID team;
    final Set<ResourceLocation> completed = new ObjectLinkedOpenHashSet<>();
    final Object2LongOpenHashMap<String> counters = new Object2LongOpenHashMap<>();
    long points;
    /** Points earned since the last skip token they paid for. */
    long tokenProgress;
    int tokens;
    final Map<String, Set<ResourceLocation>> seen = new LinkedHashMap<>();
    private final ResearchData data;
    private int revision;
    /** The completed entries as bits by index of {@link #bitsFor}; rebuilt when the index changes. */
    private final BitSet bits = new BitSet();
    private @Nullable ResearchTree bitsFor;

    ResearchState(ResearchData data, UUID team) {
        this.data = data;
        this.team = team;
    }

    /** The saved fields, read into a state of {@code data} with the tree's renames and gated entries applied. */
    record Saved(UUID team, List<ResourceLocation> completed, Map<String, Long> counters, long points,
            long tokenProgress, int tokens, Map<String, List<ResourceLocation>> seen) {
        static final Codec<Saved> CODEC = RecordCodecBuilder
                .create(instance -> instance
                        .group(UUIDUtil.CODEC.fieldOf("team").forGetter(Saved::team),
                                ResourceLocation.CODEC.listOf().optionalFieldOf("completed", List.of())
                                        .forGetter(Saved::completed),
                                Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("counters", Map.of())
                                        .forGetter(Saved::counters),
                                Codec.LONG.optionalFieldOf("points", 0L).forGetter(Saved::points),
                                Codec.LONG.optionalFieldOf("token_progress", 0L).forGetter(Saved::tokenProgress),
                                Codec.INT.optionalFieldOf("tokens", 0).forGetter(Saved::tokens),
                                Codec.unboundedMap(Codec.STRING, ResourceLocation.CODEC.listOf())
                                        .optionalFieldOf("seen", Map.of()).forGetter(Saved::seen))
                        .apply(instance, Saved::new));
    }

    static ResearchState load(ResearchData data, Saved saved) {
        ResearchState state = new ResearchState(data, saved.team);
        TreeSpec spec = data.tree();
        for (ResourceLocation id : saved.completed) {
            state.completed.add(id);
            ResourceLocation renamed = spec.renames().get(id);
            if (renamed != null) {
                state.completed.add(renamed);
            }
        }
        int tokens = saved.tokens;
        // A completed entry whose new prerequisite gates its unlocks is held back as a skip token.
        for (Map.Entry<ResourceLocation, ResourceLocation> gated : spec.gated().entrySet()) {
            if (state.completed.contains(gated.getKey()) && !state.completed.contains(gated.getValue())) {
                state.completed.remove(gated.getKey());
                tokens++;
            }
        }
        state.counters.putAll(saved.counters);
        state.points = saved.points;
        state.tokenProgress = saved.tokenProgress;
        state.tokens = tokens;
        for (Map.Entry<String, List<ResourceLocation>> set : saved.seen.entrySet()) {
            state.seen.put(set.getKey(), new ObjectLinkedOpenHashSet<>(set.getValue()));
        }
        return state;
    }

    Saved save() {
        Map<String, List<ResourceLocation>> sets = new LinkedHashMap<>();
        for (Map.Entry<String, Set<ResourceLocation>> set : seen.entrySet()) {
            sets.put(set.getKey(), List.copyOf(set.getValue()));
        }
        return new Saved(team, List.copyOf(completed), Map.copyOf(counters), points, tokenProgress, tokens, sets);
    }

    /** Whether nothing was ever recorded, so the state need not be saved. */
    boolean empty() {
        return completed.isEmpty() && counters.isEmpty() && points == 0 && tokenProgress == 0 && tokens == 0
                && seen.isEmpty();
    }

    /** Marks the save dirty and counts the change. */
    void dirty() {
        revision++;
        data.setDirty();
    }

    /** The completed entries as bits by {@code index}'s entry indices, start entries included; no allocation. */
    BitSet bits(ResearchTree index) {
        if (bitsFor != index) {
            bits.clear();
            List<ResearchTree.Entry> entries = index.entries();
            for (int i = 0; i < entries.size(); i++) {
                ResearchTree.Entry entry = entries.get(i);
                if (entry.start() || completed.contains(entry.id())) {
                    bits.set(i);
                }
            }
            bitsFor = index;
        }
        return bits;
    }

    /** Clears the bit of an entry whose completion was taken back. */
    void revokedBit(ResearchTree index, int bit) {
        bits(index).clear(bit);
    }

    /** Forgets all progress; the bits are rebuilt on the next read. */
    void clear() {
        completed.clear();
        counters.clear();
        points = 0;
        tokenProgress = 0;
        tokens = 0;
        seen.clear();
        bitsFor = null;
    }

    /**
     * Takes {@code other}'s progress as well (a legacy team, {@link LegacyImport}): completed entries and seen sets
     * united, the higher of each counter kept, points, token progress and tokens added.
     */
    void absorb(ResearchState other) {
        completed.addAll(other.completed);
        for (Object2LongMap.Entry<String> counter : other.counters.object2LongEntrySet()) {
            long mine = counters.getLong(counter.getKey());
            counters.put(counter.getKey(), Math.max(mine, counter.getLongValue()));
        }
        points = Research.saturatedAdd(points, other.points);
        tokenProgress = Research.saturatedAdd(tokenProgress, other.tokenProgress);
        tokens = tokens + other.tokens < tokens ? Integer.MAX_VALUE : tokens + other.tokens;
        for (Map.Entry<String, Set<ResourceLocation>> set : other.seen.entrySet()) {
            seen.computeIfAbsent(set.getKey(), name -> new ObjectLinkedOpenHashSet<>()).addAll(set.getValue());
        }
        bitsFor = null;
        dirty();
    }

    /** Sets the bit of a newly completed entry. */
    void completedBit(ResearchTree index, int bit) {
        bits(index).set(bit);
    }

    /** The team id (a player's UUID in a {@link ResearchScope#PLAYER} tree). */
    public UUID team() {
        return team;
    }

    /** The tree this progress belongs to. */
    public TreeSpec tree() {
        return data.tree();
    }

    /** The saved data holding this state. */
    public ResearchData data() {
        return data;
    }

    /** Rises with every change of this team's progress, so a view or a cached answer knows when to look again. */
    public int revision() {
        return revision;
    }

    /**
     * Whether entry {@code id} was completed; start entries are complete without being listed (see
     * {@link Research#isComplete}).
     */
    public boolean completed(ResourceLocation id) {
        return completed.contains(id);
    }

    /** The completed entry ids, start entries left out; unmodifiable view. */
    public Set<ResourceLocation> completed() {
        return Collections.unmodifiableSet(completed);
    }

    /** The value of counter {@code name}; 0 before anything was counted. */
    public long counter(String name) {
        return counters.getLong(name);
    }

    /** Unspent points. */
    public long points() {
        return points;
    }

    /** Points earned towards the next skip token. */
    public long tokenProgress() {
        return tokenProgress;
    }

    /** Unspent skip tokens. */
    public int tokens() {
        return tokens;
    }

    /** The ids in the seen set {@code name}; empty when nothing was seen. Unmodifiable view. */
    public Set<ResourceLocation> seen(String name) {
        Set<ResourceLocation> set = seen.get(name);
        return set == null ? Set.of() : Collections.unmodifiableSet(set);
    }

    @Override
    public String toString() {
        return "ResearchState[" + data.tree().id() + ", " + team + "]";
    }
}
