/**
 * The showcase: a mod registers stations ({@link ShowcaseStation}) in areas ({@link ShowcaseArea}), and Lib builds them
 * on pads of one fixed template ({@link PadTemplate}, {@link PadZone}) in a showroom hall in its own void dimension,
 * with a menu, a checklist per station, camera spots for screenshots and a smoke test that runs each station's
 * {@link StepCheck}s. Ops and players in creative use it; it never touches other dimensions. Register everything with
 * {@link Showcases} during mod construction. Experimental (Lib 0.37.0; `PadZone.PLATFORM` 0.38.0) until Storage's and
 * Farms' stations run on it.
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.lib.api.showcase;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
