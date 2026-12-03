package dev.silencebound.maxtech.lib.api.showcase;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.ApiStatus;

/**
 * The floor colour of an area's pads: concrete of the colour with a one-block border of a lighter block, so stations of
 * one area read as a group from across the hall. Immutable; any thread.
 */
@ApiStatus.Experimental
public enum FloorColor {
    /** Grey with a light grey border. */
    GREY,
    /** Blue with a light blue border. */
    BLUE,
    /** Purple with a magenta border. */
    PURPLE,
    /** Green with a lime border. */
    GREEN,
    /** Cyan with a light blue border. */
    CYAN,
    /** Orange with a yellow border. */
    ORANGE,
    /** Red with a pink border. */
    RED,
    /** Brown with a white border. */
    BROWN;

    /** The block of the pad's inside. */
    public Block floor() {
        return switch (this) {
            case GREY -> Blocks.GRAY_CONCRETE;
            case BLUE -> Blocks.BLUE_CONCRETE;
            case PURPLE -> Blocks.PURPLE_CONCRETE;
            case GREEN -> Blocks.GREEN_CONCRETE;
            case CYAN -> Blocks.CYAN_CONCRETE;
            case ORANGE -> Blocks.ORANGE_CONCRETE;
            case RED -> Blocks.RED_CONCRETE;
            case BROWN -> Blocks.BROWN_CONCRETE;
        };
    }

    /** The lighter block of the pad's outer ring. */
    public Block border() {
        return switch (this) {
            case GREY -> Blocks.LIGHT_GRAY_CONCRETE;
            case BLUE, CYAN -> Blocks.LIGHT_BLUE_CONCRETE;
            case PURPLE -> Blocks.MAGENTA_CONCRETE;
            case GREEN -> Blocks.LIME_CONCRETE;
            case ORANGE -> Blocks.YELLOW_CONCRETE;
            case RED -> Blocks.PINK_CONCRETE;
            case BROWN -> Blocks.WHITE_CONCRETE;
        };
    }
}
