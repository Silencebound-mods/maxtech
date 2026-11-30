package dev.silencebound.maxtech.storage.storageblock;

import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKind;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.storage.cell.CellKindRules;
import dev.silencebound.maxtech.storage.cell.CellType;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.network.StorageKeys;

/**
 * The universal cell type ({@code maxtech_storage:universal}): every kind the network stores in one cell (items,
 * fluids, and other mods' kinds such as Mekanism's chemicals), each at its own cell rate ({@code cells.itemsPerByte},
 * {@code cells.fluidMbPerByte}, other kinds by {@link CellKindRules}), never a key those rules refuse (radioactive
 * chemicals). Storage blocks use it (B09 item 27); no controller chip builds it into a cell item yet. {@link #kind()}
 * answers items, the first kind.
 */
public final class UniversalCellType extends CellType {
    public UniversalCellType() {
        super(ResourceKinds.ITEM, StorageServerConfig.CELL_ITEMS_PER_BYTE);
    }

    @Override
    public boolean accepts(KindKey<?> key) {
        ResourceKind<?> kind = key.kind();
        if (kind == ResourceKinds.ITEM || kind == ResourceKinds.FLUID) {
            return true;
        }
        return StorageKeys.storable(key) && !CellKindRules.refuses(key);
    }

    @Override
    public long unitsPerByte(ResourceKind<?> kind) {
        if (kind == ResourceKinds.FLUID) {
            return Math.max(1, StorageServerConfig.CELL_FLUID_MB_PER_BYTE.getAsLong());
        }
        if (kind == ResourceKinds.ITEM) {
            return Math.max(1, StorageServerConfig.CELL_ITEMS_PER_BYTE.getAsLong());
        }
        return CellKindRules.unitsPerByte(kind);
    }
}
