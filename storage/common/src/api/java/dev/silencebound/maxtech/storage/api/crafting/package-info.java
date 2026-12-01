/**
 * Autocrafting as other mods see it (storage/PRD.md §7.2, Autocrafting): the pattern format, the
 * {@link dev.silencebound.maxtech.storage.api.crafting.Recipe}s a network's Recipe Book holds, and the
 * {@link dev.silencebound.maxtech.storage.api.crafting.Worker}s that run them. Until Storage 0.12.0 a public
 * {@code PatternProvider} took that role.
 * <p>
 * Experimental: no implementation outside Storage exists yet, so every type here may change in any Storage minor
 * version, also after 1.0.
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.storage.api.crafting;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
