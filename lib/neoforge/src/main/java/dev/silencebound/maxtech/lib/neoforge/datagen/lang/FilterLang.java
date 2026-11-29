package dev.silencebound.maxtech.lib.neoforge.datagen.lang;

import dev.silencebound.maxtech.lib.client.menu.FilterTexts;
import java.util.function.BiConsumer;

/** The filter nodes of toolkit screens. */
final class FilterLang {
    private FilterLang() {
    }

    static void addTo(BiConsumer<String, String> lang) {
        lang.accept(FilterTexts.NAME_KEY, "Item filter");
        lang.accept(FilterTexts.SLOT_KEY, "Empty filter slot");
        lang.accept(FilterTexts.SLOT_HINT_KEY, "Click with an item to set, right-click to clear");
        lang.accept(FilterTexts.UNKNOWN_KEY, "Unknown item (its mod is missing)");
        lang.accept(FilterTexts.TAG_KEY, "Empty tag slot");
        lang.accept(FilterTexts.TAG_NAME_KEY, "#%s");
        lang.accept(FilterTexts.TAG_HINT_KEY,
                "Click with an item for its next tag, right-click for the previous; empty hand clears");
        lang.accept(FilterTexts.ALLOW_KEY, "Allow list: only listed items pass");
        lang.accept(FilterTexts.DENY_KEY, "Deny list: listed items are kept out");
        lang.accept(FilterTexts.COMPONENTS_ON_KEY, "Match components: on (enchantments, damage and names must match)");
        lang.accept(FilterTexts.COMPONENTS_OFF_KEY, "Match components: off (every variant of an item matches)");
    }
}
