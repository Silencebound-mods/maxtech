package dev.silencebound.maxtech.farms.vat;

/**
 * The box a gel vat must be for a mob: {@code width} x {@code width} blocks across and {@code height} blocks high, the
 * mob's size rounded up, the width to an odd number of blocks (1, 3, 5) so the mob stands in the middle of a block
 * (owner 2026-12-05 and 2026-12-06). A mob whose box has a side over the vat size cap ({@code vat.maxSize}) fits only
 * shrunk: scaled evenly until its largest side is the cap, then rounded up again (an ender dragon's 16 x 8 hitbox is a
 * 5 x 5 x 3 vat at cap 5). Immutable; any thread.
 *
 * @param width
 *            blocks across, in both directions, at least 1
 * @param height
 *            blocks high, at least 1
 */
public record VatSize(int width, int height) {
    /** A hitbox side this little above a whole block still rounds down, so float noise never adds a block. */
    private static final double SLACK = 1.0E-4;

    /** Checks that both sides are at least 1. */
    public VatSize {
        if (width < 1 || height < 1) {
            throw new IllegalArgumentException("A vat is at least 1 x 1 x 1, got " + width + " x " + height);
        }
    }

    /** The box of a {@code width} x {@code height} mob: the width rounded up to an odd number, the height up. */
    public static VatSize of(double width, double height) {
        return new VatSize(oddBlocks(width), blocks(height));
    }

    /**
     * The box of a {@code width} x {@code height} mob shrunk evenly so its largest side is at most {@code max}: the
     * size scaled by {@code max} over its largest side, then rounded up as in {@link #of}, the width to at most the
     * largest odd number not over {@code max}; the plain box when it fits already. A mob no side of which is over
     * {@code max} keeps its size and only loses blocks of width.
     */
    public static VatSize shrunk(double width, double height, int max) {
        VatSize box = of(width, height);
        if (box.fits(max)) {
            return box;
        }
        // Odd widths can put a box over the cap although no side of the mob is (3.5 wide at cap 4 is 5 blocks); such a
        // mob is not scaled up.
        double scale = Math.min(1.0, max / Math.max(width, height));
        int widest = Math.max(1, max % 2 == 0 ? max - 1 : max);
        return new VatSize(Math.min(widest, oddBlocks(width * scale)), Math.min(max, blocks(height * scale)));
    }

    /**
     * How much a mob model with a {@code width} x {@code height} hitbox is scaled to stand in a box of {@code x} by
     * {@code y} (high) by {@code z} blocks: 1 when it fits, else the largest factor that fits it, which for a shrunk
     * vat is the factor {@link #shrunk} scaled the hitbox by. 1 for a hitbox without a size.
     */
    public static float modelScale(int x, int y, int z, float width, float height) {
        float scale = 1F;
        if (width > 0) {
            scale = Math.min(scale, Math.min(x, z) / width);
        }
        if (height > 0) {
            scale = Math.min(scale, y / height);
        }
        return scale;
    }

    /** Whether no side is over {@code max}. */
    public boolean fits(int max) {
        return width <= max && height <= max;
    }

    /** The box as players read it, {@code "3x3x1"}. */
    public String text() {
        return width + "x" + width + "x" + height;
    }

    /** Whether a box of {@code x} by {@code y} (high) by {@code z} blocks is this size. */
    public boolean matches(int x, int y, int z) {
        return x == width && z == width && y == height;
    }

    private static int blocks(double side) {
        return Math.max(1, (int) Math.ceil(side - SLACK));
    }

    /** {@code side} rounded up to an odd number of blocks: 0.9 is 1, 1.4 is 3, 4.0 is 5. */
    static int oddBlocks(double side) {
        int blocks = blocks(side);
        return blocks % 2 == 0 ? blocks + 1 : blocks;
    }
}
