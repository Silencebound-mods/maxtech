package dev.silencebound.maxtech.lib.neoforge.datagen.lang;

import dev.silencebound.maxtech.lib.api.multiblock.FreeFormPreview;
import java.util.function.BiConsumer;

/** The standard lines of the multiblock preview. */
final class MultiblockLang {
    private MultiblockLang() {
    }

    static void addTo(BiConsumer<String, String> lang) {
        lang.accept(FreeFormPreview.CONFLICT_KEY, "Another core touches these blocks: neither works");
        lang.accept(FreeFormPreview.DARK_KEY, "Over the size limit: %1$s of %2$s blocks work, %3$s stay dark");
        lang.accept(FreeFormPreview.FULL_KEY, "Full: %1$s of %2$s blocks");
        lang.accept(FreeFormPreview.ROOM_KEY, "%1$s of %2$s blocks, room for %3$s more");
    }
}
