/**
 * Hooks into Lib's conduit layer ({@code maxtech_lib:conduit_layer}), the tool that lays, takes back and picks up runs
 * of any conduit type. Lib's layer takes pieces from the player's inventory and has no energy of its own; a mod can
 * give it a {@link dev.silencebound.maxtech.lib.api.conduit.layer.LayerSource} (Storage: the bound network) and a
 * {@link dev.silencebound.maxtech.lib.api.conduit.layer.LayerCost} (Storage: MU per piece and per dug block), both
 * registered with {@link dev.silencebound.maxtech.lib.api.conduit.layer.ConduitLayers}.
 * <p>
 * Everything here is experimental since Lib 0.32.0.
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.lib.api.conduit.layer;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
