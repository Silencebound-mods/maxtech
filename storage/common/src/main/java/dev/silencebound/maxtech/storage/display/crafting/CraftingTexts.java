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

    private static final String DETAIL = "gui." + MaxtechStorage.MOD_ID + ".crafting_detail.";
    public static final String BLOCKERS_TITLE = DETAIL + "blockers_title";
    public static final String STEPS_TITLE = DETAIL + "steps_title";
    public static final String NO_JOB = DETAIL + "no_job";
    public static final String JOB = DETAIL + "job";
    public static final String NO_BLOCKERS = DETAIL + "no_blockers";
    public static final String BLOCKED = DETAIL + "blocked";
    public static final String NEEDS_CPU = DETAIL + "needs_cpu";
    public static final String WAITING_FOR = DETAIL + "waiting_for";
    public static final String STEP_DONE = DETAIL + "step_done";
    public static final String STEP_RUNNING = DETAIL + "step_running";
    public static final String STEP_WAITING = DETAIL + "step_waiting";
    public static final String STEP_WAITING_FOR = DETAIL + "step_waiting_for";
    public static final String BLOCKERS_HINT = DETAIL + "blockers_hint";
    public static final String STEPS_HINT = DETAIL + "steps_hint";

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
        add(BLOCKERS_TITLE, "Blockers");
        add(STEPS_TITLE, "Steps");
        add(NO_JOB, "No crafting job");
        add(JOB, "%s x%s");
        add(NO_BLOCKERS, "Nothing holds it up");
        add(BLOCKED, "%s held up");
        add(NEEDS_CPU, "no free CPU");
        add(WAITING_FOR, "waiting for %s %s");
        add(STEP_DONE, "%s/%s done");
        add(STEP_RUNNING, "%s/%s running");
        add(STEP_WAITING, "%s/%s waiting");
        add(STEP_WAITING_FOR, "%s/%s: %s");
        add(BLOCKERS_HINT, "Only what holds one crafting job up, each with its reason and the missing amount. "
                + "Pick an item to follow its job; otherwise the newest running job.");
        add(STEPS_HINT, "One row per step of a crafting job with crafts done of total and its state. "
                + "Pick an item to follow its job; otherwise the newest running job.");
    }

    private static void add(String key, String english) {
        ModContent.CONTENT.translation(key, english);
    }
}
