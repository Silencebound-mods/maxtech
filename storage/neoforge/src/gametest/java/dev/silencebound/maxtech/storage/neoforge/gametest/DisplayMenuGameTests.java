package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.condition.ConditionMenu;
import dev.silencebound.maxtech.storage.display.DisplayContent;
import dev.silencebound.maxtech.storage.display.DisplayControls;
import dev.silencebound.maxtech.storage.display.ChartSettings;
import dev.silencebound.maxtech.storage.display.DisplayMenu;
import dev.silencebound.maxtech.storage.display.DisplayMode;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplayPreset;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayTargetSave;
import dev.silencebound.maxtech.storage.display.DisplayTextSave;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.research.ResearchUnlocks;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The display settings GUI's server side: every button changes the whole wall, the ghost slot sets the counted item and
 * its first tag, strangers are refused, and the graph modes need the {@code holo_graphs} research (skipped while the
 * player's team lacks it; offered with research off).
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class DisplayMenuGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final String SETTINGS = "display_menu_settings";
    private static final String GRAPHS = "display_menu_graphs_without_research";
    private static final String STYLES = "display_menu_styles";
    private static final String PRESETS = "display_menu_presets";
    private static final String PICKER = "display_menu_source_picker";
    private static final String SET = "display_menu_set_values";

    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        FUNCTIONS.register(SETTINGS, () -> StorageTestEnvironment.clearing(DisplayMenuGameTests::settings));
        FUNCTIONS.register(STYLES, () -> StorageTestEnvironment.clearing(DisplayMenuGameTests::styles));
        FUNCTIONS.register(PRESETS, () -> StorageTestEnvironment.clearing(DisplayMenuGameTests::presets));
        FUNCTIONS.register(SET, () -> StorageTestEnvironment.clearing(DisplayMenuGameTests::setValues));
        FUNCTIONS.register(PICKER, () -> StorageTestEnvironment.clearing(DisplayMenuGameTests::picker));
        FUNCTIONS.register(GRAPHS, () -> StorageTestEnvironment.clearing(DisplayMenuGameTests::graphs));
    }

    private DisplayMenuGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        test(event, SETTINGS, event.registerEnvironment(MaxtechStorage.id(SETTINGS), StorageTestEnvironment.plain()));
        test(event, STYLES, event.registerEnvironment(MaxtechStorage.id(STYLES), StorageTestEnvironment.plain()));
        test(event, PRESETS, event.registerEnvironment(MaxtechStorage.id(PRESETS), StorageTestEnvironment.plain()));
        test(event, SET, event.registerEnvironment(MaxtechStorage.id(SET), StorageTestEnvironment.plain()));
        test(event, PICKER, event.registerEnvironment(MaxtechStorage.id(PICKER), StorageTestEnvironment.plain()));
        test(event, GRAPHS, event.registerEnvironment(MaxtechStorage.id(GRAPHS),
                new StorageTestEnvironment("research.preset", "off", false)));
    }

    private static void test(RegisterGameTestsEvent event, String name,
            Holder<TestEnvironmentDefinition<?>> environment) {
        event.registerTest(MaxtechStorage.id(name),
                new FunctionGameTestInstance(
                        ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(name)),
                        new TestData<>(environment, STRUCTURE, 200, 0, true)));
    }

    private static int source(DisplaySourceKind source) {
        return DisplayMenu.SOURCE_BASE + source.id();
    }

    /** Two panels side by side (one wall), owned by {@code owner}; returns the first. */
    private static DisplayPanelBlockEntity wall(GameTestHelper helper, ServerPlayer owner) {
        DisplayPanelBlockEntity first = DisplayGameTests.panel(helper, new BlockPos(2, 1, 1), Direction.NORTH);
        DisplayPanelBlockEntity second = DisplayGameTests.panel(helper, new BlockPos(3, 1, 1), Direction.NORTH);
        first.setOwner(OwnerRecord.of(owner));
        second.setOwner(OwnerRecord.of(owner));
        return first;
    }

    private static DisplayPanelBlockEntity second(GameTestHelper helper) {
        return GameTestHelpers.getBlockEntity(helper, new BlockPos(3, 1, 1), DisplayPanelBlockEntity.class);
    }

    private static void settings(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "display_owner");
        DisplayPanelBlockEntity panel = wall(helper, owner);
        helper.startSequence()
                // A north-facing wall is anchored at its east end; the GUI is opened on the other panel.
                .thenWaitUntil(() -> helper.assertValueEqual(panel.anchor(), second(helper).getBlockPos(),
                        "the wall's anchor"))
                .thenExecute(() -> {
                    helper.assertFalse(ResearchUnlocks.isUnlocked(owner, DisplayContent.HOLO_GRAPHS),
                            "a new team has the graphs");
                    DisplayMenu menu = DisplayMenu.forDevice(1, owner.getInventory(), panel);
                    helper.assertTrue(menu.clickMenuButton(owner, DisplayMenu.CYCLE_MODE), "mode click");
                    helper.assertValueEqual(panel.settings().mode(), DisplayMode.BIG, "mode without research");
                    panel.applySettings(panel.settings().withMode(DisplayMode.VALUE));
                    menu.clickMenuButton(owner, source(DisplaySourceKind.POWER_IN));
                    menu.clickMenuButton(owner, DisplayMenu.CYCLE_WINDOW);
                    menu.clickMenuButton(owner, DisplayMenu.CYCLE_ACCENT);
                    DisplaySettings expected = DisplaySettings.DEFAULT.withSource(DisplaySourceKind.POWER_IN)
                            .withWindow(120).withAccent(1);
                    helper.assertValueEqual(panel.settings(), expected, "settings after the buttons");
                    helper.assertValueEqual(second(helper).settings(), expected, "the wall's anchor's settings");
                    menu.setCarried(new ItemStack(Items.OAK_LOG));
                    menu.clicked(0, 0, ClickType.PICKUP, owner);
                    menu.setCarried(ItemStack.EMPTY);
                    helper.assertTrue(panel.settings().item().isPresent(), "no item from the ghost slot");
                    helper.assertValueEqual(panel.settings().tag(),
                            Optional.of(ConditionMenu.tags(Items.OAK_LOG).get(0)), "first tag");
                    menu.clickMenuButton(owner, DisplayMenu.NEXT_TAG);
                    helper.assertValueEqual(panel.settings().tag(),
                            Optional.of(ConditionMenu.tags(Items.OAK_LOG).get(1)), "next tag");
                    menu.broadcastChanges();
                    helper.assertTrue(menu.graphsLocked(), "the menu shows the graphs as locked");
                    helper.assertTrue(menu.countedItem().is(Items.OAK_LOG), "the ghost slot shows the item");
                    ServerPlayer stranger = NetworkGameTests.player(helper.getLevel(), "display_stranger");
                    DisplaySettings before = panel.settings();
                    helper.assertFalse(DisplayMenu.forDevice(2, stranger.getInventory(), panel)
                            .clickMenuButton(stranger, source(DisplaySourceKind.ITEM_COUNT)), "a stranger's click");
                    helper.assertValueEqual(panel.settings(), before, "settings after a stranger's click");
                }).thenSucceed();
    }

    /**
     * The styled faces: the mode button reaches each of them while the graphs are locked and wraps to the value, the
     * light button steps through its thresholds, and a typed target is parsed and saved.
     */
    private static void styles(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "display_owner");
        DisplayPanelBlockEntity panel = wall(helper, owner);
        DisplayMenu menu = DisplayMenu.forDevice(7, owner.getInventory(), panel);
        owner.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 1, 1))));
        owner.containerMenu = menu;
        DisplayMode[] order = {DisplayMode.BIG, DisplayMode.PROGRESS, DisplayMode.LIGHT, DisplayMode.GAUGE,
                DisplayMode.RING, DisplayMode.SPARK, DisplayMode.ETA, DisplayMode.TICKER, DisplayMode.VALUE};
        for (DisplayMode expected : order) {
            menu.clickMenuButton(owner, DisplayMenu.CYCLE_MODE);
            helper.assertValueEqual(panel.settings().mode(), expected, "mode in the cycle");
        }
        menu.clickMenuButton(owner, DisplayMenu.CYCLE_LIGHT);
        helper.assertValueEqual(panel.settings().style().warn(), 90, "light warn after one click");
        menu.broadcastChanges();
        helper.assertValueEqual(menu.lightWarn(), 90, "synced warn");
        helper.assertValueEqual(menu.lightBad(), 98, "synced bad");
        helper.assertFalse(menu.lightLowBad(), "synced direction");
        menu.clickMenuButton(owner, DisplayMenu.CYCLE_LIGHT);
        helper.assertTrue(panel.settings().style().lowBad(), "low-is-bad after two clicks");
        helper.assertTrue(menu.lightLowBad(), "synced low-is-bad");
        helper.assertValueEqual(DisplayTargetSave.apply(owner, 7, "2k"), DisplayTextSave.Result.SAVED, "a target");
        helper.assertValueEqual(panel.settings().style().target(), 2000L, "saved target");
        helper.assertTrue(panel.settings().style().lowBad(), "a target keeps the thresholds");
        helper.startSequence().thenIdle(1).thenExecute(() -> {
            helper.assertValueEqual(DisplayTargetSave.apply(owner, 7, "lots"), DisplayTextSave.Result.INVALID,
                    "bad text");
            helper.assertValueEqual(panel.settings().style().target(), 2000L, "target after a refused save");
        }).thenSucceed();
    }

    /**
     * The settings dropdowns send the picked index, not "next": each "set" button puts exactly that mode, window,
     * colour or interval on the whole wall; an index out of range and a stranger change nothing.
     */
    private static void setValues(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "display_owner");
        DisplayPanelBlockEntity panel = wall(helper, owner);
        DisplayMenu menu = DisplayMenu.forDevice(1, owner.getInventory(), panel);
        helper.startSequence().thenWaitUntil(
                () -> helper.assertValueEqual(panel.anchor(), second(helper).getBlockPos(), "the wall's anchor"))
                .thenExecute(() -> {
                    panel.applySettings(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.POWER_STORED));
                    List<DisplayMode> modes = DisplayControls.modes(DisplaySourceKind.POWER_STORED);
                    int last = modes.size() - 1;
                    helper.assertTrue(last > 0, "a source with styles");
                    // Picking the last style, then the first, lands on exactly those, not on the next one.
                    helper.assertTrue(menu.clickMenuButton(owner, DisplayMenu.SET_MODE_BASE + last), "last style");
                    helper.assertValueEqual(panel.settings().mode(), modes.get(last), "picked style");
                    helper.assertTrue(menu.clickMenuButton(owner, DisplayMenu.SET_MODE_BASE), "first style");
                    helper.assertValueEqual(panel.settings().mode(), modes.get(0), "first style set");
                    helper.assertTrue(menu.clickMenuButton(owner, DisplayMenu.SET_WINDOW_BASE + 2), "window");
                    helper.assertValueEqual(panel.settings().windowSeconds(), DisplaySettings.WINDOWS.getInt(2),
                            "picked window");
                    helper.assertTrue(menu.clickMenuButton(owner, DisplayMenu.SET_ACCENT_BASE + 3), "colour");
                    helper.assertValueEqual(panel.settings().accent(), 3, "picked colour");
                    helper.assertValueEqual(second(helper).settings(), panel.settings(), "the wall follows");
                    panel.applySettings(panel.settings().withSource(DisplaySourceKind.HISTORY));
                    helper.assertTrue(menu.clickMenuButton(owner, DisplayMenu.SET_INTERVAL_BASE), "interval");
                    helper.assertValueEqual(panel.settings().chart().intervalTicks(), ChartSettings.INTERVALS.getInt(0),
                            "picked interval");
                    helper.assertTrue(menu.clickMenuButton(owner, DisplayMenu.SET_WINDOW_BASE + 2), "chart window");
                    helper.assertValueEqual(panel.settings().chart().windowHours(), ChartSettings.WINDOWS.getInt(2),
                            "picked chart window");
                    DisplaySettings before = panel.settings();
                    helper.assertFalse(
                            menu.clickMenuButton(owner, DisplayMenu.SET_ACCENT_BASE + DisplaySettings.ACCENTS.size()),
                            "colour past the last");
                    helper.assertFalse(menu.clickMenuButton(owner, DisplayMenu.SET_MODE_BASE + 31), "style past range");
                    ServerPlayer stranger = NetworkGameTests.player(helper.getLevel(), "display_stranger");
                    helper.assertFalse(DisplayMenu.forDevice(2, stranger.getInventory(), panel)
                            .clickMenuButton(stranger, DisplayMenu.SET_ACCENT_BASE), "a stranger's colour");
                    helper.assertValueEqual(panel.settings(), before, "settings after the refused clicks");
                }).thenSucceed();
    }

    /**
     * Every preset sets its source, style and window on the whole wall and leaves the item, colour and text alone; a
     * stranger and an index past the last preset change nothing.
     */
    private static void presets(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "display_owner");
        DisplayPanelBlockEntity panel = wall(helper, owner);
        DisplayMenu menu = DisplayMenu.forDevice(1, owner.getInventory(), panel);
        helper.startSequence().thenWaitUntil(
                () -> helper.assertValueEqual(panel.anchor(), second(helper).getBlockPos(), "the wall's anchor"))
                .thenExecute(() -> presetsRun(helper, owner, panel, menu)).thenSucceed();
    }

    private static void presetsRun(GameTestHelper helper, ServerPlayer owner, DisplayPanelBlockEntity panel,
            DisplayMenu menu) {
        panel.applySettings(DisplaySettings.DEFAULT.withAccent(2).withText("hello")
                .withItem(StorageKeys.of(ItemKey.of(new ItemStack(Items.IRON_INGOT)))));
        DisplayPreset[] all = DisplayPreset.values();
        helper.assertValueEqual(all.length, 10, "the grid has ten presets");
        for (int i = 0; i < all.length; i++) {
            DisplayPreset preset = all[i];
            helper.assertTrue(menu.clickMenuButton(owner, DisplayMenu.PRESET_BASE + i), "preset " + preset);
            DisplaySettings now = panel.settings();
            helper.assertValueEqual(now.source(), preset.source(), "source of " + preset);
            helper.assertValueEqual(now.mode(), preset.mode(), "mode of " + preset);
            helper.assertValueEqual(now.windowSeconds(), preset.windowSeconds(), "window of " + preset);
            helper.assertValueEqual(now.accent(), 2, "accent kept by " + preset);
            helper.assertValueEqual(now.text(), "hello", "text kept by " + preset);
            helper.assertTrue(now.item().isPresent(), "item kept by " + preset);
            helper.assertValueEqual(second(helper).settings(), now, "the wall follows " + preset);
            helper.assertTrue(now.mode().drawnFor(now.source()) || now.mode() == DisplayMode.VALUE,
                    "preset style is drawn for its source: " + preset);
        }
        DisplaySettings before = panel.settings();
        helper.assertFalse(menu.clickMenuButton(owner, DisplayMenu.PRESET_BASE + all.length), "past the last preset");
        ServerPlayer stranger = NetworkGameTests.player(helper.getLevel(), "display_stranger");
        helper.assertFalse(DisplayMenu.forDevice(2, stranger.getInventory(), panel).clickMenuButton(stranger,
                DisplayMenu.PRESET_BASE), "a stranger's preset");
        helper.assertValueEqual(panel.settings(), before, "settings after the refused clicks");
    }

    /**
     * The source picker's buttons set one source each, keep the style when the new source draws it and otherwise fall
     * back to the source's first; ids that are no source and the history chart without research are refused.
     */
    private static void picker(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "display_owner");
        DisplayPanelBlockEntity panel = wall(helper, owner);
        DisplayMenu menu = DisplayMenu.forDevice(1, owner.getInventory(), panel);
        for (DisplaySourceKind kind : DisplaySourceKind.values()) {
            DisplaySettings before = panel.settings();
            boolean accepted = menu.clickMenuButton(owner, source(kind));
            if (kind == DisplaySourceKind.HISTORY) {
                helper.assertFalse(accepted, "the history chart without research");
                helper.assertValueEqual(panel.settings(), before, "settings after the refused chart");
                continue;
            }
            helper.assertTrue(accepted, "source " + kind);
            helper.assertValueEqual(panel.settings().source(), kind, "picked source");
            helper.assertTrue(DisplayControls.modes(kind).contains(panel.settings().mode()),
                    "mode " + panel.settings().mode() + " applies to " + kind);
        }
        panel.applySettings(
                DisplaySettings.DEFAULT.withSource(DisplaySourceKind.TOP_ITEMS).withMode(DisplayMode.TABLE));
        menu.clickMenuButton(owner, source(DisplaySourceKind.STORAGE_KINDS));
        helper.assertValueEqual(panel.settings().mode(), DisplayMode.VALUE, "a style the new source lacks resets");
        panel.applySettings(DisplaySettings.DEFAULT.withMode(DisplayMode.RING));
        menu.clickMenuButton(owner, source(DisplaySourceKind.BYTES_USED));
        helper.assertValueEqual(panel.settings().mode(), DisplayMode.RING, "a style both sources draw is kept");
        DisplaySettings before = panel.settings();
        helper.assertFalse(menu.clickMenuButton(owner, DisplayMenu.SOURCE_BASE + 31), "an id that is no source");
        helper.assertFalse(menu.clickMenuButton(owner, DisplayMenu.SOURCE_BASE + 24), "the id after the last source");
        helper.assertValueEqual(panel.settings(), before, "settings after the refused ids");
        helper.succeed();
    }

    private static void graphs(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "display_owner");
        DisplayPanelBlockEntity panel = wall(helper, owner);
        DisplayMenu menu = DisplayMenu.forDevice(1, owner.getInventory(), panel);
        menu.clickMenuButton(owner, DisplayMenu.CYCLE_MODE);
        helper.assertValueEqual(panel.settings().mode(), DisplayMode.LINE, "first graph mode");
        menu.clickMenuButton(owner, DisplayMenu.CYCLE_MODE);
        helper.assertValueEqual(panel.settings().mode(), DisplayMode.BAR, "second graph mode");
        menu.clickMenuButton(owner, DisplayMenu.CYCLE_MODE);
        helper.assertValueEqual(panel.settings().mode(), DisplayMode.BIG, "first styled mode");
        menu.broadcastChanges();
        helper.assertFalse(menu.graphsLocked(), "graphs locked with research off");
        helper.assertTrue(menu.clickMenuButton(owner, source(DisplaySourceKind.HISTORY)),
                "the chart with research off");
        helper.succeed();
    }
}
