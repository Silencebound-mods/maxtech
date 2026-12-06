package dev.silencebound.maxtech.farms.vat;

/**
 * What a gel vat's cage shows, packed in an int the core block sends to clients: the collar's tone (the bottom ring of
 * bars, lit in the state colour) in the low bits and whether gel fills the cage. Any thread.
 */
public final class VatLook {
    /** Collar dim: no specimen. */
    public static final int IDLE = 0;
    /** Collar mint: the vat runs. */
    public static final int RUNNING = 1;
    /** Collar amber: it holds a specimen but does not run (size, lab, medium, research). */
    public static final int WARN = 2;
    /** Bit set while gel fills the cage: the vat holds a specimen. */
    public static final int GEL = 4;
    /**
     * Bit set while the vat is formed: a filled box with one controller at the lower centre of a side; the client draws
     * the collar, floor, bars, gel and mob only then.
     */
    public static final int BOX = 8;
    private static final int TONE_MASK = 3;

    private VatLook() {
    }

    /** The look of {@code vat} in {@code status}. Server thread. */
    static int of(GelVat vat, VatStatus status) {
        int tone = switch (status) {
            case EMPTY -> IDLE;
            case RUNNING -> RUNNING;
            default -> WARN;
        };
        int look = vat.isFormedBox() ? tone | BOX : tone;
        return vat.dangerClass() == null ? look : look | GEL;
    }

    /** The collar's tone in {@code look}: {@link #IDLE}, {@link #RUNNING} or {@link #WARN}. */
    public static int tone(int look) {
        return look & TONE_MASK;
    }

    /** Whether the vat is a formed box in {@code look}. */
    public static boolean box(int look) {
        return (look & BOX) != 0;
    }

    /** Whether gel fills the cage in {@code look}. */
    public static boolean gel(int look) {
        return (look & GEL) != 0;
    }
}
