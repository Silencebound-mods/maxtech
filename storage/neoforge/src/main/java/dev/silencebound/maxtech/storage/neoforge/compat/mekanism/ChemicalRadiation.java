package dev.silencebound.maxtech.storage.neoforge.compat.mekanism;

import mekanism.api.chemical.Chemical;

/** Mekanism's radioactivity of a chemical key; load only with Mekanism (only keys of its kind reach it). */
final class ChemicalRadiation {
    private ChemicalRadiation() {
    }

    /** Whether {@code key}, a chemical stored key's key, is radioactive (nuclear waste, polonium, plutonium...). */
    static boolean radioactive(Object key) {
        return key instanceof Chemical chemical && chemical.isRadioactive();
    }
}
