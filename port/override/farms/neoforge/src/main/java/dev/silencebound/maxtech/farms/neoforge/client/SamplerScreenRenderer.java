// port-override: base=c3bf53a005965524
package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.specimen.SpecimenTrait;

/**
 * The sampler's screen colours. Client only.
 * <p>
 * 1.21.1 port: 26.1 draws the sampler's screen on the held tablet's glass through a special item model
 * ({@code SpecialModelRenderer}), which 1.21.1 lacks; the screen is not drawn on 1.21.1 yet (port/README.md,
 * "Differences from 26.1"). {@link SamplerScreenState} still follows the scans, and the colours stay here for it.
 */
public final class SamplerScreenRenderer {
    static final int GREEN = 0x5fe08a;
    static final int CYAN = 0x8ad8e2;
    static final int AMBER = 0xffa94a;
    static final int RED = 0xff6058;
    static final int WHITE = 0xeefcf6;
    static final int DIM = 0x8fb5ab;

    private SamplerScreenRenderer() {
    }

    /** The colour of a trait's marker, as in the mockup. */
    static int traitColor(SpecimenTrait trait) {
        return switch (trait) {
            case LUCKY -> AMBER;
            case FRUGAL -> CYAN;
            case HARDY -> GREEN;
        };
    }
}
