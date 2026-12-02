package dev.silencebound.maxtech.lib.neoforge.datagen.lang;

import dev.silencebound.maxtech.lib.api.resource.AmountUnit;
import java.util.function.BiConsumer;

/** Resource amounts by unit. */
final class AmountUnitLang {
    private AmountUnitLang() {
    }

    static void addTo(BiConsumer<String, String> lang) {
        lang.accept(AmountUnit.ITEMS.langKey(), "%s");
        lang.accept(AmountUnit.MILLIBUCKETS.langKey(), "%s mB");
        lang.accept(AmountUnit.MU.langKey(), "%s MU");
        // Units of types registered only with their mods (compat), by key so datagen loads none of their classes.
        lang.accept("maxtech_lib.unit.ars_source", "%s Source");
        lang.accept("maxtech_lib.resource.ars_source", "Source");
        lang.accept("maxtech_lib.unit.thaumaturge_essentia", "%s essentia");
    }
}
