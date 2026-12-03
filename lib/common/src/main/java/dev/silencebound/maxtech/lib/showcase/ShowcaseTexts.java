package dev.silencebound.maxtech.lib.showcase;

/** The showcase's lang keys; the English lines are in the language provider's {@code ShowcaseLang}. */
public final class ShowcaseTexts {
    private static final String PREFIX = "showcase.maxtech_lib.";

    public static final String SIGN_VERSION = key("sign.version");
    public static final String SIGN_MISSING = key("sign.missing");
    public static final String SIGN_MENU = key("sign.menu");
    public static final String SIGN_MENU_HINT = key("sign.menu_hint");
    public static final String SIGN_BACK = key("sign.back");
    public static final String SIGN_BACK_HINT = key("sign.back_hint");

    public static final String REFUSED = key("msg.refused");
    public static final String UNKNOWN = key("msg.unknown");
    public static final String UNAVAILABLE = key("msg.unavailable");
    public static final String NO_HALL = key("msg.no_hall");
    public static final String RESET = key("msg.reset");
    public static final String WARNING = key("msg.warning");
    public static final String NOT_IN_HALL = key("msg.not_in_hall");
    public static final String LIST = key("msg.list");
    public static final String LIST_LINE = key("msg.list_line");
    public static final String TEST_BUSY = key("msg.test_busy");
    public static final String BUILD_BUSY = key("msg.build_busy");
    public static final String TEST_STARTED = key("msg.test_started");
    public static final String TEST_DONE = key("msg.test_done");
    public static final String GIVEN = key("msg.given");
    public static final String STEPS_RESET = key("msg.steps_reset");
    public static final String DEV_ONLY = key("msg.dev_only");
    public static final String COPIED = key("msg.copied");
    public static final String BATCH_DONE = key("msg.batch_done");

    public static final String FAIL_TIMEOUT = key("fail.timeout");
    public static final String FAIL_ERROR = key("fail.error");
    public static final String FAIL_BUILD = key("fail.build");

    public static final String MENU_TITLE = key("menu.title");
    public static final String MENU_COUNT = key("menu.count");
    public static final String MENU_COUNT_HALL = key("menu.count_hall");
    public static final String MENU_SEARCH = key("menu.search");
    public static final String MENU_BACK = key("menu.back");
    public static final String MENU_ALL = key("menu.all");
    public static final String MENU_NOT_LOADED = key("menu.not_loaded");
    public static final String MENU_NEW = key("menu.new");
    public static final String MENU_BUILD = key("menu.build");
    public static final String MENU_GOTO = key("menu.goto");
    public static final String MENU_DEV = key("menu.dev");
    public static final String MENU_RESET_STEPS = key("menu.reset_steps");
    public static final String MENU_RUN = key("menu.run");
    public static final String MENU_TEST = key("menu.test");
    public static final String MENU_SCREENSHOT = key("menu.screenshot");
    public static final String MENU_ON = key("menu.on");
    public static final String MENU_OFF = key("menu.off");
    public static final String MENU_LAST_RUN = key("menu.last_run");
    public static final String MENU_NEVER = key("menu.never");
    public static final String MENU_RESULTS = key("menu.results");
    public static final String MENU_PASS = key("menu.pass");
    public static final String MENU_FAIL = key("menu.fail");
    public static final String MENU_NOT_RUN = key("menu.not_run");
    public static final String MENU_LEGEND_NEW = key("menu.legend_new");
    public static final String MENU_EMPTY = key("menu.empty");
    public static final String MENU_GROUP = key("menu.group");

    public static final String RESULTS_TITLE = key("results.title");
    public static final String RESULTS_RUNNING = key("results.running");
    public static final String RESULTS_SUMMARY = key("results.summary");
    public static final String RESULTS_STEPS = key("results.steps");
    public static final String RESULTS_PARTIAL = key("results.partial");
    public static final String RESULTS_NOT_LOADED = key("results.not_loaded");
    public static final String RESULTS_STEP = key("results.step");
    public static final String RESULTS_RERUN = key("results.rerun");
    public static final String RESULTS_SHOW = key("results.show");
    public static final String RESULTS_FAILED_ONLY = key("results.failed_only");
    public static final String RESULTS_BACK = key("results.back");

    public static final String CONFIRM_TEXT = key("confirm.text");
    public static final String CONFIRM_YES = key("confirm.yes");
    public static final String CONFIRM_NO = key("confirm.no");

    public static final String CHECKLIST_TITLE = key("checklist.title");
    public static final String CHECKLIST_TRY = key("checklist.try");
    public static final String CHECKLIST_EXPECT = key("checklist.expect");
    public static final String CHECKLIST_DONE = key("checklist.done");
    public static final String CHECKLIST_RESET = key("checklist.reset");
    public static final String CHECKLIST_GIVE = key("checklist.give");
    public static final String CHECKLIST_REPORT = key("checklist.report");
    public static final String CHECKLIST_NEXT = key("checklist.next");
    public static final String CHECKLIST_HINT = key("checklist.hint");

    public static final String SHOT_TITLE = key("shot.title");
    public static final String SHOT_CAMERA = key("shot.camera");
    public static final String SHOT_HIDE_HUD = key("shot.hide_hud");
    public static final String SHOT_NOON = key("shot.noon");
    public static final String SHOT_CAPTURE = key("shot.capture");
    public static final String SHOT_BATCH = key("shot.batch");
    public static final String SHOT_EXIT = key("shot.exit");
    public static final String SHOT_INFO = key("shot.info");
    public static final String SHOT_HINT = key("shot.hint");

    public static final String KEY = "key.maxtech_lib.showcase";
    public static final String KEY_CATEGORY = "key.categories.maxtech_lib";

    private ShowcaseTexts() {
    }

    private static String key(String path) {
        return PREFIX + path;
    }
}
