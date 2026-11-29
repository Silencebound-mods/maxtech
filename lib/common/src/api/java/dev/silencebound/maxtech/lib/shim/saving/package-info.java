/**
 * ValueInput/ValueOutput (26.1's saving api) over CompoundTag plus HolderLookup.Provider, so Lib's
 * loadAdditional/saveAdditional code keeps its shape on 1.21.1.
 * <p>
 * Internal: not api, and it may change or go away in any release. It exists so code written against Minecraft and
 * NeoForge 26.1 keeps its names on 1.21.1: each type here stands in for a 26.1 type of the same name and shape, and a
 * later move to 26.1 replaces it with the real one.
 * <p>
 * Licence: Lib's, LGPL-3.0-only.
 */
package dev.silencebound.maxtech.lib.shim.saving;
