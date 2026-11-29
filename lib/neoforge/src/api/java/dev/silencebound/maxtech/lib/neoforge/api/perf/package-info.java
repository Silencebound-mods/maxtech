/**
 * Perf GameTest support shared by every mod: {@link PerfBudget} checks a measurement against its budget, retrying once
 * and skipping on a busy machine. In the NeoForge api, so addons on Lib's api jars (Farms) write {@code perf_*}
 * GameTests the same way as Storage. Nothing outside GameTests uses it; server thread only.
 * <p>
 * Experimental until a second addon's perf tests settle it.
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.lib.neoforge.api.perf;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
