package dev.silencebound.maxtech.lib.neoforge.datagen.lang;

import dev.silencebound.maxtech.lib.api.client.gui.tab.LabelFlyout;
import dev.silencebound.maxtech.lib.api.client.gui.tab.UpgradesFlyout;
import dev.silencebound.maxtech.lib.api.menu.OnOff;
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
        // A menu definition's ready-made tabs (MenuDefinition.Builder) and its settings rows (ToolkitScreen).
        lang.accept("gui.maxtech_lib.tab.redstone", "Redstone");
        lang.accept("gui.maxtech_lib.tab.redstone.mode", "Mode");
        lang.accept("gui.maxtech_lib.tab.redstone.overflow", "Extra pulses");
        lang.accept("gui.maxtech_lib.tab.redstone.overflow.hint", "Pulses that come while it runs; only in Pulse mode");
        lang.accept("gui.maxtech_lib.tab.upgrades", "Upgrades");
        lang.accept("gui.maxtech_lib.tab.guide", "Open the guide page");
        lang.accept("gui.maxtech_lib.tab.label", "Label");
        lang.accept("gui.maxtech_lib.tab.row", "%s: %s");
        lang.accept(OnOff.ON.translationKey(), "On");
        lang.accept(OnOff.OFF.translationKey(), "Off");
    }
}
