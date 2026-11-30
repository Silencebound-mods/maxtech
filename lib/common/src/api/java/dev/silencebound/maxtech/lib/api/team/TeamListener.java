package dev.silencebound.maxtech.lib.api.team;

import java.util.UUID;
import org.jetbrains.annotations.ApiStatus;

/**
 * Told when a player's team may have changed, added with {@link Teams#addListener}. A user that groups by team keeps
 * its groups and regroups the player's things here instead of asking {@link Teams#teamOf} every tick.
 * <p>
 * Threading: called on the server thread, inside the team mod's own event; must not block.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface TeamListener {
    /** {@code player}'s team may have changed; {@link Teams#teamOf} already answers the new team. */
    void teamChanged(UUID player);
}
