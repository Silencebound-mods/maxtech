package dev.silencebound.maxtech.storage.shim.models;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * 26.1's {@code PropertyDispatch}: a value (a {@link MultiVariant} or a {@link VariantMutator}) for every combination
 * of some block state properties, as {@code name=value} selectors in property order.
 */
public final class PropertyDispatch<V> {
    final List<Map.Entry<String, V>> entries;

    private PropertyDispatch(List<Map.Entry<String, V>> entries) {
        this.entries = List.copyOf(entries);
    }

    public static <T extends Comparable<T>> C1<T> initial(Property<T> property) {
        return new C1<>(property);
    }

    /** Builds a dispatch over one property. */
    public static final class C1<T extends Comparable<T>> {
        private final Property<T> property;

        private C1(Property<T> property) {
            this.property = property;
        }

        public <V> PropertyDispatch<V> generate(Function<T, V> values) {
            List<Map.Entry<String, V>> entries = new ArrayList<>();
            for (T value : property.getPossibleValues()) {
                entries.add(Map.entry(property.getName() + "=" + property.getName(value), values.apply(value)));
            }
            return new PropertyDispatch<>(entries);
        }
    }

    /** A dispatch over the given selectors, for the shim's own fixed dispatches. */
    static <V> PropertyDispatch<V> of(List<Map.Entry<String, V>> entries) {
        return new PropertyDispatch<>(entries);
    }
}
