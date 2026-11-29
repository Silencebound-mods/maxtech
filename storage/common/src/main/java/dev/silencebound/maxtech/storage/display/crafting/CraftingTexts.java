package dev.silencebound.maxtech.storage.display.crafting;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.registry.ModContent;

/** The crafting status screen's lang keys and their English. */
public final class CraftingTexts {
    private static final String KEY = "gui." + MaxtechStorage.MOD_ID + ".crafting_status.";

    public static final String TITLE = KEY + "title";
    public static final String STATUS = KEY + "status";
    public static final String EMPTY = KEY + "empty";
    public static final String ROW = KEY + "row";
    public static final String QUEUED = KEY + "queued";
    public static final String RUNNING = KEY + "running";
    public static final String WAITING = KEY + "waiting";
    public static final String STUCK = KEY + "stuck";
    public static final String HINT = KEY + "hint";

    private CraftingTexts() {
    }

    /** Queues the English texts; during mod construction. */
    public static void init() {
        add(TITLE, "Crafting");
        add(STATUS, "%s jobs, %s held up");
        add(EMPTY, "No crafting jobs");
        add(ROW, "%s x%s");
        add(QUEUED, "waiting for a CPU");
        add(RUNNING, "running %s%%");
        add(WAITING, "waiting for ingredients");
        add(STUCK, "stuck: %s");
        add(HINT, "The network's crafting jobs, newest first, with progress and what holds them up.");
    }

    private static void add(String key, String english) {
        ModContent.CONTENT.translation(key, english);
    }
}
