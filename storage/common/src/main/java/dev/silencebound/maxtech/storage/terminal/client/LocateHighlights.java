package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.lib.highlight.HighlightRequest;
import dev.silencebound.maxtech.lib.highlight.HighlightStore;
import dev.silencebound.maxtech.lib.highlight.Highlights;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.terminal.ItemLocator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * What the locate shows in the world: the outlines of the blocks through walls (Lib's Locate channel, so a new locate
 * replaces the last) and a line from the player to each, drawn again every client tick from the player's current
 * position for as long as the outlines stay, so it follows the player. All client-side from the panel's data; nothing
 * runs once the time is up. Client thread.
 */
public final class LocateHighlights {
    static final ResourceLocation LINE_CHANNEL = MaxtechStorage.id("locate_line");
    /** The line's colour: the outline's cyan, a little see-through. */
    private static final int LINE_COLOUR = 0xC040E0FF;
    /** Ticks a line request lasts; it is replaced every tick, so it only has to outlive a missed one. */
    private static final int LINE_TICKS = 3;

    private static List<BlockPos> targets = List.of();
    private static int ticksLeft;

    private LocateHighlights() {
    }

    /** Outlines {@code blocks} and starts the lines to them, replacing what was shown. */
    public static void show(List<BlockPos> blocks) {
        targets = List.copyOf(blocks);
        ticksLeft = blocks.isEmpty() ? 0 : ItemLocator.LOCATE_TICKS;
        HighlightRequest.Builder boxes = HighlightRequest.builder(Highlights.LOCATE).throughWalls(true)
                .duration(ItemLocator.LOCATE_TICKS);
        for (BlockPos pos : targets) {
            boxes.block(pos, Highlights.LOCATE_COLOUR);
        }
        HighlightStore.client().show(boxes.build());
        if (blocks.isEmpty()) {
            HighlightStore.client().clear(LINE_CHANNEL);
        }
    }

    /** Whether lines are being drawn. */
    public static boolean active() {
        return ticksLeft > 0;
    }

    /** Draws the lines from {@code from} to the targets for this tick; a client tick, a no-op once the time is up. */
    public static void tick(Vec3 from) {
        if (ticksLeft <= 0) {
            return;
        }
        ticksLeft--;
        HighlightRequest.Builder lines = HighlightRequest.builder(LINE_CHANNEL).throughWalls(true).duration(LINE_TICKS);
        for (BlockPos pos : targets) {
            lines.line(from, pos.getCenter(), LINE_COLOUR);
        }
        HighlightStore.client().show(lines.build());
    }

    /** Stops the lines, as when leaving the world. */
    public static void stop() {
        ticksLeft = 0;
        targets = List.of();
    }
}
