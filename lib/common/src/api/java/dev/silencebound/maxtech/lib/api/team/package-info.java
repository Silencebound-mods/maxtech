/**
 * Team ids for players: {@link dev.silencebound.maxtech.lib.api.team.Teams} maps a player's UUID to the id of the team
 * they play on, through {@link dev.silencebound.maxtech.lib.api.team.TeamSource}s that team mods' compat registers (FTB
 * Teams built in), and tells {@link dev.silencebound.maxtech.lib.api.team.TeamListener}s when a player changes team.
 * Without a source, or when no source knows the player, a player is a team of their own, whose id is still not the
 * player's UUID. Meant for counting and grouping by team (limits, shared progress); access checks stay in
 * {@code lib.api.security}. Experimental (Lib 0.25.0) until its first user settles it.
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.lib.api.team;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
