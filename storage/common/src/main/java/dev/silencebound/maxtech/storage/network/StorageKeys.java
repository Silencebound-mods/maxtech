package dev.silencebound.maxtech.storage.network;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import org.jspecify.annotations.Nullable;

/**
 * Conversions between the {@link KindKey}s Storage's network and providers speak (ADR-0017) and the {@link StackKey}s
 * the code not moved yet still uses. The stack key adapters go when the last caller of them is moved (KindKey part e).
 * Pure; any thread.
 */
public final class StorageKeys {
    private StorageKeys() {
    }

    /** The kind key of an item or fluid key. Allocates: hot paths look the interned key up instead. */
    public static KindKey<?> of(StackKey key) {
        return switch (key) {
            case ItemKey item -> new KindKey<>(ResourceKinds.ITEM, item);
            case FluidKey fluid -> new KindKey<>(ResourceKinds.FLUID, fluid);
        };
    }

    /** The item or fluid key inside {@code key}; {@code null} for every other kind, unknown resources included. */
    public static @Nullable StackKey stack(KindKey<?> key) {
        return key.key() instanceof StackKey stack ? stack : null;
    }

    /** Whether {@code key} is a fluid: moves of it count in mB for energy, rates and batches. */
    public static boolean fluid(KindKey<?> key) {
        return key.kind() == ResourceKinds.FLUID;
    }

    /** The stack kind operations of {@code key} are paid and capped as: fluids as fluid, everything else as items. */
    public static StackKey.Kind stackKind(KindKey<?> key) {
        return fluid(key) ? StackKey.Kind.FLUID : StackKey.Kind.ITEM;
    }
}
