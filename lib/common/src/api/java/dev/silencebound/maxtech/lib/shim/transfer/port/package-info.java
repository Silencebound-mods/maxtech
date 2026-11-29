/*
 * SPDX-License-Identifier: LGPL-2.1-only
 */
/*
 * Added for MaxTech Lib's 1.21.1 build (lib/common/NOTICE-transfer.md): Minecraft 26.1 and NeoForge 26.1 types the
 * vendored transfer api needs and 1.21.1 lacks. Part of the vendored library, under its licence.
 */

/**
 * Stand-ins for the 26.1 types the vendored transfer api is built on ({@code TypedInstance}, {@code StackCopySlot}),
 * shaped like the originals so the vendored files keep their code, and NeoForge 26.1's adapters that present resource
 * handlers as NeoForge 21.1's IItemHandler, IFluidHandler and IEnergyStorage.
 * <p>
 * Internal: not api, and it may change or go away in any release. It exists so code written against Minecraft and
 * NeoForge 26.1 keeps its names on 1.21.1: each type here stands in for a 26.1 type of the same name and shape, and a
 * later move to 26.1 replaces it with the real one.
 * <p>
 * Licence: LGPL-2.1-only, as NeoForge's transfer api it is vendored from (lib/common/NOTICE-transfer.md); it ships in
 * Lib's nested transfer jar, apart from Lib's classes.
 */
@NullMarked
package dev.silencebound.maxtech.lib.shim.transfer.port;

import org.jspecify.annotations.NullMarked;
