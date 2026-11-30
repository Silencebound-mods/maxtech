/**
 * Resources and their keys. Resource kinds (ADR-0017, experimental) let networks, tanks, gauges, menu values and
 * conduit contents carry any kind of resource by one key type,
 * {@link dev.silencebound.maxtech.lib.api.resource.KindKey}: items
 * ({@link dev.silencebound.maxtech.lib.api.resource.ItemKey}), fluids
 * ({@link dev.silencebound.maxtech.lib.api.resource.FluidKey}) and energy are built in
 * ({@link dev.silencebound.maxtech.lib.api.resource.ResourceKinds}), and the saved contents of a kind whose mod was
 * removed are kept as an {@link dev.silencebound.maxtech.lib.api.resource.UnknownResource}. The item-or-fluid
 * {@code StackKey} is deprecated in favour of kind keys.
 */
@NullMarked
package dev.silencebound.maxtech.lib.api.resource;

import org.jspecify.annotations.NullMarked;
