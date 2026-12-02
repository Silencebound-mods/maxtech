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

    private static final String CPU = "gui." + MaxtechStorage.MOD_ID + ".crafting_cpus.";
    public static final String CPU_TITLE = CPU + "title";
    public static final String CPU_STATUS = CPU + "status";
    public static final String CPU_NONE = CPU + "none";
    public static final String CPU_NAME = CPU + "name";
    public static final String CPU_IDLE = CPU + "idle";
    public static final String CPU_CONFLICT = CPU + "conflict";
    public static final String CPU_COUNT = CPU + "count";
    public static final String CPU_COUNT_LEFT = CPU + "count_left";
    public static final String CPU_COUNT_NO_POWER = CPU + "count_no_power";
    public static final String CPU_LIST_TITLE = CPU + "list_title";
    public static final String CPU_LIST_STATUS = CPU + "list_status";
    public static final String CPU_LIST_STATUS_TOP = CPU + "list_status_top";
    public static final String CPU_LIST_NONE = CPU + "list_none";
    public static final String CPU_STEP = CPU + "step";
    /** A Recipe Book step with its worker group: "3/8, 2 of 5 busy". */
    public static final String CPU_STEP_WORKERS = CPU + "step_workers";
    /** A Recipe Book step whose worker group holds it up: "3/8, stuck: the machine is full". */
    public static final String CPU_STEP_STUCK = CPU + "step_stuck";
    public static final String CPU_HINT = CPU + "hint";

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
        add(CPU_TITLE, "Crafting CPUs");
        add(CPU_STATUS, "%s of %s busy");
        add(CPU_NONE, "No crafting CPUs");
        add(CPU_NAME, "CPU %s");
        add(CPU_IDLE, "idle");
        add(CPU_CONFLICT, "conflict");
        add(CPU_COUNT, "%s/%s");
        add(CPU_COUNT_LEFT, "%s/%s, ~%s left");
        add(CPU_COUNT_NO_POWER, "%s/%s, waiting for power");
        add(CPU_LIST_TITLE, "Running steps");
        add(CPU_LIST_STATUS, "%s running");
        add(CPU_LIST_STATUS_TOP, "top %s of %s running");
        add(CPU_LIST_NONE, "No step running");
        add(CPU_STEP, "%s/%s, %s running");
        add(CPU_STEP_WORKERS, "%s/%s, %s of %s busy");
        add(CPU_STEP_STUCK, "%s/%s, stuck: %s");
        add(CPU_HINT, "The network's crafting CPUs. One line per CPU shows its item, progress and time left; "
                + "Running steps lists the steps with crafts in machines now. Change it with the style button.");
    }

    private static void add(String key, String english) {
        ModContent.CONTENT.translation(key, english);
    }
}
