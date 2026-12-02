package dev.silencebound.maxtech.storage.storageblock;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.storage.cell.CellResourceRules;
import dev.silencebound.maxtech.storage.cell.CellType;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.network.StorageKeys;

/**
 * The universal cell type ({@code maxtech_storage:universal}): every kind the network stores in one cell (items,
 * fluids, and other mods' kinds such as Mekanism's chemicals), each at its own cell rate ({@code cells.itemsPerByte},
 * {@code cells.fluidMbPerByte}, other kinds by {@link CellResourceRules}), never a key those rules refuse (radioactive
 * chemicals). Storage blocks use it (B09 item 27); no controller chip builds it into a cell item yet. {@link #kind()}
 * answers items, the first kind.
 */
public final class UniversalCellType extends CellType {
    public UniversalCellType() {
        super(ResourceTypes.ITEM, StorageServerConfig.CELL_ITEMS_PER_BYTE);
    }

    @Override
    public boolean accepts(StoredKey<?> key) {
        ResourceType<?> kind = key.type();
        if (kind == ResourceTypes.ITEM || kind == ResourceTypes.FLUID) {
            return true;
        }
        return StorageKeys.storable(key) && !CellResourceRules.refuses(key);
    }

    @Override
    public long unitsPerByte(ResourceType<?> kind) {
        if (kind == ResourceTypes.FLUID) {
            return Math.max(1, StorageServerConfig.CELL_FLUID_MB_PER_BYTE.getAsLong());
        }
        if (kind == ResourceTypes.ITEM) {
            return Math.max(1, StorageServerConfig.CELL_ITEMS_PER_BYTE.getAsLong());
        }
        return CellResourceRules.unitsPerByte(kind);
    }
}
