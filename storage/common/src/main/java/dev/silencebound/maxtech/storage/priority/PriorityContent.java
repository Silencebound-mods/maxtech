package dev.silencebound.maxtech.storage.priority;

import dev.silencebound.maxtech.storage.registry.ModContent;

/** The priority page's lang entries. Nothing registered beyond them. */
public final class PriorityContent {
    static {
        ModContent.CONTENT.translation(PriorityControl.TITLE_KEY, "Priority");
        ModContent.CONTENT.translation(PriorityControl.VALUE_KEY, "Priority: %s");
        ModContent.CONTENT.translation(PriorityControl.HELP_KEY, "Higher priority fills first");
        ModContent.CONTENT.translation(PriorityControl.BACK_KEY, "Back");
        ModContent.CONTENT.translation(PriorityControl.PAIR_KEY, "insert %s, extract %s");
        ModContent.CONTENT.translation(PriorityControl.INSERT_KEY, "Insert");
        ModContent.CONTENT.translation(PriorityControl.EXTRACT_KEY, "Extract");
        ModContent.CONTENT.translation(PriorityControl.LINKED_KEY, "Linked");
        ModContent.CONTENT.translation(PriorityControl.SPLIT_KEY, "Split");
        ModContent.CONTENT.translation(PriorityControl.LINK_HELP_KEY,
                "Linked: one value for both. Split: fill one store first, empty another first.");
    }

    private PriorityContent() {
    }

    /**
     * Loads the class during mod construction so the entries above are queued before datagen runs, and registers the
     * packet.
     */
    public static void init() {
        PriorityPayloads.register();
    }
}
