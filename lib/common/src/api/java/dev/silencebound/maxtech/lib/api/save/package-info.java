/**
 * Saving through Lib's api: {@link dev.silencebound.maxtech.lib.api.save.SaveInput} and
 * {@link dev.silencebound.maxtech.lib.api.save.SaveOutput}, the views every api {@code save}/{@code load} method takes,
 * so no stable signature names a Minecraft 1.21.1 stand-in type (ADR-0020); and save versions,
 * {@link dev.silencebound.maxtech.lib.api.save.SaveFormat} with its
 * {@link dev.silencebound.maxtech.lib.api.save.MigrationStep}s (PRD §8.2). The two views are stable; the rest is
 * experimental, each type marked {@code @ApiStatus.Experimental}, and may change in any Lib minor version.
 * {@link dev.silencebound.maxtech.lib.api.save.SaveViews} names the game's saving types and changes with them when Lib
 * moves to a newer Minecraft. Threading: views on the thread that saves or loads, formats from any thread.
 */
@NullMarked
package dev.silencebound.maxtech.lib.api.save;

import org.jspecify.annotations.NullMarked;
