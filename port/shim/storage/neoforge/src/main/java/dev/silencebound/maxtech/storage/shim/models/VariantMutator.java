package dev.silencebound.maxtech.storage.shim.models;

import java.util.function.UnaryOperator;

/** 26.1's {@code VariantMutator}: a change to a variant, such as a turn; {@link #then} applies another after it. */
@FunctionalInterface
public interface VariantMutator extends UnaryOperator<Variant> {
    default VariantMutator then(VariantMutator next) {
        return variant -> next.apply(apply(variant));
    }
}
