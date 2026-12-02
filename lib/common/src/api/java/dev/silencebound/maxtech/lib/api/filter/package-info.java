/**
 * Filters players edit: {@link dev.silencebound.maxtech.lib.api.filter.SlotFilter} holds ghost slots and tag slots of
 * one resource type with an allow or deny mode, saves through a codec its owner gives a fixed shape, and matches
 * without allocating. Lib's menu toolkit edits one ({@code MenuDefinition.Builder.filter}, {@code Layout.filter}).
 * Experimental until Farms (FM1) settles it.
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.lib.api.filter;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
