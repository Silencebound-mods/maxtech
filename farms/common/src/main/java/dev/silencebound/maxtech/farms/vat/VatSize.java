package dev.silencebound.maxtech.farms.vat;

/**
 * The box a gel vat must be for a mob: {@code width} x {@code width} blocks across and {@code height} blocks high, the
 * mob's hitbox rounded up (owner 2026-12-05). A mob whose box has a side over the vat size cap ({@code vat.maxSize})
 * fits only shrunk: scaled evenly until its largest side is the cap, then rounded up again (an ender dragon's 16 x 8
 * hitbox is a 5 x 5 x 3 vat at cap 5). Immutable; any thread.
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

    /** The box of a {@code width} x {@code height} hitbox: each side rounded up, at least 1. */
    public static VatSize of(double width, double height) {
        return new VatSize(blocks(width), blocks(height));
    }

    /**
     * The box of a {@code width} x {@code height} hitbox shrunk evenly so its largest side is at most {@code max}: the
     * hitbox scaled by {@code max} over its largest side, then rounded up; the plain box when it fits already.
     */
    public static VatSize shrunk(double width, double height, int max) {
        VatSize box = of(width, height);
        if (box.fits(max)) {
            return box;
        }
        double scale = max / Math.max(width, height);
        return new VatSize(Math.min(max, blocks(width * scale)), Math.min(max, blocks(height * scale)));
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

    /** The box as players read it, {@code "2x2x1"}. */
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
}
