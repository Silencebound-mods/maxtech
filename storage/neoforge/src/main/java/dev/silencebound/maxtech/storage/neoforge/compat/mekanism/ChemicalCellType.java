package dev.silencebound.maxtech.storage.neoforge.compat.mekanism;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cell.CellType;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import java.util.Optional;

/**
 * The chemical cell type: chemicals of Lib's Mekanism kind, {@code cells.chemicalMbPerByte} mB to a byte, never a
 * radioactive one (owner 2026-11-30: those belong in Mekanism's own shielded storage). Without Mekanism its kind is the
 * unknown kind and it takes nothing, so {@link ChemicalRadiation} (which names Mekanism's classes) only runs with
 * Mekanism loaded.
 */
final class ChemicalCellType extends CellType {
    /** The tooltip line of a chemical cell. */
    static final String NO_RADIOACTIVE_KEY = "tooltip." + MaxtechStorage.MOD_ID + ".chemical_cell.no_radioactive";

    ChemicalCellType(ResourceType<?> kind) {
        super(kind, StorageServerConfig.CELL_CHEMICAL_MB_PER_BYTE);
    }

    @Override
    public boolean accepts(StoredKey<?> key) {
        return super.accepts(key) && !ChemicalRadiation.radioactive(key.key());
    }

    @Override
    public Optional<String> noteKey() {
        return Optional.of(NO_RADIOACTIVE_KEY);
    }
}
