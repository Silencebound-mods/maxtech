/**
 * Small helpers Farms' rules point at where a 26.1 call has no one-expression 1.21.1 form. Farms sees Lib's api only,
 * so it cannot use Storage's shims of the same shape.
 * <p>
 * Internal: not api, and it may change or go away in any release. It exists so code written against Minecraft and
 * NeoForge 26.1 keeps its names on 1.21.1: each type here stands in for a 26.1 type of the same name and shape, and a
 * later move to 26.1 replaces it with the real one.
 * <p>
 * Licence: Farms', LGPL-3.0-only.
 */
@NullMarked
package dev.silencebound.maxtech.farms.shim;

import org.jspecify.annotations.NullMarked;
