package dev.silencebound.maxtech.storage.cell;

import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * What a cell's controller chip lets it store, and how much of it one byte holds (PRD 7.2, the cell builder). Each type
 * is an entry of the {@link CellTypes} registry, so other mods add chips by registering their own type; a cell names
 * its type by registry id. Item and fluid types are Storage's own, universal is the storage blocks', and the chemical
 * type comes with the Mekanism compat (registered with or without Mekanism; without, its kind is
 * {@link UnknownResource#KIND} and it takes nothing).
 *
 * <p>
 * Types are immutable and shared by every cell of the type. Methods are called on the server thread when a cell enters
 * a drive and for every insert, so they must be cheap.
 */
public class CellType {
    private final ResourceKind<?> kind;
    private final LongSupplier unitsPerByte;

    /**
     * A type that stores keys of {@code kind} only, {@code unitsPerByte} units of the kind to a byte (read from config
     * each time a cell of the type enters a drive).
     */
    public CellType(ResourceKind<?> kind, LongSupplier unitsPerByte) {
        this.kind = kind;
        this.unitsPerByte = unitsPerByte;
    }

    /** Whether a cell of this type may hold {@code key}; never an unknown resource. */
    public boolean accepts(KindKey<?> key) {
        return key.kind() == kind && !key.isUnknown();
    }

    /**
     * Units ({@link ResourceKind#unit()}: items, or mB of fluid or chemical) one byte holds for keys of {@code kind};
     * at least 1. Only asked for accepted kinds.
     */
    public long unitsPerByte(ResourceKind<?> kind) {
        return Math.max(1, unitsPerByte.getAsLong());
    }

    /** The kind of key this type stores. */
    public ResourceKind<?> kind() {
        return kind;
    }

    /**
     * The lang key of a line the cell item's tooltip adds about what this type refuses beyond other kinds; empty (the
     * default) for none. Asked on the client when a tooltip is built.
     */
    public Optional<String> noteKey() {
        return Optional.empty();
    }
}
