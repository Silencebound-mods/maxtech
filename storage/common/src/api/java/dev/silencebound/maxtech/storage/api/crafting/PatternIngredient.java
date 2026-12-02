package dev.silencebound.maxtech.storage.api.crafting;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.ApiStatus;

/**
 * What a pattern input accepts: one exact key, or any item or fluid in a tag. Tag inputs let the planner pick whatever
 * matching key the network holds most of; a pattern that must use one item locks it with {@link Exact}.
 *
 * <p>
 * Keys are {@link StoredKey}s since Storage 0.10.0. A pattern never holds energy or an unknown resource; the network
 * plans and moves only items and fluids so far, so it never plans a pattern with a key of another kind either.
 *
 * <p>
 * Immutable; safe on any thread.
 * <p>
 * Experimental (Storage 0.5.0): may change in any Storage minor version, also after 1.0.
 */
@ApiStatus.Experimental
public sealed interface PatternIngredient {
    /** Whether {@code key} satisfies this ingredient. Tag checks read the registries' bound tags. Allocation-free. */
    boolean matches(StoredKey<?> key);

    /**
     * Whether the item or fluid {@code key} satisfies this ingredient. Allocation-free.
     *
     * @deprecated since Storage 0.10.0; use {@link #matches(StoredKey)}
     */
    @Deprecated(since = "0.10.0")
    boolean matches(StackKey key);

    /**
     * Throws {@link IllegalArgumentException} for a key no pattern may hold: energy, or an unknown resource (of a kind
     * no loaded mod registers). Used by {@link Exact}.
     */
    private static void checkKey(StoredKey<?> key) {
        if (key.type() == ResourceTypes.ENERGY || key.isUnknown()) {
            throw new IllegalArgumentException("a pattern cannot hold a key of kind " + key.typeId());
        }
    }

    /** The stored key of an item or fluid key; allocates. For the deprecated stack key constructors. */
    private static StoredKey<?> storedKey(StackKey key) {
        return switch (key) {
            case ItemKey item -> new StoredKey<>(ResourceTypes.ITEM, item);
            case FluidKey fluid -> new StoredKey<>(ResourceTypes.FLUID, fluid);
        };
    }

    /**
     * Exactly {@code key}, components included.
     *
     * @param key
     *            the one key accepted; never energy or an unknown resource
     */
    record Exact(StoredKey<?> key) implements PatternIngredient {
        /** Throws {@link IllegalArgumentException} for energy or an unknown resource. */
        public Exact {
            checkKey(key);
        }

        /**
         * Exactly the item or fluid {@code key}.
         *
         * @deprecated since Storage 0.10.0; use {@link #Exact(StoredKey)}
         */
        @Deprecated(since = "0.10.0")
        public Exact(StackKey key) {
            this(storedKey(key));
        }

        @Override
        public boolean matches(StoredKey<?> other) {
            return key.equals(other);
        }

        @Deprecated(since = "0.10.0")
        @Override
        public boolean matches(StackKey other) {
            return key.key().equals(other);
        }
    }

    /**
     * Any item in {@code tag}, with any components.
     *
     * @param tag
     *            the accepted items
     */
    record ItemTag(TagKey<Item> tag) implements PatternIngredient {
        @Override
        public boolean matches(StoredKey<?> key) {
            return key.key() instanceof ItemKey item && item.item().builtInRegistryHolder().is(tag);
        }

        @Deprecated(since = "0.10.0")
        @Override
        public boolean matches(StackKey key) {
            return key instanceof ItemKey item && item.item().builtInRegistryHolder().is(tag);
        }
    }

    /**
     * Any fluid in {@code tag}, with any components.
     *
     * @param tag
     *            the accepted fluids
     */
    record FluidTag(TagKey<Fluid> tag) implements PatternIngredient {
        @Override
        public boolean matches(StoredKey<?> key) {
            return key.key() instanceof FluidKey fluid && fluid.fluid().builtInRegistryHolder().is(tag);
        }

        @Deprecated(since = "0.10.0")
        @Override
        public boolean matches(StackKey key) {
            return key instanceof FluidKey fluid && fluid.fluid().builtInRegistryHolder().is(tag);
        }
    }
}
