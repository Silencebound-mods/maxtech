/**
 * Input values that Lib's GUI api passes to mod code
 * ({@link dev.silencebound.maxtech.lib.api.client.gui.input.ButtonPress}), so api signatures name no Minecraft 1.21.1
 * stand-in for 26.1's input events (ADR-0020). Overrides of the widget base classes' input methods still take the
 * game's events; they belong to the GUI drawing classes, experimental like the rest of {@code lib.api.client.gui}.
 * Experimental; client thread only.
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.lib.api.client.gui.input;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
