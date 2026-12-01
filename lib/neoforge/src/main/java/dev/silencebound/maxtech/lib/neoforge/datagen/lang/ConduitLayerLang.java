package dev.silencebound.maxtech.lib.neoforge.datagen.lang;

import dev.silencebound.maxtech.lib.api.menu.MenuChoice;
import dev.silencebound.maxtech.lib.tool.layer.ConduitLayerContent;
import dev.silencebound.maxtech.lib.tool.layer.LayerPlan;
import dev.silencebound.maxtech.lib.tool.layer.LayerSettings;
import java.util.Locale;
import java.util.function.BiConsumer;

/** The cable layer: its name, tooltip, messages and settings menu. Player text says "cable", never "conduit". */
final class ConduitLayerLang {
    private ConduitLayerLang() {
    }

    static void addTo(BiConsumer<String, String> lang) {
        lang.accept(ConduitLayerContent.CONDUIT_LAYER.get().getDescriptionId(), "Cable Layer");
        lang.accept(ConduitLayerContent.DESCRIPTION_KEY,
                "Use on two blocks to plan a run of cable, then again to lay it. Use in the air for settings;"
                        + " sneak-use on a cable to pick it, anywhere else to drop the plan or take back the last run.");
        lang.accept(ConduitLayerContent.CONDUIT_KEY, "Lays: %s");
        lang.accept(ConduitLayerContent.NO_CONDUIT_KEY, "Lays: nothing yet; sneak-use on a cable to pick it");
        lang.accept(ConduitLayerContent.MODE_KEY, "%s, %s, %s");
        lang.accept(ConduitLayerContent.DEEP_MODE_KEY, "%s, %s, %s %s blocks down");
        lang.accept(ConduitLayerContent.START_KEY, "Start: %s, %s, %s");
        lang.accept(ConduitLayerContent.LAST_RUN_KEY, "Last run: %s blocks; sneak-use to take it back");
        lang.accept(ConduitLayerContent.START_SET_KEY, "Start set at %s, %s, %s; now use on the end");
        lang.accept(ConduitLayerContent.DROPPED_KEY, "Run dropped");
        lang.accept(ConduitLayerContent.CONDUIT_SET_KEY, "Now laying %s");
        lang.accept(ConduitLayerContent.PREVIEW_KEY,
                "Run of %s blocks: %s cables, %s blocks dug. Use on the end again to lay it");
        lang.accept(ConduitLayerContent.PREVIEW_PICK_UP_KEY, "Picks up %s cables. Use on the end again to confirm");
        lang.accept(ConduitLayerContent.LAID_KEY, "Laid %s cables");
        lang.accept(ConduitLayerContent.PICKED_UP_KEY, "Picked up %s cables");
        lang.accept(ConduitLayerContent.UNDONE_KEY, "Took back %s cables");
        lang.accept(ConduitLayerContent.STOPPED_KEY, "Did %s cables; stopped at %s, %s, %s");
        lang.accept(ConduitLayerContent.NO_SOURCE_KEY, "The layer's linked storage is out of reach");
        lang.accept(ConduitLayerContent.SHORT_KEY, "Not enough cable: this run needs %s");
        lang.accept(ConduitLayerContent.NO_RUN_KEY, "No run to take back");
        lang.accept(ConduitLayerContent.OTHER_LEVEL_KEY, "That run is in another dimension");
        lang.accept(ConduitLayerContent.USE_ON_CONDUIT_KEY, "Picking up: use on the cables at both ends");
        problem(lang, LayerPlan.Problem.NO_CONDUIT, "Pick a cable first: sneak-use the layer on one");
        problem(lang, LayerPlan.Problem.TOO_LONG, "Too long: a run is at most %s blocks");
        problem(lang, LayerPlan.Problem.NO_PATH, "No way through between these ends");
        problem(lang, LayerPlan.Problem.BLOCKED, "Blocked at %s, %s, %s");
        problem(lang, LayerPlan.Problem.UNLOADED, "Not loaded at %s, %s, %s");
        problem(lang, LayerPlan.Problem.NOT_A_CONDUIT, "No cable at %s, %s, %s");
        problem(lang, LayerPlan.Problem.NOT_CONNECTED, "These cables are not connected");
        lang.accept(ConduitLayerContent.MENU_TITLE_KEY, "Cable Layer");
        lang.accept(ConduitLayerContent.ACTION_LABEL_KEY, "Use");
        lang.accept(ConduitLayerContent.ACTION_LABEL_KEY + ".tooltip", "Use: %s");
        lang.accept(ConduitLayerContent.PATH_LABEL_KEY, "Path");
        lang.accept(ConduitLayerContent.PATH_LABEL_KEY + ".tooltip", "Path: %s");
        lang.accept(ConduitLayerContent.ROUTE_LABEL_KEY, "Route");
        lang.accept(ConduitLayerContent.ROUTE_LABEL_KEY + ".tooltip", "Route: %s");
        lang.accept(ConduitLayerContent.DEPTH_LABEL_KEY, "Depth");
        lang.accept(ConduitLayerContent.DEPTH_LABEL_KEY + ".tooltip", "Depth: %s");
        choice(lang, LayerSettings.Action.LAY, "Lay", "Lays a new run between the two blocks you use it on");
        choice(lang, LayerSettings.Action.PICK_UP, "Pick up",
                "Picks up the connected cables between the two cables you use it on");
        choice(lang, LayerSettings.PathMode.SHORTEST, "Shortest", "The fewest blocks, around what is in the way");
        choice(lang, LayerSettings.PathMode.STRAIGHT, "Straight",
                "Straight lines with corners: along X, then Z, then up or down");
        choice(lang, LayerSettings.PathMode.FOLLOW_WALL, "Follow walls",
                "Along floors and walls rather than through open air");
        choice(lang, LayerSettings.Route.SURFACE, "Surface", "Through free space only");
        choice(lang, LayerSettings.Route.DEEP, "Deep",
                "Down at the start, along at the set depth, up at the end; dug blocks drop as mined");
        choice(lang, LayerSettings.Route.COVERED, "Covered",
                "In the top block of the ground, which stays on the cable as a facade");
        for (LayerSettings.Depth depth : LayerSettings.Depth.values()) {
            choice(lang, depth, depth.blocks() == 1 ? "1 block" : depth.blocks() + " blocks",
                    "How far below the lower end a deep run goes");
        }
    }

    private static void problem(BiConsumer<String, String> lang, LayerPlan.Problem problem, String text) {
        lang.accept(ConduitLayerContent.PROBLEM_KEY + problem.name().toLowerCase(Locale.ROOT), text);
    }

    private static void choice(BiConsumer<String, String> lang, MenuChoice choice, String name, String hint) {
        lang.accept(choice.translationKey(), name);
        lang.accept(choice.hintKey(), hint);
    }
}
