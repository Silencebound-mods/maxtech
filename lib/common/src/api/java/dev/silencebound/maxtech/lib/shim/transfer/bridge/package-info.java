/*
 * SPDX-License-Identifier: LGPL-2.1-only
 */
/*
 * Added for MaxTech Lib's 1.21.1 build (lib/common/NOTICE-transfer.md); part of the vendored transfer api, under its
 * licence.
 */

/**
 * The 26.1-style resource-handler capabilities ({@link dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities})
 * that Lib's code looks up. Lib's own adapters to NeoForge 21.1's IItemHandler/IFluidHandler/IEnergyStorage live in
 * {@code bridge.legacy}, a separate package so the vendored api can ship as its own jar.
 * <p>
 * Internal: not api, and it may change or go away in any release. It exists so code written against Minecraft and
 * NeoForge 26.1 keeps its names on 1.21.1: each type here stands in for a 26.1 type of the same name and shape, and a
 * later move to 26.1 replaces it with the real one.
 * <p>
 * Licence: LGPL-2.1-only, as NeoForge's transfer api it is vendored from (lib/common/NOTICE-transfer.md); it ships in
 * Lib's nested transfer jar, apart from Lib's classes.
 */
@NullMarked
package dev.silencebound.maxtech.lib.shim.transfer.bridge;

import org.jspecify.annotations.NullMarked;
