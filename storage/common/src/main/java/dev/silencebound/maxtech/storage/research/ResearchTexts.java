package dev.silencebound.maxtech.storage.research;

import dev.silencebound.maxtech.lib.api.research.ResearchEntry;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.registry.ModContent;
import net.minecraft.resources.ResourceLocation;

/** The research screen's lang keys, with their English lines, and the keys of node, tier, unlock and branch names. */
public final class ResearchTexts {
    public static final String POINTS = key("points");
    public static final String TOKENS = key("tokens");
    public static final String NEXT_TOKEN = key("next_token");
    public static final String OFF = key("off");
    public static final String LOCKED = key("locked");
    public static final String AVAILABLE = key("available");
    public static final String COMPLETE = key("complete");
    public static final String REQUIRES = key("requires");
    /** The second line of a locked list row: the first earlier research still open. */
    public static final String NEEDS = key("needs");
    public static final String UNLOCKS = key("unlocks");
    public static final String ANY_OF = key("any_of");
    public static final String SKIPPED = key("skipped");
    public static final String PUZZLE = key("puzzle");
    public static final String PUZZLE_MISSING = key("puzzle_missing");
    public static final String SPEND = key("spend");
    public static final String USE_TOKEN = key("use_token");
    public static final String NEXT_TIER = key("next_tier");
    public static final String TIER_PROGRESS = key("tier_progress");
    public static final String TIER_MATERIAL = key("tier_material");
    public static final String TIER_NEXT_NODE = key("tier_next_node");
    public static final String ALL_DONE = key("all_done");
    public static final String WAITING = key("waiting");

    static {
        ModContent.CONTENT.translation(POINTS, "Points: %s");
        ModContent.CONTENT.translation(TOKENS, "Skip tokens: %s");
        ModContent.CONTENT.translation(NEXT_TOKEN, "Next token: %s / %s points");
        ModContent.CONTENT.translation(OFF, "Research is off: everything is unlocked");
        ModContent.CONTENT.translation(LOCKED, "Needs earlier research");
        ModContent.CONTENT.translation(AVAILABLE, "Available");
        ModContent.CONTENT.translation(COMPLETE, "Complete");
        ModContent.CONTENT.translation(REQUIRES, "Requires: %s");
        ModContent.CONTENT.translation(NEEDS, "Needs %s");
        ModContent.CONTENT.translation(UNLOCKS, "Unlocks: %s");
        ModContent.CONTENT.translation(ANY_OF, "Complete any one:");
        ModContent.CONTENT.translation(SKIPPED, "%s (not in this pack)");
        ModContent.CONTENT.translation(PUZZLE, "Solve %s (%s)");
        ModContent.CONTENT.translation(PUZZLE_MISSING, "%s (puzzle not available)");
        ModContent.CONTENT.translation(SPEND, "Spend %s points");
        ModContent.CONTENT.translation(USE_TOKEN, "Use a skip token");
        ModContent.CONTENT.translation(NEXT_TIER, "Next: %s");
        ModContent.CONTENT.translation(TIER_PROGRESS, "%s of %s research done");
        ModContent.CONTENT.translation(TIER_MATERIAL, "Material: %s");
        ModContent.CONTENT.translation(TIER_NEXT_NODE, "Up next: %s");
        ModContent.CONTENT.translation(ALL_DONE, "All research is complete");
        ModContent.CONTENT.translation(WAITING, "Reading research...");
        for (TaskType type : TaskType.values()) {
            ModContent.CONTENT.translation(task(type), switch (type) {
                case STORE_KINDS -> "Store %s types in one network";
                case STORE_ITEMS -> "Store %s items in one network";
                case CELL_FILL -> "Fill a cell to %s%%";
                case MACHINE_RUNS -> "Finish %s machine runs";
                case REFINE_AMOUNT -> "Refine %s items";
                case PROCESSORS_MADE -> "Make %s processors";
                case DRIVES_RUNNING -> "Run %s drives in one network";
                case PORTS_THROUGHPUT -> "Move %s items through ports";
            });
        }
        ModContent.CONTENT.translation(key("filter"), "%s (%s)");
    }

    private ResearchTexts() {
    }

    /** The line of a task of {@code type}, taking the target. */
    public static String task(TaskType type) {
        return key("task." + type.getSerializedName());
    }

    /** A task line with its filter (an item, tag or machine) appended. */
    public static String filter() {
        return key("filter");
    }

    /** The lang key of the name of node {@code id}: {@code research.<namespace>.<path>} (Lib's entry name key). */
    public static String nameKey(ResourceLocation id) {
        return ResearchEntry.nameKey(id);
    }

    /** The lang key of the name of tier {@code tier} of the ladder. */
    public static String tierKey(int tier) {
        return "research." + MaxtechStorage.MOD_ID + ".tier." + tier;
    }

    /** The lang key of the material tier {@code tier} brings. */
    public static String tierMaterialKey(int tier) {
        return tierKey(tier) + ".material";
    }

    /** The lang key of the name of unlock id {@code unlock}. */
    public static String unlockKey(ResourceLocation unlock) {
        return "research." + unlock.getNamespace() + ".unlock." + unlock.getPath();
    }

    /** The lang key of the name of branch {@code branch}. */
    public static String branchKey(String branch) {
        return "research." + MaxtechStorage.MOD_ID + ".branch." + branch;
    }

    /** Loads the class so its lines are declared. */
    static void init() {
    }

    private static String key(String name) {
        return "gui." + MaxtechStorage.MOD_ID + ".research." + name;
    }
}
