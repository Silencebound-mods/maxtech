/**
 * Upgrade cards and the upgrade slots of a block entity, so every MaxTech mod stacks and shows upgrades the same way
 * (owner 2026-11-30). An {@link dev.silencebound.maxtech.lib.api.upgrade.UpgradeKind} says what an upgrade changes: its
 * tiers, each tier's value from the mod's config, how cards of the kind stack and an optional cap. An item that is a
 * card implements {@link dev.silencebound.maxtech.lib.api.upgrade.UpgradeCard}.
 * {@link dev.silencebound.maxtech.lib.api.upgrade.UpgradeSlots} reads a block entity's upgrade slots and keeps each
 * kind's total, summed again only after a slot change, a load or a config reload, never per tick or per roll.
 * Experimental until a second mod settles it.
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.lib.api.upgrade;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
