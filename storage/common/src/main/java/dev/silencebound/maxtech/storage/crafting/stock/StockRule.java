package dev.silencebound.maxtech.storage.crafting.stock;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.List;
import java.util.Optional;

/**
 * One stock keeping rule (PRD 7.2, Stock keeping): keep {@code keep} of {@code key} in the network. Once the stored
 * amount falls below {@code restart}, the keeper requests crafts of at most {@code batch} at a time until {@code keep}
 * is reached again, so a rule does not start a job for every item taken. Immutable; saved with the keeper and kept in
 * its item.
 *
 * @param key
 *            what to keep; empty for an unused rule
 * @param keep
 *            the amount to fill up to
 * @param restart
 *            crafting starts again once the stored amount is below this; at most {@code keep}
 * @param batch
 *            the most one job asks for; 0 for no limit
 * @param priority
 *            higher rules submit first, and the job queue orders background jobs by it
 * @param cpuTier
 *            the only CPU tier the rule's jobs may run on, 1 to 3, or 0 for any
 * @param redstone
 *            when the rule may request: ignore, with signal or without signal; never pulse
 * @param switchedOff
 *            the rule requests nothing until switched on again (from the keeper's screen or by a logic rule, M7L2 chunk
 *            15); it still tracks whether it is filling
 */
public record StockRule(Optional<StoredKey<?>> key, long keep, long restart, long batch, int priority, int cpuTier,
        RedstoneMode redstone, boolean switchedOff) {
    /** Amounts stay well inside a long, so a step button never overflows. */
    public static final long MAX_AMOUNT = Long.MAX_VALUE / 16;
    public static final int MAX_PRIORITY = 99;
    public static final StockRule EMPTY = new StockRule(Optional.empty(), 0, 0, 0, 0, 0, RedstoneMode.IGNORE, false);
    /** The redstone modes a rule offers, in the order its buttons step: no pulse. */
    public static final List<RedstoneMode> REDSTONE_MODES = List.of(RedstoneMode.IGNORE, RedstoneMode.WITH_SIGNAL,
            RedstoneMode.WITHOUT_SIGNAL);
    /**
     * A rule's redstone mode by its saved name. Storage 0.15 and earlier saved {@code always}, {@code high} and
     * {@code low}, which load as ignore, with signal and without signal ({@link RedstoneMode#byName}).
     */
    private static final Codec<RedstoneMode> REDSTONE_CODEC = Codec.STRING.xmap(RedstoneMode::byName,
            RedstoneMode::serializedName);

    public static final Codec<StockRule> CODEC = RecordCodecBuilder.create(instance -> instance
            // An item or fluid of a removed mod reads as none, so the rule keeps its slot and numbers; a key of a kind
            // no loaded mod registers stays as an unknown resource and saves back unchanged. Stack keys load too.
            .group(StorageKeys.CODEC.lenientOptionalFieldOf("key").forGetter(StockRule::key),
                    Codec.LONG.optionalFieldOf("keep", 0L).forGetter(StockRule::keep),
                    Codec.LONG.optionalFieldOf("restart", 0L).forGetter(StockRule::restart),
                    Codec.LONG.optionalFieldOf("batch", 0L).forGetter(StockRule::batch),
                    Codec.INT.optionalFieldOf("priority", 0).forGetter(StockRule::priority),
                    Codec.INT.optionalFieldOf("cpu_tier", 0).forGetter(StockRule::cpuTier),
                    REDSTONE_CODEC.optionalFieldOf("redstone", RedstoneMode.IGNORE).forGetter(StockRule::redstone),
                    Codec.BOOL.optionalFieldOf("switched_off", false).forGetter(StockRule::switchedOff))
            .apply(instance, StockRule::new));

    public StockRule {
        keep = Math.clamp(keep, 0, MAX_AMOUNT);
        restart = Math.clamp(restart, 0, keep);
        batch = Math.clamp(batch, 0, MAX_AMOUNT);
        priority = Math.clamp(priority, -MAX_PRIORITY, MAX_PRIORITY);
        cpuTier = Math.clamp(cpuTier, 0, 3);
        // Rules have no pulse (owner, 2026-12-08): a rule keeps requesting while it may, it has no single run.
        redstone = redstone == RedstoneMode.PULSE ? RedstoneMode.IGNORE : redstone;
    }

    /**
     * Whether the rule names a key and something to keep. A rule for a kind the network does not craft (energy, an
     * unknown resource) is never active, so it never requests.
     */
    public boolean active() {
        return key.isPresent() && keep > 0 && StorageKeys.movable(key.get());
    }

    public StockRule withKey(Optional<StoredKey<?>> key) {
        return new StockRule(key, keep, restart, batch, priority, cpuTier, redstone, switchedOff);
    }

    /** The rule for an item key; allocates its stored key. */
    public StockRule withKey(ItemKey key) {
        return withKey(Optional.of(StorageKeys.of(key)));
    }

    /** A new keep amount; a restart threshold that sat at the old keep amount follows it up. */
    public StockRule withKeep(long keep) {
        return new StockRule(key, keep, restart == this.keep ? keep : restart, batch, priority, cpuTier, redstone,
                switchedOff);
    }

    public StockRule withRestart(long restart) {
        return new StockRule(key, keep, restart, batch, priority, cpuTier, redstone, switchedOff);
    }

    public StockRule withBatch(long batch) {
        return new StockRule(key, keep, restart, batch, priority, cpuTier, redstone, switchedOff);
    }

    public StockRule withPriority(int priority) {
        return new StockRule(key, keep, restart, batch, priority, cpuTier, redstone, switchedOff);
    }

    public StockRule withCpuTier(int cpuTier) {
        return new StockRule(key, keep, restart, batch, priority, cpuTier, redstone, switchedOff);
    }

    /** A new redstone mode; {@link RedstoneMode#PULSE}, which rules do not have, becomes ignore. */
    public StockRule withRedstone(RedstoneMode redstone) {
        return new StockRule(key, keep, restart, batch, priority, cpuTier, redstone, switchedOff);
    }

    public StockRule withSwitchedOff(boolean switchedOff) {
        return new StockRule(key, keep, restart, batch, priority, cpuTier, redstone, switchedOff);
    }

    /**
     * Whether the rule starts filling at {@code stored}: below the restart threshold, or below the keep amount when the
     * threshold is 0 (a rule that only says how much to keep tops up at once).
     */
    public boolean shouldStart(long stored) {
        return stored < (restart > 0 ? restart : keep);
    }

    /** How much one job asks for while filling at {@code stored}: what is missing, at most one batch; 0 when full. */
    public long request(long stored) {
        long missing = keep - Math.max(0, stored);
        if (missing <= 0) {
            return 0;
        }
        return batch > 0 ? Math.min(batch, missing) : missing;
    }

    /**
     * Whether the rule may request with the keeper's redstone input {@code powered}: switched on, and redstone allows.
     */
    public boolean enabled(boolean powered) {
        if (switchedOff) {
            return false;
        }
        return switch (redstone) {
            case IGNORE, PULSE -> true;
            case WITH_SIGNAL -> powered;
            case WITHOUT_SIGNAL -> !powered;
        };
    }
}
