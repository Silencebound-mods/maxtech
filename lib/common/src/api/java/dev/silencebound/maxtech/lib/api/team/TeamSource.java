package dev.silencebound.maxtech.lib.api.team;

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.ApiStatus;

/**
 * One team mod's answer to "which team is this player on", registered with {@link Teams#register(TeamSource, int)}.
 * Team ids are UUIDs: a source whose teams have UUIDs (FTB Teams, Open Parties and Claims) returns them; a source whose
 * teams have names (vanilla scoreboard teams) returns a name-based UUID with its own prefix, such as
 * {@code UUID.nameUUIDFromBytes(("scoreboard:" + name).getBytes(UTF_8))}, so its ids never equal another source's. A
 * team id must be stable and never equal a player's UUID: a team mod that models a player alone as a team named after
 * the player (FTB Teams' player teams) answers empty for it instead. When a player's team changes, the source calls
 * {@link Teams#changed(UUID)}.
 * <p>
 * Threading: called on the server thread; must not block and should answer from memory.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface TeamSource {
    /**
     * The id of the team {@code player} is on, or empty when this source puts the player on no shared team (unknown
     * player, a team of one, or the team mod's data not loaded), so that the next source, or the player alone, counts.
     */
    Optional<UUID> teamOf(UUID player);
}
