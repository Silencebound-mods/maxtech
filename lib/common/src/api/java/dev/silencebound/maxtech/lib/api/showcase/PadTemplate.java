package dev.silencebound.maxtech.lib.api.showcase;

import org.jetbrains.annotations.ApiStatus;

/**
 * The one pad template every station is built on, so stations look planned and alike. A pad is {@link #SIZE} blocks
 * square; its front is the north edge, on the walkway. Pad-local coordinates count x east from the west edge, z south
 * from the front edge and y up from the top of the floor (the floor is y -1). Lib puts the station's sign at
 * {@link #SIGN_X} and the checklist post (a lectern) at {@link #POST_X} on the front edge; the player arrives at the
 * front centre, between them, looking in. Build scripts place into the zones of {@link PadZone}: controls front centre,
 * outputs to the player's right (west), inputs to the left (east), machinery on a raised platform at the back and
 * cables in the floor and, under the machinery, in the platform. Constants only.
 */
@ApiStatus.Experimental
public final class PadTemplate {
    /** Width and depth of a pad, in blocks. */
    public static final int SIZE = 15;
    /** Height of the space above the floor a station may use: y 0 to {@code HEIGHT - 1}. */
    public static final int HEIGHT = 8;
    /** Width of the walkway around every pad, which a station leaves free. */
    public static final int WALKWAY = 2;
    /** Where the station's sign stands on the front edge (z 0, y 0). */
    public static final int SIGN_X = 5;
    /** Where the checklist post (a lectern) stands on the front edge (z 0, y 0); using it opens the checklist. */
    public static final int POST_X = 9;
    /** Where the player arrives: x of the front centre; they look south into the pad. */
    public static final double STAND_X = SIZE / 2.0;
    /** Where the player arrives: z of the front centre, on the front edge. */
    public static final double STAND_Z = 0.5;

    private PadTemplate() {
    }
}
