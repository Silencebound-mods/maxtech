/**
 * Lib's bridge between the vendored transfer api and NeoForge 21.1's capabilities.
 * {@link dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy.LegacyBridge} registers both directions; the
 * {@code Legacy*} wrappers present non-transactional 21.1 handlers as resource handlers through a
 * {@link dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy.LegacyLedger} shared per real inventory (see there
 * for what is simulated, what is applied at once and what happens when a handler changes in between). This package is
 * Lib's code, not part of the vendored LGPL-2.1 api.
 * <p>
 * Internal: not api, and it may change or go away in any release. It exists so code written against Minecraft and
 * NeoForge 26.1 keeps its names on 1.21.1: each type here stands in for a 26.1 type of the same name and shape, and a
 * later move to 26.1 replaces it with the real one.
 * <p>
 * Licence: Lib's, LGPL-3.0-only.
 */
@NullMarked
package dev.silencebound.maxtech.lib.shim.transfer.bridge.legacy;

import org.jspecify.annotations.NullMarked;
