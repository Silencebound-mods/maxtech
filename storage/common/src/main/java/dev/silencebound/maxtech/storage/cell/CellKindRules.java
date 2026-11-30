package dev.silencebound.maxtech.storage.cell;

import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;

/**
 * Cell rules for kinds other than items and fluids, for cell types that hold several kinds (the universal cell): how
 * many units one byte holds and which keys cells refuse. A compat module registers its kind's rules by kind id during
 * mod construction (the chemical kind: {@code cells.chemicalMbPerByte}, never a radioactive chemical); a kind without
 * rules holds {@code cells.fluidMbPerByte} to a byte when it counts in parts of a bucket, else
 * {@code cells.itemsPerByte}, and refuses nothing. Lookups are safe from any thread.
 */
public final class CellKindRules {
    private static final Map<ResourceLocation, Rule> RULES = new ConcurrentHashMap<>();

    private record Rule(LongSupplier unitsPerByte, Predicate<KindKey<?>> refuses) {
    }

    private CellKindRules() {
    }

    /**
     * Sets the rules of the kind {@code kindId}: {@code unitsPerByte} is read when a cell enters a drive,
     * {@code refuses} on every insert of the kind's keys and so must be cheap.
     *
     * @throws IllegalArgumentException
     *             if the kind has rules already
     */
    public static void register(ResourceLocation kindId, LongSupplier unitsPerByte, Predicate<KindKey<?>> refuses) {
        if (RULES.putIfAbsent(kindId, new Rule(unitsPerByte, refuses)) != null) {
            throw new IllegalArgumentException("Kind " + kindId + " already has cell rules");
        }
    }

    /** Units of {@code kind} one byte holds in a cell taking several kinds; at least 1. */
    public static long unitsPerByte(ResourceKind<?> kind) {
        Rule rule = RULES.get(kind.id());
        long units;
        if (rule != null) {
            units = rule.unitsPerByte().getAsLong();
        } else {
            units = StorageKeys.countsLikeFluid(kind)
                    ? StorageServerConfig.CELL_FLUID_MB_PER_BYTE.getAsLong()
                    : StorageServerConfig.CELL_ITEMS_PER_BYTE.getAsLong();
        }
        return Math.max(1, units);
    }

    /** Whether the rules of {@code key}'s kind keep it out of cells; false for a kind without rules. */
    public static boolean refuses(KindKey<?> key) {
        Rule rule = RULES.get(key.kindId());
        return rule != null && rule.refuses().test(key);
    }
}
