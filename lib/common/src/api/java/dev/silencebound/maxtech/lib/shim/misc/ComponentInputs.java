package dev.silencebound.maxtech.lib.shim.misc;

import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import org.jspecify.annotations.Nullable;

/**
 * Port only (1.21.1): 26.1's {@code DataComponentGetter} is 1.21.1's {@link DataComponentHolder} (port/rules/
 * storage_api.py), which an ItemStack already is. A block entity's {@code applyImplicitComponents} gets 1.21.1's
 * {@code BlockEntity.DataComponentInput} instead; {@link #holder} makes a holder of it whose reads go through the
 * input, so the block entity still marks each component it reads as taken, as 26.1 does.
 */
public final class ComponentInputs {
    private ComponentInputs() {
    }

    /** One read of 1.21.1's {@code DataComponentInput.get}. */
    @FunctionalInterface
    public interface Lookup {
        @Nullable
        Object get(DataComponentType<?> type);
    }

    /** A holder over {@code lookup}; it has no component map of its own, so {@code getComponents()} throws. */
    public static DataComponentHolder holder(Lookup lookup) {
        return new DataComponentHolder() {
            @Override
            public DataComponentMap getComponents() {
                throw new UnsupportedOperationException("a block entity's component input has no map");
            }

            @Override
            @SuppressWarnings("unchecked")
            public <T> @Nullable T get(DataComponentType<? extends T> type) {
                return (T) lookup.get(type);
            }

            @Override
            public <T> T getOrDefault(DataComponentType<? extends T> type, T defaultValue) {
                T value = get(type);
                return value != null ? value : defaultValue;
            }

            @Override
            public boolean has(DataComponentType<?> type) {
                return lookup.get(type) != null;
            }
        };
    }
}
