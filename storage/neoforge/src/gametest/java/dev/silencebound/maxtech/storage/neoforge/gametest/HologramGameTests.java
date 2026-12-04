package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.client.hologram.HologramChart;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuMenu;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayUpdate;
import dev.silencebound.maxtech.storage.display.DisplayView;
import dev.silencebound.maxtech.storage.display.top.TopItems;
import dev.silencebound.maxtech.storage.hologram.HologramProjectorBlock;
import dev.silencebound.maxtech.storage.hologram.HologramProjectorBlockEntity;
import dev.silencebound.maxtech.storage.hologram.ProjectionStyle;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.hologram.ProjectorClicks;
import dev.silencebound.maxtech.storage.hologram.ProjectorContent;
import dev.silencebound.maxtech.storage.hologram.ProjectorMenu;
import dev.silencebound.maxtech.storage.hologram.ProjectorSettings;
import dev.silencebound.maxtech.storage.hologram.client.ProjectionData;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.research.StorageResearch;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.jspecify.annotations.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Hologram projectors' server side: a lit projector draws network energy and goes dark when the network runs dry;
 * projection needs the Holographic Displays research; neighbours merge into one group whose lead projects; the
 * projection screen takes only steps within the group's size and only from players who may configure it; settings
 * survive a save and a saved size larger than the group is cut down; a broken projector drops its settings, and placing
 * them on a smaller projector fits them to its size. Rendering is not tested here.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class HologramGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final BlockPos CORE = new BlockPos(5, 1, 5);
    private static final String ENERGY = "holo_projector_draws_energy";
    private static final String RESEARCH = "holo_projector_needs_research";
    private static final String MERGE = "holo_projectors_merge";
    private static final String MENU = "holo_projector_menu_validates";
    private static final String SAVE = "holo_projector_settings_save";
    private static final String DATA = "holo_projection_data";
    private static final String CLICK = "holo_click_needs_access";
    private static final String CLICK_RULES = "holo_click_rules";
    private static final String FAR_CPU = "holo_click_opens_far_cpu";
    private static final String FIRST = "holo_projector_pays_first_interval";
    private static final String DROP = "holo_projector_drop_keeps_settings";
    private static final String FIT = "holo_projector_drop_fits_tier";

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(ENERGY, HologramGameTests::energy);
        register(RESEARCH, HologramGameTests::research);
        register(MERGE, HologramGameTests::merge);
        register(MENU, HologramGameTests::menu);
        register(SAVE, HologramGameTests::save);
        register(DATA, HologramGameTests::data);
        register(CLICK, HologramGameTests::click);
        register(CLICK_RULES, HologramGameTests::clickRules);
        register(FAR_CPU, HologramGameTests::farCpu);
        register(FIRST, HologramGameTests::firstInterval);
        register(DROP, HologramGameTests::drop);
        register(FIT, HologramGameTests::fit);
    }

    private HologramGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> plain = event.registerEnvironment(MaxtechStorage.id("holograms"),
                StorageTestEnvironment.plain());
        StorageTests.test(event, plain, ENERGY, STRUCTURE, 300);
        StorageTests.test(event, plain, RESEARCH, STRUCTURE, 300);
        StorageTests.test(event, plain, MERGE, STRUCTURE, 100);
        StorageTests.test(event, plain, MENU, STRUCTURE, 100);
        StorageTests.test(event, plain, SAVE, STRUCTURE, 100);
        StorageTests.test(event, plain, DATA, STRUCTURE, 20);
        StorageTests.test(event, plain, CLICK, STRUCTURE, 300);
        StorageTests.test(event, plain, CLICK_RULES, STRUCTURE, 300);
        StorageTests.test(event, plain, FAR_CPU, STRUCTURE, 300);
        StorageTests.test(event, plain, FIRST, STRUCTURE, 200);
        StorageTests.test(event, plain, DROP, STRUCTURE, 100);
        StorageTests.test(event, plain, FIT, STRUCTURE, 100);
    }

    static HologramProjectorBlockEntity projector(GameTestHelper helper, BlockPos pos, Block block, Direction facing) {
        helper.setBlock(pos, block.defaultBlockState().setValue(HologramProjectorBlock.FACING, facing));
        return GameTestHelpers.getBlockEntity(helper, pos, HologramProjectorBlockEntity.class);
    }

    private static HologramProjectorBlockEntity at(GameTestHelper helper, BlockPos pos) {
        return GameTestHelpers.getBlockEntity(helper, pos, HologramProjectorBlockEntity.class);
    }

    /**
     * A projector next to a powered controller lights and pays its draw from the network's buffer each second; with the
     * buffer emptied it goes dark.
     */
    private static void energy(GameTestHelper helper) {
        helper.setBlock(CORE, ControllerContent.CONTROLLER.get());
        BlockPos pos = CORE.east();
        HologramProjectorBlockEntity projector = projector(helper, pos, ProjectorContent.BASIC.get(), Direction.NORTH);
        long[] start = new long[2];
        helper.startSequence().thenExecute(() -> NetworkGameTests.power(helper, CORE, 100_000))
                .thenWaitUntil(() -> helper.assertTrue(projector.lit(), "lit on a powered network")).thenExecute(() -> {
                    helper.assertTrue(projector.worker().isStarted(), "a lit panel's screen runs");
                    start[0] = projector.drained();
                    start[1] = NetworkGameTests.controllerEntity(helper, CORE).buffer().stored();
                }).thenIdle(45).thenExecute(() -> {
                    long rate = projector.drawPerSecond();
                    helper.assertTrue(rate > 0, "draw configured");
                    long drained = projector.drained() - start[0];
                    helper.assertTrue(drained >= rate && drained <= 3 * rate,
                            "drew " + drained + " MU in 45 ticks at " + rate + " MU/s");
                    long taken = start[1] - NetworkGameTests.controllerEntity(helper, CORE).buffer().stored();
                    helper.assertTrue(taken >= drained, "taken " + taken + " MU from the network's buffer");
                    helper.assertValueEqual(rate, ProjectorSettings.DEFAULT.area() * 4L + 10L,
                            "the default draw of one 2 x 1 panel");
                    NetworkGameTests.controllerEntity(helper, CORE).buffer().load(0);
                }).thenWaitUntil(() -> helper.assertFalse(projector.lit(), "dark once the network cannot pay"))
                .thenExecute(() -> helper.assertFalse(projector.worker().isStarted(), "a dark panel's screen stops"))
                .thenSucceed();
    }

    /** An owner without Holographic Displays gets no panel, however much power; the research lights it. */
    private static void research(GameTestHelper helper) {
        helper.setBlock(CORE, ControllerContent.CONTROLLER.get());
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(),
                "holo_owner_" + helper.getLevel().getRandom().nextInt(100_000));
        HologramProjectorBlockEntity projector = projector(helper, CORE.east(), ProjectorContent.BASIC.get(),
                Direction.NORTH);
        projector.setOwner(OwnerRecord.of(owner));
        helper.startSequence().thenExecute(() -> NetworkGameTests.power(helper, CORE, 100_000)).thenIdle(45)
                .thenExecute(() -> {
                    helper.assertFalse(projector.lit(), "dark without the research");
                    helper.assertValueEqual(projector.drained(), 0L, "nothing drawn while dark for research");
                    helper.assertFalse(projector.worker().isStarted(), "no screen work while unresearched");
                    helper.assertValueEqual(
                            Research.grant(StorageResearch.team(owner), MaxtechStorage.id("holo_displays")),
                            Research.Result.DONE, "research granted");
                }).thenWaitUntil(() -> helper.assertTrue(projector.lit(), "lit once researched"))
                .thenExecute(() -> helper.assertTrue(projector.worker().isStarted(), "the screen runs once lit"))
                .thenSucceed();
    }

    /**
     * Three projectors in a row and one on top of the row's left end form one group led by the bottom-left one as the
     * viewer sees it; the content set on any member reaches all; a projector set to stand alone splits off.
     */
    private static void merge(GameTestHelper helper) {
        // Facing north, the viewer's left is east: the lead is the east end.
        BlockPos lead = new BlockPos(4, 1, 2);
        BlockPos middle = lead.west();
        BlockPos end = middle.west();
        projector(helper, lead, ProjectorContent.BASIC.get(), Direction.NORTH);
        projector(helper, middle, ProjectorContent.ADVANCED.get(), Direction.NORTH);
        projector(helper, end, ProjectorContent.BASIC.get(), Direction.NORTH);
        projector(helper, lead.above(), ProjectorContent.BASIC.get(), Direction.NORTH);
        helper.startSequence().thenWaitUntil(
                () -> helper.assertValueEqual(at(helper, end).lead(), helper.absolutePos(lead), "the west end's lead"))
                .thenExecute(() -> {
                    HologramProjectorBlockEntity first = at(helper, lead);
                    helper.assertTrue(first.isLead(), "the east end leads");
                    // The top projector only fits a 1-high rectangle into a 3-wide row: it leads its own group.
                    helper.assertValueEqual(first.groupColumns(), 3, "three projectors wide");
                    helper.assertValueEqual(first.capWidth(), 3 + 8 + 3, "the row projects their sizes together");
                    helper.assertValueEqual(first.capHeight(), 3, "one row high");
                    at(helper, end).applySettings(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.BYTES_USED));
                    helper.assertValueEqual(first.settings().source(), DisplaySourceKind.BYTES_USED,
                            "the lead shows what a member was set to");
                    first.setProjector(first.projector().with(ProjectorSettings.Field.WIDTH, 12));
                    helper.assertValueEqual(first.projector().width(), 12, "the merged panel is wider than one");
                    at(helper, middle).setProjector(at(helper, middle).projector().withStandalone(true));
                }).thenWaitUntil(() -> helper.assertTrue(at(helper, end).isLead(), "the west end splits off"))
                .thenExecute(() -> {
                    HologramProjectorBlockEntity first = at(helper, lead);
                    helper.assertTrue(first.groupColumns() == 1 && at(helper, middle).isLead(), "three groups");
                    helper.assertValueEqual(first.projector().width(), 3, "the lone basic one's panel shrank to 3");
                }).thenSucceed();
    }

    /**
     * The projection screen's buttons: a step past the group's size stays at it, an unknown id and a stranger's click
     * change nothing, the switches toggle and the colour cycles the display accent.
     */
    private static void menu(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "holo_menu_owner");
        HologramProjectorBlockEntity projector = projector(helper, new BlockPos(2, 1, 2), ProjectorContent.BASIC.get(),
                Direction.SOUTH);
        projector.setOwner(OwnerRecord.of(owner));
        helper.startSequence().thenExecute(() -> {
            ProjectorMenu menu = ProjectorMenu.forProjector(1, projector);
            int up = ProjectorMenu.stepId(ProjectorSettings.Field.WIDTH, true, true);
            for (int i = 0; i < 5; i++) {
                helper.assertTrue(menu.clickMenuButton(owner, up), "step click");
            }
            helper.assertValueEqual(projector.projector().width(), 3, "a basic projector stops at 3 wide");
            helper.assertTrue(
                    menu.clickMenuButton(owner, ProjectorMenu.stepId(ProjectorSettings.Field.YAW, false, true)),
                    "yaw click");
            helper.assertValueEqual(projector.projector().yaw(), -15, "a large yaw step");
            ProjectorSettings before = projector.projector();
            helper.assertFalse(menu.clickMenuButton(owner, 99), "an unknown id");
            helper.assertFalse(menu.clickMenuButton(owner, 9999), "an id past the ranges");
            helper.assertFalse(menu.clickMenuButton(owner, -1), "a negative id");
            ServerPlayer stranger = NetworkGameTests.player(helper.getLevel(), "holo_menu_stranger");
            helper.assertFalse(ProjectorMenu.forProjector(2, projector).clickMenuButton(stranger, up),
                    "a stranger's click");
            helper.assertValueEqual(projector.projector(), before, "nothing changed by refused clicks");
            menu.clickMenuButton(owner, ProjectorMenu.TOGGLE_FACE);
            menu.clickMenuButton(owner, ProjectorMenu.TOGGLE_SCANLINES);
            menu.clickMenuButton(owner, ProjectorMenu.CYCLE_COLOUR);
            menu.clickMenuButton(owner, ProjectorMenu.CYCLE_STYLE);
            helper.assertValueEqual(projector.projector().style(), ProjectionStyle.ITEM, "the next style");
            helper.assertTrue(projector.projector().facePlayer(), "faces the player");
            helper.assertFalse(projector.projector().scanlines(), "scanlines off");
            helper.assertValueEqual(projector.settings().accent(), 1, "the next colour");
            menu.broadcastChanges();
            helper.assertTrue(menu.facePlayer() && !menu.scanlines(), "the menu shows the switches");
        }).thenSucceed();
    }

    /** Settings survive a save; a saved size larger than the projector projects is cut down on load. */
    private static void save(GameTestHelper helper) {
        HologramProjectorBlockEntity projector = projector(helper, new BlockPos(2, 1, 2), ProjectorContent.BASIC.get(),
                Direction.EAST);
        helper.startSequence().thenExecute(() -> {
            ProjectorSettings set = new ProjectorSettings(3, 2, -15, 20, 5, 30, -10, true, false, false,
                    ProjectionStyle.ITEM, 12, AccessLevel.CRAFT);
            projector.setProjector(set);
            projector.applySettings(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.POWER_IN).withAccent(2));
            CompoundTag saved = projector.saveWithoutMetadata(helper.getLevel().registryAccess());
            HologramProjectorBlockEntity copy = new HologramProjectorBlockEntity(projector.getBlockPos(),
                    projector.getBlockState());
            copy.loadWithComponents(saved, helper.getLevel().registryAccess());
            helper.assertValueEqual(copy.projector(), set, "placement after a reload");
            helper.assertValueEqual(copy.settings(), projector.settings(), "content after a reload");
            CompoundTag forged = saved.copy();
            CompoundTag placement = forged.getCompound("projector");
            placement.putInt("width", 64);
            placement.putInt("height", 40);
            forged.putInt("cap_width", 999);
            forged.putInt("columns", 99);
            HologramProjectorBlockEntity cut = new HologramProjectorBlockEntity(projector.getBlockPos(),
                    projector.getBlockState());
            cut.loadWithComponents(forged, helper.getLevel().registryAccess());
            helper.assertTrue(cut.projector().width() <= ProjectorSettings.MAX_SIZE, "width within the absolute cap");
            helper.assertValueEqual(cut.projector().height(), 3, "height cut to the saved group's height");
            helper.assertValueEqual(cut.groupColumns(), 8, "columns cut to a group's largest side");
        }).thenSucceed();
    }

    /**
     * What the spinning render and the chart show: the top items' first item and count, and their counts against the
     * largest; the counted item wins over the top list.
     */
    private static void data(GameTestHelper helper) {
        DisplayView view = new DisplayView();
        view.update(DisplayUpdate.ONLINE, 7, 0);
        view.top(new TopItems(List.of(new TopItems.Entry(Items.DIAMOND, 40, 0),
                new TopItems.Entry(Items.IRON_INGOT, 10, 0), new TopItems.Entry(Items.GOLD_INGOT, 20, 0))));
        DisplaySettings top = DisplaySettings.DEFAULT;
        helper.assertValueEqual(ProjectionData.item(top, view), Items.DIAMOND, "the top item spins");
        helper.assertValueEqual(ProjectionData.itemValue(top, view), 40L, "with its count");
        HologramChart chart = new HologramChart();
        ProjectionData.chart(view, chart);
        helper.assertValueEqual(chart.count(), 3, "a column per top item");
        helper.assertValueEqual(chart.target(0), 1F, "the largest is full");
        helper.assertValueEqual(chart.target(1), 0.25F, "a quarter of it");
        DisplaySettings counted = DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ITEM_COUNT)
                .withItem(StorageKeys.of(ItemKey.of(Items.OAK_LOG)));
        helper.assertValueEqual(ProjectionData.item(counted, view), Items.OAK_LOG, "the counted item");
        helper.assertValueEqual(ProjectionData.itemValue(counted, view), 7L, "with the value of the screen");
        DisplayView empty = new DisplayView();
        helper.assertTrue(ProjectionData.item(top, empty) == null, "nothing spins on an empty screen");
        ProjectionData.chart(empty, chart);
        helper.assertValueEqual(chart.count(), 0, "no columns on an empty screen");
        // Without top items the chart shows the newest points of the value's window against the maximum.
        DisplayView window = new DisplayView();
        for (int t = 0; t < 15; t++) {
            window.update(DisplayUpdate.ONLINE, (t + 1) * 10L, 200);
            window.sample(t, 1);
        }
        ProjectionData.chart(window, chart);
        helper.assertValueEqual(chart.count(), 12, "the newest 12 points");
        helper.assertValueEqual(chart.target(11), 0.75F, "the newest point, 150 of 200");
        helper.assertValueEqual(chart.target(0), 0.2F, "the oldest shown point, 40 of 200");
        helper.succeed();
    }

    /**
     * A click on a lit item-count panel would open a terminal for the network's owner (GameTest players cannot open
     * screens, so the click is only checked), is refused for a stranger, misses when the player looks away, and a
     * crafting panel without CPUs does nothing. The server finds the spot from the player's own eye and look.
     */
    private static void click(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = NetworkGameTests.player(level, "holo_click_owner_" + level.getRandom().nextInt(100_000));
        ServerPlayer stranger = NetworkGameTests.player(level,
                "holo_click_stranger_" + level.getRandom().nextInt(100_000));
        helper.setBlock(CORE, ControllerContent.CONTROLLER.get());
        BlockState controller = helper.getBlockState(CORE);
        controller.getBlock().setPlacedBy(level, helper.absolutePos(CORE), controller, owner,
                new ItemStack(ControllerContent.CONTROLLER.item().get()));
        HologramProjectorBlockEntity projector = projector(helper, CORE.east(), ProjectorContent.BASIC.get(),
                Direction.SOUTH);
        projector.setOwner(OwnerRecord.of(owner));
        Research.grant(StorageResearch.team(owner), MaxtechStorage.id("holo_displays"));
        projector.applySettings(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ITEM_COUNT)
                .withItem(StorageKeys.of(ItemKey.of(Items.COBBLESTONE))));
        BlockPos pos = helper.absolutePos(CORE.east());
        helper.startSequence().thenExecute(() -> NetworkGameTests.power(helper, CORE, 100_000))
                .thenWaitUntil(() -> helper.assertTrue(projector.lit(), "lit")).thenExecute(() -> {
                    // The default 2 x 1 panel hangs half a block above the projector, facing south: look at it.
                    lookAt(owner, pos);
                    helper.assertValueEqual(ProjectorClicks.check(owner, pos), ProjectorClicks.Result.TERMINAL,
                            "the owner opens a terminal");
                    lookAt(stranger, pos);
                    helper.assertValueEqual(ProjectorClicks.check(stranger, pos), ProjectorClicks.Result.DENIED,
                            "a stranger is refused");
                }).thenIdle(5).thenExecute(() -> {
                    owner.setYRot(0);
                    owner.setYHeadRot(0);
                    helper.assertValueEqual(ProjectorClicks.check(owner, pos), ProjectorClicks.Result.MISSED,
                            "looking away misses");
                    projector.applySettings(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.CRAFTING_CPUS));
                }).thenIdle(5).thenExecute(() -> {
                    lookAt(owner, pos);
                    helper.assertValueEqual(ProjectorClicks.check(owner, pos), ProjectorClicks.Result.NOTHING,
                            "a crafting panel on a network without CPUs");
                }).thenSucceed();
    }

    /**
     * The checks on a click: a click on the CPU list's first row picks that CPU and one below the list does nothing; a
     * second click within the rate limit does nothing; a position without a projector, a player too far away and a
     * panel behind a block all miss; a list panel takes row clicks, but not as a spinning item.
     */
    private static void clickRules(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = NetworkGameTests.player(level, "holo_click_rules");
        helper.setBlock(CORE, ControllerContent.CONTROLLER.get());
        helper.setBlock(CORE.west(), CpuContent.CORE_1.get());
        HologramProjectorBlockEntity projector = projector(helper, CORE.east(), ProjectorContent.BASIC.get(),
                Direction.SOUTH);
        projector.applySettings(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.CRAFTING_CPUS));
        BlockPos pos = helper.absolutePos(CORE.east());
        BlockPos wall = CORE.east().south(2).above(1);
        // Just below the top of rows 0 and 1 of the default 2 x 1 panel.
        double row0 = ScreenRows.rowTop(2, 1, 0, 0) - 0.02;
        double row1 = ScreenRows.rowTop(2, 1, 0, 1) - 0.02;
        helper.startSequence().thenExecute(() -> NetworkGameTests.power(helper, CORE, 100_000)).thenWaitUntil(() -> {
            helper.assertTrue(projector.lit(), "lit");
            helper.assertTrue(
                    GameTestHelpers.getBlockEntity(helper, CORE.west(), CpuCoreBlockEntity.class).network() != null,
                    "the CPU joined");
        }).thenExecute(() -> {
            lookAt(player, pos, row0, 3.0);
            helper.assertValueEqual(ProjectorClicks.check(player, pos), ProjectorClicks.Result.CPU,
                    "the first row opens the CPU");
            helper.assertValueEqual(ProjectorClicks.check(player, pos), ProjectorClicks.Result.NOTHING,
                    "a second click within the rate limit");
        }).thenIdle(5).thenExecute(() -> {
            lookAt(player, pos, row1, 3.0);
            helper.assertValueEqual(ProjectorClicks.check(player, pos), ProjectorClicks.Result.NOTHING,
                    "a click below the one CPU's row");
        }).thenIdle(5).thenExecute(() -> {
            lookAt(player, pos, row0, 3.0);
            helper.assertValueEqual(ProjectorClicks.check(player, pos.below()), ProjectorClicks.Result.MISSED,
                    "a position without a projector");
        }).thenIdle(5).thenExecute(() -> {
            lookAt(player, pos, row0, 12.0);
            helper.assertValueEqual(ProjectorClicks.check(player, pos), ProjectorClicks.Result.MISSED, "too far away");
            helper.setBlock(wall, Blocks.STONE);
        }).thenIdle(5).thenExecute(() -> {
            lookAt(player, pos, 0.4, 3.0);
            helper.assertValueEqual(ProjectorClicks.check(player, pos), ProjectorClicks.Result.MISSED,
                    "a panel behind a block");
            helper.setBlock(wall, Blocks.AIR);
            projector.applySettings(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ALARMS));
        }).thenIdle(5).thenExecute(() -> {
            lookAt(player, pos, row0, 3.0);
            helper.assertValueEqual(ProjectorClicks.check(player, pos), ProjectorClicks.Result.ROW,
                    "a list panel takes the row click");
            projector.setProjector(projector.projector().withStyle(ProjectionStyle.ITEM));
        }).thenIdle(5).thenExecute(() -> {
            helper.assertValueEqual(ProjectorClicks.check(player, pos), ProjectorClicks.Result.NOTHING,
                    "a spinning item takes no row clicks");
        }).thenSucceed();
    }

    /**
     * A connected player whose menus open on the server only: the mock connection cannot carry NeoForge's open screen
     * payload.
     */
    private static final class MenuPlayer extends ServerPlayer {
        private MenuPlayer(ServerLevel level, String name) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), name),
                    ClientInformation.createDefault());
        }

        static MenuPlayer of(ServerLevel level, String name) {
            MenuPlayer player = new MenuPlayer(level, name);
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            GameTestHelpers.allowModPayloads(connection);
            player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player,
                    CommonListenerCookie.createInitial(player.getGameProfile(), false));
            return player;
        }

        @Override
        public OptionalInt openMenu(@Nullable MenuProvider provider,
                @Nullable Consumer<RegistryFriendlyByteBuf> extraData) {
            AbstractContainerMenu menu = provider == null ? null : provider.createMenu(1, getInventory(), this);
            if (menu == null) {
                return OptionalInt.empty();
            }
            containerMenu = menu;
            return OptionalInt.of(1);
        }
    }

    /**
     * A click opens the CPU view of a core 16 blocks away on the network: the view stays open while the player is near
     * the projector, not the core.
     */
    private static void farCpu(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MenuPlayer player = MenuPlayer.of(level, "holo_far_cpu");
        helper.setBlock(CORE, ControllerContent.CONTROLLER.get());
        for (int dz = 1; dz <= 15; dz++) {
            ConduitBlock.placeConduit(level, helper.absolutePos(CORE.south(dz)),
                    CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        }
        BlockPos corePos = CORE.south(16);
        helper.setBlock(corePos, CpuContent.CORE_1.get());
        HologramProjectorBlockEntity projector = projector(helper, CORE.east(), ProjectorContent.BASIC.get(),
                Direction.SOUTH);
        projector.applySettings(DisplaySettings.DEFAULT.withSource(DisplaySourceKind.CRAFTING_STATUS));
        BlockPos pos = helper.absolutePos(CORE.east());
        helper.startSequence().thenExecute(() -> NetworkGameTests.power(helper, CORE, 100_000)).thenWaitUntil(() -> {
            helper.assertTrue(projector.lit(), "lit");
            helper.assertTrue(GameTestHelpers.getBlockEntity(helper, corePos, CpuCoreBlockEntity.class)
                    .network() == projector.network(), "the far CPU is on the projector's network");
        }).thenExecute(() -> {
            lookAt(player, pos);
            helper.assertValueEqual(ProjectorClicks.click(player, pos), ProjectorClicks.Result.CPU,
                    "the click opens the CPU view");
            helper.assertTrue(player.containerMenu instanceof CpuMenu, "a CPU view is open");
            helper.assertTrue(player.containerMenu.stillValid(player),
                    "the view stays open near the projector, far from the core");
            player.closeContainer();
        }).thenSucceed();
    }

    /** Puts {@code player} 2.5 blocks south of the default panel above the projector at {@code pos}, facing north. */
    static void lookAt(ServerPlayer player, BlockPos pos) {
        lookAt(player, pos, 0.5, 3.0);
    }

    /**
     * Puts {@code player} south of the projector at {@code pos}, {@code away} blocks from its middle, facing north at
     * {@code height} blocks above the bottom of a panel at the default height.
     */
    private static void lookAt(ServerPlayer player, BlockPos pos, double height, double away) {
        double eyeY = pos.getY() + 1.5 + height;
        player.setPos(pos.getX() + 0.5, eyeY - player.getEyeHeight(), pos.getZ() + 0.5 + away);
        player.setYRot(180);
        player.setYHeadRot(180);
        player.setXRot(0);
    }

    /**
     * A network holding less than the first interval's draw keeps the panel dark and pays nothing; with enough stored
     * it pays that interval in advance and lights.
     */
    private static void firstInterval(GameTestHelper helper) {
        helper.setBlock(CORE, ControllerContent.CONTROLLER.get());
        HologramProjectorBlockEntity projector = projector(helper, CORE.east(), ProjectorContent.BASIC.get(),
                Direction.NORTH);
        // A 3 x 3 panel draws more per second than the smallest operation costs, so the network counts as powered.
        projector.setProjector(
                projector.projector().with(ProjectorSettings.Field.WIDTH, 3).with(ProjectorSettings.Field.HEIGHT, 3));
        long rate = projector.drawPerSecond();
        helper.startSequence().thenExecute(() -> NetworkGameTests.power(helper, CORE, rate - 1))
                .thenExecuteFor(45, () -> helper.assertFalse(projector.lit(), "dark below one interval's draw"))
                .thenExecute(() -> {
                    NetworkState network = projector.network();
                    helper.assertTrue(network != null && network.isPowered(), "powered with " + (rate - 1) + " MU");
                    helper.assertValueEqual(projector.drained(), 0L, "nothing paid while dark");
                    NetworkGameTests.power(helper, CORE, 100_000);
                }).thenWaitUntil(() -> helper.assertTrue(projector.lit(), "lit once the network can pay"))
                .thenExecute(() -> helper.assertTrue(projector.drained() >= rate,
                        "the first interval paid in advance: " + projector.drained() + " MU at " + rate + " MU/s"))
                .thenSucceed();
    }

    /** A broken projector drops its placement and content; placed again, the new projector has both. */
    private static void drop(GameTestHelper helper) {
        BlockPos from = new BlockPos(2, 1, 2);
        BlockPos to = new BlockPos(20, 1, 20);
        HologramProjectorBlockEntity projector = projector(helper, from, ProjectorContent.BASIC.get(), Direction.EAST);
        ProjectorSettings set = new ProjectorSettings(3, 2, -15, 20, 5, 30, -10, true, false, false,
                ProjectionStyle.PANEL, 12, AccessLevel.CRAFT);
        DisplaySettings shown = DisplaySettings.DEFAULT.withSource(DisplaySourceKind.POWER_IN).withAccent(2);
        helper.startSequence().thenIdle(2).thenExecute(() -> {
            projector.setProjector(set);
            projector.applySettings(shown);
            place(helper, breakForDrop(helper, from), to);
        }).thenWaitUntil(() -> helper.assertValueEqual(at(helper, to).projector(), set, "placement after placing"))
                .thenExecute(() -> helper.assertValueEqual(at(helper, to).settings(), shown, "content after placing"))
                .thenSucceed();
    }

    /**
     * The lead of a 16-projector group projecting 59 x 11 drops those settings; placed alone as a basic projector they
     * fit its 3 x 3, as an advanced one its 8 x 8. The rest of the group re-forms within its new size.
     */
    private static void fit(GameTestHelper helper) {
        // Facing north, the viewer's left is east: the lead is the east end of the bottom row.
        BlockPos lead = new BlockPos(9, 1, 2);
        projector(helper, lead, ProjectorContent.BASIC.get(), Direction.NORTH);
        for (int dx = 0; dx < 8; dx++) {
            if (dx > 0) {
                projector(helper, lead.west(dx), ProjectorContent.ADVANCED.get(), Direction.NORTH);
            }
            projector(helper, lead.west(dx).above(), ProjectorContent.ADVANCED.get(), Direction.NORTH);
        }
        BlockPos basicAt = new BlockPos(20, 1, 20);
        BlockPos advancedAt = new BlockPos(30, 1, 20);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        at(helper, lead).groupColumns() * at(helper, lead).groupRows(), 16, "one group of 16"))
                .thenExecute(() -> {
                    HologramProjectorBlockEntity first = at(helper, lead);
                    helper.assertValueEqual(first.capWidth(), 3 + 7 * 8, "the row's width");
                    helper.assertValueEqual(first.capHeight(), 3 + 8, "the left column's height");
                    first.setProjector(first.projector().with(ProjectorSettings.Field.WIDTH, 59)
                            .with(ProjectorSettings.Field.HEIGHT, 11));
                    helper.assertValueEqual(first.projector().width(), 59, "the group's panel");
                    ItemStack dropped = breakForDrop(helper, lead);
                    ProjectorSettings carried = dropped.get(ProjectorContent.SETTINGS.get());
                    helper.assertTrue(carried != null && carried.width() == 59 && carried.height() == 11,
                            "the drop carries 59 x 11: " + carried);
                    ItemStack advanced = new ItemStack(ProjectorContent.ADVANCED.get());
                    advanced.applyComponents(dropped.getComponentsPatch());
                    place(helper, dropped, basicAt);
                    place(helper, advanced, advancedAt);
                }).thenIdle(3).thenExecute(() -> {
                    ProjectorSettings basic = at(helper, basicAt).projector();
                    helper.assertTrue(basic.width() == 3 && basic.height() == 3,
                            "a lone basic projects 3 x 3: " + basic);
                    ProjectorSettings advanced = at(helper, advancedAt).projector();
                    helper.assertTrue(advanced.width() == 8 && advanced.height() == 8,
                            "a lone advanced projects 8 x 8: " + advanced);
                    HologramProjectorBlockEntity next = at(helper, lead.west()).leadEntity();
                    helper.assertTrue(next.capWidth() < 59, "the rest re-formed without the lead");
                    helper.assertTrue(
                            next.projector().width() <= next.capWidth()
                                    && next.projector().height() <= next.capHeight(),
                            "the new lead's panel fits its group");
                }).thenSucceed();
    }

    /** What breaking the projector at {@code pos} drops (its one item), with the block then removed. */
    private static ItemStack breakForDrop(GameTestHelper helper, BlockPos pos) {
        BlockPos absolute = helper.absolutePos(pos);
        List<ItemStack> drops = Block.getDrops(helper.getBlockState(pos), helper.getLevel(), absolute, at(helper, pos),
                null, ItemStack.EMPTY);
        helper.assertValueEqual(drops.size(), 1, "one drop");
        helper.setBlock(pos, Blocks.AIR);
        return drops.getFirst();
    }

    /** Places {@code stack} at {@code pos} as a player would. */
    private static void place(GameTestHelper helper, ItemStack stack, BlockPos pos) {
        ServerPlayer placer = NetworkGameTests.player(helper.getLevel(), "holo_placer");
        BlockPos target = helper.absolutePos(pos);
        placer.setItemInHand(InteractionHand.MAIN_HAND, stack);
        helper.assertTrue(
                stack.useOn(new UseOnContext(helper.getLevel(), placer, InteractionHand.MAIN_HAND, stack,
                        new BlockHitResult(target.getCenter(), Direction.UP, target, false))).consumesAction(),
                "placing " + stack);
    }
}
