/**
 * Optional CC: Tweaked compat (ComputerCraft Public License for its core API, MPL-2.0 for the rest; compiled against
 * only, never bundled): a peripheral on the controller that lists and counts what the network holds and requests
 * crafts. Only {@code MaxtechStorageNeoForge} references these classes, behind
 * {@code ModList.isLoaded("computercraft")}.
 * {@link dev.silencebound.maxtech.storage.neoforge.compat.computercraft.CcStorage} holds the logic and uses no CC
 * types, so the {@code cc_*} GameTests can call it without a computer.
 */
@NullMarked
package dev.silencebound.maxtech.storage.neoforge.compat.computercraft;

import org.jspecify.annotations.NullMarked;
