package dev.silencebound.maxtech.lib.neoforge.datagen.lang;

import dev.silencebound.maxtech.lib.api.client.gui.tab.LabelFlyout;
import dev.silencebound.maxtech.lib.api.client.gui.tab.UpgradesFlyout;
import java.util.function.BiConsumer;

/** The side tabs' flyouts (label and upgrades). */
final class SideTabLang {
    private SideTabLang() {
    }

    static void addTo(BiConsumer<String, String> lang) {
        lang.accept(UpgradesFlyout.NO_ROOM_KEY, "No room beside the panel; make the window wider");
        lang.accept(LabelFlyout.NAME_KEY, "Label");
        lang.accept(LabelFlyout.HINT_KEY, "Name");
        lang.accept(LabelFlyout.COLOUR_KEY, "Colour");
        lang.accept(LabelFlyout.NO_COLOUR_KEY, "None");
    }
}
