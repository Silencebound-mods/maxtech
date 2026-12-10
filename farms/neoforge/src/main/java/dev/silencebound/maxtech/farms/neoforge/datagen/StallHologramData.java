package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.stall.StallPanelLines;
import java.util.function.BiConsumer;

/** The stall row's hologram texts (FM6 item 3d); the Full and Idle markers use the soil rack's words. */
final class StallHologramData {
    private StallHologramData() {
    }

    static void translations(BiConsumer<String, String> add) {
        add.accept(StallPanelLines.TITLE_KEY, "Stall row");
        add.accept(StallPanelLines.STALLS_KEY, "%s stalls");
        add.accept(StallPanelLines.NEXT_KEY, "Next cycle %ss");
        add.accept(StallPanelLines.EMPTY_STALL_KEY, "Stall");
        add.accept(StallPanelLines.NO_CARD_KEY, "%s: needs its tool card");
        add.accept(StallPanelLines.NO_CONTAINER_KEY, "%s: needs an empty container");
    }
}
