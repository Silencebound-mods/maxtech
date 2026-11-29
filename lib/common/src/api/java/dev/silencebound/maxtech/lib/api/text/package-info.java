/**
 * Text helpers for MaxTech that code on either side may use: {@link dev.silencebound.maxtech.lib.api.text.TextFit} fits
 * text into a width with an ellipsis (moved out of {@code lib.api.client.gui} in Lib 0.15.0 so the client package holds
 * client classes only), and {@link dev.silencebound.maxtech.lib.api.text.Tooltips} builds item tooltips that are plain
 * text lines everywhere and drawn with icons, bars and detail levels on the client (Lib 0.16.0), content previews and
 * comparison with a held item (Lib 0.18.0). Experimental until Farms (FM1) settles the GUI toolkit (ADR-0016).
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.lib.api.text;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
