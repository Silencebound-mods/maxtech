package dev.silencebound.maxtech.storage.neoforge.compat.mekanism;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import java.util.Optional;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import org.jspecify.annotations.Nullable;

/**
 * Recipe viewers' chemical ingredients as stored keys, for ghost drags onto filter and recipe editor slots: JEI shows
 * Mekanism's chemicals as {@link ChemicalStack}s, EMI's chemical stacks have the {@link Chemical} as their key. Both
 * are api classes, so this needs only Mekanism's api. Load only with Mekanism: callers check that it is loaded first.
 */
public final class ChemicalIngredients {
    private ChemicalIngredients() {
    }

    /** The chemical kind's key for a chemical stack or chemical; null for anything else and the empty chemical. */
    @SuppressWarnings("unchecked") // the kind registered under the chemical kind's id holds chemicals
    public static @Nullable StoredKey<?> key(Object ingredient) {
        Chemical chemical = null;
        if (ingredient instanceof ChemicalStack stack && !stack.isEmpty()) {
            chemical = stack.getChemical();
        } else if (ingredient instanceof Chemical named) {
            chemical = named;
        }
        if (chemical == null || MekanismAPI.EMPTY_CHEMICAL_HOLDER.value().equals(chemical)) {
            return null;
        }
        Optional<ResourceType<?>> kind = ResourceTypes.byId(ChemicalCellContent.KIND);
        return kind.isEmpty() ? null : new StoredKey<>((ResourceType<Chemical>) kind.get(), chemical);
    }
}
