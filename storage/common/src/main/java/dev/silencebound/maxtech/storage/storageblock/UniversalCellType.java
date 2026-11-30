package dev.silencebound.maxtech.storage.storageblock;

import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.storage.cell.CellType;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.network.StorageKeys;

/**
 * The universal cell type ({@code maxtech_storage:universal}): items and fluids in one cell, each kind at its own cell
 * rate ({@code cells.itemsPerByte}, {@code cells.fluidMbPerByte}). Storage blocks use it (B09 item 27); no controller
 * chip builds it into a cell item yet. {@link #kind()} answers items, the first of the two. Never chemicals or other
 * kinds: those need a cell of their own type (Mekanism compat's chemical cells).
 */
public final class UniversalCellType extends CellType {
    public UniversalCellType() {
        super(ResourceKinds.ITEM, StorageServerConfig.CELL_ITEMS_PER_BYTE);
    }

    @Override
    public boolean accepts(KindKey<?> key) {
        return StorageKeys.movable(key);
    }

    @Override
    public long unitsPerByte(ResourceKind<?> kind) {
        long units = kind == ResourceKinds.FLUID
                ? StorageServerConfig.CELL_FLUID_MB_PER_BYTE.getAsLong()
                : StorageServerConfig.CELL_ITEMS_PER_BYTE.getAsLong();
        return Math.max(1, units);
    }
}
