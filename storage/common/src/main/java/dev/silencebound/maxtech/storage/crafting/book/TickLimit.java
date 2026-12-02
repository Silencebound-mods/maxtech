package dev.silencebound.maxtech.storage.crafting.book;

import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.UUID;
import net.minecraft.world.entity.player.Player;

/**
 * One request of a kind per player per game tick, for the tab's payloads; each kind has its own limit, so an edit in
 * the tick of a page request still goes through. Keeps only players who sent one; {@link #clear()} when the server
 * stops. Server thread.
 */
public final class TickLimit {
    private final Object2LongOpenHashMap<UUID> last = new Object2LongOpenHashMap<>();

    public TickLimit() {
        last.defaultReturnValue(Long.MIN_VALUE);
    }

    /** Whether {@code player} may send one now; counts it when so. */
    public boolean allowed(Player player) {
        long tick = player.level().getGameTime();
        return last.put(player.getUUID(), tick) != tick;
    }

    /** Forgets every player. */
    public void clear() {
        last.clear();
    }
}
