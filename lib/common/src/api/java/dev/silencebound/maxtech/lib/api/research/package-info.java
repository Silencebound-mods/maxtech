/**
 * A research engine for MaxTech mods. Each mod registers its own tree ({@link TreeSpec},
 * {@link ResearchTrees#register}) as a synced datapack registry of {@link ResearchEntry}s; a team
 * ({@link dev.silencebound.maxtech.lib.api.team.Teams}) completes an entry by any one of its options
 * ({@link Research}). Progress is saved per tree in the Overworld ({@link ResearchData}); machines check it through a
 * {@link Gate} and sleep on {@link Waiters} instead of polling. Experimental (Lib 0.30.0) until Storage and Farms both
 * run on it.
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.lib.api.research;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
