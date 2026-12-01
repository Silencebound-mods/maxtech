package dev.silencebound.maxtech.storage.dev;

import java.util.function.Predicate;

/**
 * Which optional mods are loaded, for the showcase's compat stations. Common code cannot ask the loader, so the
 * NeoForge glue sets the check at startup; until then (and in the plain GameTest suite) no mod counts as loaded, which
 * makes every compat station build its "run with the flag" sign. Dev tooling only.
 */
public final class ShowcaseMods {
    /** Mod ids the compat stations ask about. */
    public static final String CREATE = "create";
    public static final String BUILDING_GADGETS = "buildinggadgets2";
    public static final String CONSTRUCTION_WAND = "constructionwand";
    public static final String EMI = "emi";
    public static final String MEKANISM = "mekanism";

    private static volatile Predicate<String> loaded = id -> false;

    private ShowcaseMods() {
    }

    /** Sets the loaded check; called once at startup by the loader glue. */
    public static void use(Predicate<String> check) {
        loaded = check;
    }

    /** Whether the mod {@code id} is loaded. */
    public static boolean loaded(String id) {
        return loaded.test(id);
    }
}
