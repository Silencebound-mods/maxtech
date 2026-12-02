package dev.silencebound.maxtech.storage.cell;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;

/**
 * Cell rules for types other than items and fluids, for cell types that hold several types (the universal cell): how
 * many units one byte holds and which keys cells refuse. A compat module registers its type's rules by type id during
 * mod construction (the chemical type: {@code cells.chemicalMbPerByte}, never a radioactive chemical); a type without
 * rules holds {@code cells.fluidMbPerByte} to a byte when it counts in parts of a bucket, else
 * {@code cells.itemsPerByte}, and refuses nothing. Lookups are safe from any thread.
 */
public final class CellResourceRules {
    private static final Map<ResourceLocation, Rule> RULES = new ConcurrentHashMap<>();

    private record Rule(LongSupplier unitsPerByte, Predicate<StoredKey<?>> refuses) {
    }

    private CellResourceRules() {
    }

    /**
     * Sets the rules of the type {@code kindId}: {@code unitsPerByte} is read when a cell enters a drive,
     * {@code refuses} on every insert of the type's keys and so must be cheap.
     *
     * @throws IllegalArgumentException
     *             if the type has rules already
     */
    public static void register(ResourceLocation kindId, LongSupplier unitsPerByte, Predicate<StoredKey<?>> refuses) {
        if (RULES.putIfAbsent(kindId, new Rule(unitsPerByte, refuses)) != null) {
            throw new IllegalArgumentException("Resource type " + kindId + " already has cell rules");
        }
    }

    /** Units of {@code kind} one byte holds in a cell taking several types; at least 1. */
    public static long unitsPerByte(ResourceType<?> kind) {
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

    /** Whether the rules of {@code key}'s type keep it out of cells; false for a type without rules. */
    public static boolean refuses(StoredKey<?> key) {
        Rule rule = RULES.get(key.typeId());
        return rule != null && rule.refuses().test(key);
    }
}
