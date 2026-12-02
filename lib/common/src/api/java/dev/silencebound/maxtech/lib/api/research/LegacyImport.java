package dev.silencebound.maxtech.lib.api.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.ApiStatus;

/**
 * Reads the research progress a mod saved on its own before its tree moved to Lib, given to
 * {@link TreeSpec.Builder#legacyImport}. Lib calls it once, the first time a world loads the tree without a Lib save of
 * it, and keeps what it returns in the tree's save as legacy teams until their members are known: the first time a
 * listed member's Lib team is looked up ({@link ResearchData#stateOf}), that team takes the progress of the member's
 * legacy team, so a team mod whose data loads late still gets the right teams. A Lib team takes each legacy team once;
 * two legacy teams reaching one Lib team merge (entries and seen sets united, the highest counters kept, points and
 * tokens added), and members of one legacy team who are now on different Lib teams each bring its progress to theirs.
 * The tree's renames and gated entries apply as on any load. The mod's old files are only read, never changed. When
 * {@link #load} throws, Lib starts the tree without the legacy progress and calls it again on the next start. A Lib
 * save of the tree that cannot be read falls back to fresh data, so the old progress is imported again from the old
 * files: a recovery that brings back the progress as it was before the move to Lib, not what was earned since.
 * <p>
 * Threading: {@link #load} runs on the server thread, while the tree's data loads.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface LegacyImport {
    /** The legacy teams saved in {@code server}'s world, oldest first; empty when there are none. */
    List<Team> load(MinecraftServer server);

    /**
     * One team as the mod saved it. Immutable; any thread.
     *
     * @param anchor
     *            the player the team was anchored on, its id in the old save
     * @param created
     *            its age; lower is older
     * @param members
     *            the players it listed, the anchor included
     * @param completed
     *            the entries it completed
     * @param counters
     *            its counters by {@link CounterOption#counter} name
     * @param points
     *            unspent points
     * @param tokenProgress
     *            points earned towards the next skip token
     * @param tokens
     *            unspent skip tokens
     * @param seen
     *            its seen sets by name ({@link Research#see})
     */
    record Team(UUID anchor, long created, Set<UUID> members, List<ResourceLocation> completed,
            Map<String, Long> counters, long points, long tokenProgress, int tokens,
            Map<String, List<ResourceLocation>> seen) {
        /** How a team is kept in the tree's save until its members are known. */
        static final Codec<Team> CODEC = RecordCodecBuilder
                .create(instance -> instance
                        .group(UUIDUtil.CODEC.fieldOf("anchor").forGetter(Team::anchor),
                                Codec.LONG.optionalFieldOf("created", 0L).forGetter(Team::created),
                                UUIDUtil.CODEC_SET.optionalFieldOf("members", Set.of()).forGetter(Team::members),
                                ResourceLocation.CODEC.listOf().optionalFieldOf("completed", List.of())
                                        .forGetter(Team::completed),
                                Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("counters", Map.of())
                                        .forGetter(Team::counters),
                                Codec.LONG.optionalFieldOf("points", 0L).forGetter(Team::points),
                                Codec.LONG.optionalFieldOf("token_progress", 0L).forGetter(Team::tokenProgress),
                                Codec.INT.optionalFieldOf("tokens", 0).forGetter(Team::tokens),
                                Codec.unboundedMap(Codec.STRING, ResourceLocation.CODEC.listOf())
                                        .optionalFieldOf("seen", Map.of()).forGetter(Team::seen))
                        .apply(instance, Team::new));

        /** Copies the collections, so the team stays immutable. */
        public Team {
            members = Set.copyOf(members);
            completed = List.copyOf(completed);
            counters = Map.copyOf(counters);
            seen = Map.copyOf(seen);
        }
    }
}
