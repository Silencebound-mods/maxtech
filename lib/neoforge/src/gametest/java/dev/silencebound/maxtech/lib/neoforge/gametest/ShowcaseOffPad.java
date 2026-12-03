package dev.silencebound.maxtech.lib.neoforge.gametest;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.showcase.PadTemplate;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import dev.silencebound.maxtech.lib.api.showcase.StationPad;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;

/**
 * Two test stations that break the pad template while {@link #messy} is set, for the layout check's GameTests: one
 * spills above the pad's height and below its floor and digs a hole in the machinery platform, the other blocks the
 * walkway in front of the pad. Clean, each is an empty pad. Test data, so the texts are literals.
 */
final class ShowcaseOffPad {
    static final ResourceLocation SPILL = MaxtechLib.id("test_spill");
    static final ResourceLocation BLOCKER = MaxtechLib.id("test_blocker");
    /** Pad-local spot above the pad's height the spill station fills. */
    static final BlockPos ABOVE = new BlockPos(7, PadTemplate.HEIGHT + 5, 7);
    /** Pad-local spot below the pad's floor the spill station fills. */
    static final BlockPos BELOW = new BlockPos(7, -4, 7);
    /** Pad-local spot in the machinery platform the spill station digs out. */
    static final BlockPos HOLE = new BlockPos(7, 0, 11);
    /** Pad-local spot on the walkway the blocker fills. */
    static final BlockPos WALKWAY = new BlockPos(-1, 0, 3);
    /** Makes both stations break the template; tests set it back. */
    static volatile boolean messy;

    static {
        Showcases.register(ShowcaseStation.builder(SPILL, ShowcaseExample.AREA).version(1)
                .title(Component.literal("Spill")).build(pad -> {
                    if (messy) {
                        set(pad, ABOVE);
                        set(pad, BELOW);
                        pad.level().removeBlock(pad.at(HOLE.getX(), HOLE.getY(), HOLE.getZ()), false);
                    }
                }));
        Showcases.register(ShowcaseStation.builder(BLOCKER, ShowcaseExample.AREA).version(1)
                .title(Component.literal("Blocker")).build(pad -> {
                    if (messy) {
                        set(pad, WALKWAY);
                    }
                }));
    }

    private ShowcaseOffPad() {
    }

    /** Loads the class, which registers the stations. */
    static void touch() {
    }

    private static void set(StationPad pad, BlockPos local) {
        pad.level().setBlockAndUpdate(pad.at(local.getX(), local.getY(), local.getZ()),
                Blocks.STONE.defaultBlockState());
    }
}
