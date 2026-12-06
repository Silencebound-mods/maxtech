package dev.silencebound.maxtech.lib.api.text;

import org.jetbrains.annotations.ApiStatus;

/**
 * The small icons before a {@link TooltipBuilder#stat stat row} or in a {@link TooltipChip chip}: 7 by 7 pixel glyphs
 * in their own colour, drawn with fills, so they need no textures. Text-only views leave them out. The set is Lib's;
 * ask for a new one there rather than drawing your own, so every MaxTech tooltip uses the same marks.
 */
@ApiStatus.Experimental
public enum TooltipIcon {
    /** Bytes and memory: a chip. Cyan. */
    BYTES(0xFF3FC3E0, ".#.#.#.", "#######", "#.....#", "#.###.#", "#.....#", "#######", ".#.#.#."),
    /** Kinds or types held: four boxes. Violet. */
    KINDS(0xFF9B8CF0, "###.###", "#.#.#.#", "###.###", ".......", "###.###", "#.#.#.#", "###.###"),
    /** Energy: a bolt. Amber. */
    ENERGY(0xFFF0AA3C, "...##..", "..##...", ".##....", "#######", "....##.", "...##..", "..##..."),
    /** Fluids: a drop. Blue. */
    FLUID(0xFF3A6FE0, "...#...", "..###..", ".#####.", ".#####.", "#######", "#######", ".#####."),
    /** Cells or slots held: a stack of bays. Green. */
    CELLS(0xFF5CE08A, "#######", "#.....#", "#######", "#.....#", "#######", "#.....#", "#######"),
    /** Priority or order: an arrow up. Red. */
    PRIORITY(0xFFE05A5A, "...#...", "..###..", ".#####.", "#######", "..###..", "..###..", "..###.."),
    /** Range and links: a signal. Green. */
    RANGE(0xFF5CE08A, ".#####.", "#.....#", "..###..", ".#...#.", "...#...", "..#.#..", "...#..."),
    /** Luck and chance: a clover. Green. */
    CLOVER(0xFF55FF55, ".##.##.", "#######", ".#####.", "..###..", ".#####.", "#######", ".##.##."),
    /** Cost and saving: a coin. Aqua. */
    COIN(0xFF55FFFF, ".#####.", "#.....#", "#..#..#", "#.###.#", "#..#..#", "#.....#", ".#####."),
    /** Toughness and protection: a shield. Gold. */
    SHIELD(0xFFFFAA00, "#######", "#.....#", "#.....#", "#.....#", ".#...#.", "..#.#..", "...#..."),
    /** A met requirement: a tick. Green. */
    TICK(0xFF5CE08A, ".......", ".....##", "....##.", "#..##..", ".####..", "..##...", "......."),
    /** An unmet requirement: a cross. Red. */
    CROSS(0xFFE05A5A, ".......", "##...##", ".##.##.", "..###..", ".##.##.", "##...##", ".......");

    /** The glyphs' width and height in pixels. */
    public static final int SIZE = 7;

    private final int argb;
    /** Bit {@code y * SIZE + x} is the pixel at ({@code x}, {@code y}). */
    private final long pixels;

    TooltipIcon(int argb, String... rows) {
        this.argb = argb;
        long bits = 0;
        for (int y = 0; y < rows.length; y++) {
            for (int x = 0; x < rows[y].length(); x++) {
                if (rows[y].charAt(x) == '#') {
                    bits |= 1L << (y * SIZE + x);
                }
            }
        }
        this.pixels = bits;
    }

    /** The icon's colour (ARGB). */
    public int argb() {
        return argb;
    }

    /** Whether the glyph has a pixel at ({@code x}, {@code y}), both from 0 to {@link #SIZE} - 1 from the top left. */
    public boolean pixel(int x, int y) {
        return x >= 0 && y >= 0 && x < SIZE && y < SIZE && (pixels & (1L << (y * SIZE + x))) != 0;
    }
}
