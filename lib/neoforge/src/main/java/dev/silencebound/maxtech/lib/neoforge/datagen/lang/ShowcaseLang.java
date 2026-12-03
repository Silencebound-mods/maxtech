package dev.silencebound.maxtech.lib.neoforge.datagen.lang;

import dev.silencebound.maxtech.lib.showcase.ShowcaseTexts;
import java.util.function.BiConsumer;

/** The showcase: hall signs, chat messages, the menu, the checklist, screenshot mode and the key. */
final class ShowcaseLang {
    private ShowcaseLang() {
    }

    static void addTo(BiConsumer<String, String> lang) {
        lang.accept(ShowcaseTexts.SIGN_VERSION, "v%s");
        lang.accept(ShowcaseTexts.SIGN_MISSING, "Needs %s");
        lang.accept(ShowcaseTexts.SIGN_MENU, "Showcase menu");
        lang.accept(ShowcaseTexts.SIGN_MENU_HINT, "Use the lectern");
        lang.accept(ShowcaseTexts.SIGN_BACK, "Back to the world");
        lang.accept(ShowcaseTexts.SIGN_BACK_HINT, "Step on the pad");

        lang.accept(ShowcaseTexts.REFUSED, "Only ops and players in creative may use the showcase");
        lang.accept(ShowcaseTexts.UNKNOWN, "No showcase station %s");
        lang.accept(ShowcaseTexts.UNAVAILABLE, "%s needs %s, which is not loaded");
        lang.accept(ShowcaseTexts.NO_HALL, "The showroom dimension is missing");
        lang.accept(ShowcaseTexts.RESET, "Reset %s");
        lang.accept(ShowcaseTexts.WARNING, "Showcase: %s");
        lang.accept(ShowcaseTexts.NOT_IN_HALL, "You are not in the showroom");
        lang.accept(ShowcaseTexts.LIST, "Showcase stations (click to go there):");
        lang.accept(ShowcaseTexts.LIST_LINE, "%s %s v%s");
        lang.accept(ShowcaseTexts.TEST_BUSY, "A smoke test is running already");
        lang.accept(ShowcaseTexts.BUILD_BUSY, "A smoke test is running; build and reset wait until it ends");
        lang.accept(ShowcaseTexts.TEST_STARTED, "Smoke test started: %s stations");
        lang.accept(ShowcaseTexts.TEST_DONE, "Smoke test done in %s s: %s pass, %s fail, %s not run");
        lang.accept(ShowcaseTexts.GIVEN, "Gave the items of %s");
        lang.accept(ShowcaseTexts.STEPS_RESET, "Cleared your ticks on every station");
        lang.accept(ShowcaseTexts.DEV_ONLY, "Only in dev builds");
        lang.accept(ShowcaseTexts.COPIED, "Copied the report line");
        lang.accept(ShowcaseTexts.BATCH_DONE, "Batch capture done: %s shots");

        lang.accept(ShowcaseTexts.FAIL_TIMEOUT, "No result after %s ticks");
        lang.accept(ShowcaseTexts.FAIL_ERROR, "Error: %s");
        lang.accept(ShowcaseTexts.FAIL_BUILD, "The build failed: %s");

        lang.accept(ShowcaseTexts.MENU_TITLE, "Showcase");
        lang.accept(ShowcaseTexts.MENU_COUNT, "%s stations");
        lang.accept(ShowcaseTexts.MENU_COUNT_HALL, "%s stations · hall");
        lang.accept(ShowcaseTexts.MENU_SEARCH, "Search");
        lang.accept(ShowcaseTexts.MENU_BACK, "Back to world");
        lang.accept(ShowcaseTexts.MENU_ALL, "All");
        lang.accept(ShowcaseTexts.MENU_NOT_LOADED, "%s (not loaded)");
        lang.accept(ShowcaseTexts.MENU_NEW, "NEW");
        lang.accept(ShowcaseTexts.MENU_BUILD, "Build");
        lang.accept(ShowcaseTexts.MENU_GOTO, "Go to");
        lang.accept(ShowcaseTexts.MENU_DEV, "dev");
        lang.accept(ShowcaseTexts.MENU_RESET_STEPS, "Reset all steps");
        lang.accept(ShowcaseTexts.MENU_RUN, "Run");
        lang.accept(ShowcaseTexts.MENU_TEST, "Run smoke test");
        lang.accept(ShowcaseTexts.MENU_SCREENSHOT, "Screenshot mode: %s");
        lang.accept(ShowcaseTexts.MENU_ON, "on");
        lang.accept(ShowcaseTexts.MENU_OFF, "off");
        lang.accept(ShowcaseTexts.MENU_LAST_RUN, "last run %s min ago");
        lang.accept(ShowcaseTexts.MENU_NEVER, "no smoke test yet");
        lang.accept(ShowcaseTexts.MENU_RESULTS, "Results");
        lang.accept(ShowcaseTexts.MENU_PASS, "pass");
        lang.accept(ShowcaseTexts.MENU_FAIL, "fail");
        lang.accept(ShowcaseTexts.MENU_NOT_RUN, "not run");
        lang.accept(ShowcaseTexts.MENU_LEGEND_NEW, "until you open it");
        lang.accept(ShowcaseTexts.MENU_EMPTY, "No stations match");
        lang.accept(ShowcaseTexts.MENU_GROUP, "%s · %s");

        lang.accept(ShowcaseTexts.RESULTS_TITLE, "Smoke test");
        lang.accept(ShowcaseTexts.RESULTS_RUNNING, "Running: %s of %s stations done");
        lang.accept(ShowcaseTexts.RESULTS_SUMMARY, "%s pass, %s fail, %s not run");
        lang.accept(ShowcaseTexts.RESULTS_STEPS, "%s steps");
        lang.accept(ShowcaseTexts.RESULTS_PARTIAL, "%s of %s steps");
        lang.accept(ShowcaseTexts.RESULTS_NOT_LOADED, "(%s not loaded)");
        lang.accept(ShowcaseTexts.RESULTS_STEP, "Step %s: %s");
        lang.accept(ShowcaseTexts.RESULTS_RERUN, "Rerun");
        lang.accept(ShowcaseTexts.RESULTS_SHOW, "Show me");
        lang.accept(ShowcaseTexts.RESULTS_FAILED_ONLY, "Run failed only");
        lang.accept(ShowcaseTexts.RESULTS_BACK, "Back");

        lang.accept(ShowcaseTexts.CONFIRM_TEXT,
                "%s other players are in the showroom. The smoke test rebuilds every station. Run it anyway?");
        lang.accept(ShowcaseTexts.CONFIRM_YES, "Run");
        lang.accept(ShowcaseTexts.CONFIRM_NO, "Cancel");

        lang.accept(ShowcaseTexts.CHECKLIST_TITLE, "%s v%s · %s/%s");
        lang.accept(ShowcaseTexts.CHECKLIST_TRY, "Try %s");
        lang.accept(ShowcaseTexts.CHECKLIST_EXPECT, "Expect %s");
        lang.accept(ShowcaseTexts.CHECKLIST_DONE, "All steps done");
        lang.accept(ShowcaseTexts.CHECKLIST_RESET, "Reset station");
        lang.accept(ShowcaseTexts.CHECKLIST_GIVE, "Give items");
        lang.accept(ShowcaseTexts.CHECKLIST_REPORT, "Report a problem");
        lang.accept(ShowcaseTexts.CHECKLIST_NEXT, "Next station");
        lang.accept(ShowcaseTexts.CHECKLIST_HINT, "%s: tick steps, reset, give items");

        lang.accept(ShowcaseTexts.SHOT_TITLE, "Screenshot mode");
        lang.accept(ShowcaseTexts.SHOT_CAMERA, "Camera %s");
        lang.accept(ShowcaseTexts.SHOT_HIDE_HUD, "Hide HUD");
        lang.accept(ShowcaseTexts.SHOT_NOON, "Noon, clear");
        lang.accept(ShowcaseTexts.SHOT_CAPTURE, "Capture");
        lang.accept(ShowcaseTexts.SHOT_BATCH, "Batch capture");
        lang.accept(ShowcaseTexts.SHOT_EXIT, "Exit");
        lang.accept(ShowcaseTexts.SHOT_INFO, "%s · cam %s/%s");
        lang.accept(ShowcaseTexts.SHOT_HINT, "Screenshot mode: %s opens the toolbar");

        lang.accept(ShowcaseTexts.KEY, "Showcase menu, checklist or toolbar");
        lang.accept(ShowcaseTexts.KEY_CATEGORY, "MaxTech");
    }
}
