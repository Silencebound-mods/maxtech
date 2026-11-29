package dev.silencebound.maxtech.storage.tool.copier;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Who is in the display copier's pick mode and which display they chose. Kept in memory on the server only, so a
 * restart ends it. It also ends when the player logs out ({@link #forget}), picks another hotbar slot than the one the
 * tool was in, or after {@link #TIMEOUT_TICKS} without use. Server thread.
 */
public final class DisplayPickState {
    /** A pick mode that was not used for this long ends (one minute). */
    public static final long TIMEOUT_TICKS = 1200;

    private static final class Pick {
        final int slot;
        long expires;
        @Nullable
        BlockPos display;
        @Nullable
        ResourceKey<Level> dimension;

        Pick(int slot, long expires) {
            this.slot = slot;
            this.expires = expires;
        }
    }

    private static final Map<UUID, Pick> PICKS = new HashMap<>();

    private DisplayPickState() {
    }

    /** Starts the pick mode, or ends it when it runs; returns whether it runs now. */
    public static boolean toggle(Player player, long time) {
        if (active(player, time)) {
            PICKS.remove(player.getUUID());
            return false;
        }
        PICKS.put(player.getUUID(), new Pick(player.getInventory().getSelectedSlot(), time + TIMEOUT_TICKS));
        return true;
    }

    /** Whether {@code player} is in the pick mode with the tool still in the hotbar slot it started in. */
    public static boolean active(Player player, long time) {
        Pick pick = PICKS.get(player.getUUID());
        if (pick == null) {
            return false;
        }
        if (time > pick.expires || pick.slot != player.getInventory().getSelectedSlot()) {
            PICKS.remove(player.getUUID());
            return false;
        }
        return true;
    }

    /** Remembers the display {@code player} chose, in {@code dimension}, and keeps the mode running. */
    public static void select(Player player, BlockPos display, ResourceKey<Level> dimension, long time) {
        Pick pick = PICKS.get(player.getUUID());
        if (pick != null) {
            pick.display = display;
            pick.dimension = dimension;
            pick.expires = time + TIMEOUT_TICKS;
        }
    }

    /** The display {@code player} chose in {@code dimension}, or null (none chosen, or chosen in another dimension). */
    public static @Nullable BlockPos selected(Player player, ResourceKey<Level> dimension) {
        Pick pick = PICKS.get(player.getUUID());
        return pick == null || !dimension.equals(pick.dimension) ? null : pick.display;
    }

    /** Ends the mode (the player picked or left). */
    public static void end(Player player) {
        PICKS.remove(player.getUUID());
    }

    /** The player logged out. */
    public static void forget(UUID player) {
        PICKS.remove(player);
    }

    /** The server stopped. */
    public static void clear() {
        PICKS.clear();
    }
}
