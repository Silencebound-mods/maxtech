package dev.silencebound.maxtech.lib.neoforge.datagen.lang;

import dev.silencebound.maxtech.lib.api.research.ResearchNotesItem;
import dev.silencebound.maxtech.lib.api.research.SkipTokenItem;
import dev.silencebound.maxtech.lib.research.ResearchCommand;
import java.util.function.BiConsumer;

/** The research items' texts and {@code /maxtech research}. */
final class ResearchLang {
    private ResearchLang() {
    }

    static void addTo(BiConsumer<String, String> lang) {
        lang.accept(ResearchNotesItem.DESCRIPTION_KEY, "Read to give your team research points.");
        lang.accept(ResearchNotesItem.READ_KEY, "The notes give your team %s research points");
        lang.accept(ResearchNotesItem.OFF_KEY, "Research is turned off on this server");
        lang.accept(SkipTokenItem.USED_KEY, "Skip token added; your team has %s");
        lang.accept(ResearchCommand.UNKNOWN_TREE_KEY, "No research tree %s");
        lang.accept(ResearchCommand.UNKNOWN_ENTRY_KEY, "Research tree %s has no entry %s");
        lang.accept(ResearchCommand.GRANTED_KEY, "Granted %s to %s teams");
        lang.accept(ResearchCommand.REVOKED_KEY, "Took %s back from %s teams");
        lang.accept(ResearchCommand.RESET_KEY, "Reset %s for %s teams");
        lang.accept(ResearchCommand.UNCHANGED_KEY, "Nothing changed for those teams");
    }
}
