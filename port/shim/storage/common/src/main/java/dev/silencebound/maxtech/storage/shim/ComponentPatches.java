package dev.silencebound.maxtech.storage.shim;

import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.TypedDataComponent;

/** Port only: 26.1's {@code DataComponentPatch.Builder.set(Iterable)}, which 1.21.1 lacks. */
public final class ComponentPatches {
    private ComponentPatches() {
    }

    /** Sets every component of {@code components} on {@code builder} and returns it. Any thread. */
    public static DataComponentPatch.Builder set(DataComponentPatch.Builder builder,
            Iterable<TypedDataComponent<?>> components) {
        for (TypedDataComponent<?> component : components) {
            builder.set(component);
        }
        return builder;
    }
}
