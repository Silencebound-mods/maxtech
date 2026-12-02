package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import com.mojang.authlib.GameProfile;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.crafting.request.RequestPayloads;
import dev.silencebound.maxtech.storage.network.NetworkService;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.research.StorageResearch;
import dev.silencebound.maxtech.storage.signal.SignalContent;
import dev.silencebound.maxtech.storage.signal.WirelessTerminalItem;
import dev.silencebound.maxtech.storage.signal.WirelessTerminalSource;
import dev.silencebound.maxtech.storage.terminal.TerminalAction;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.TerminalSource;
import dev.silencebound.maxtech.storage.tool.tablet.CraftingTabletContent;
import dev.silencebound.maxtech.storage.tool.tablet.CraftingTabletItem;
import dev.silencebound.maxtech.storage.tool.tablet.CraftingTabletMenu;
import dev.silencebound.maxtech.storage.tool.tablet.TabletAccess;
import dev.silencebound.maxtech.storage.tool.tablet.TabletJobs;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * The crafting jobs from wireless devices (B09 item 23): the job list over the wireless terminal and the crafting
 * tablet, and what a request costs the wireless terminal's charge. A powered controller with a wireless access mount.
 * The crafter manager these tests shared a file with went with the pattern providers.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class WirelessJobsGameTests {
    private static final String[] NAMES = {"wireless_jobs_list", "wireless_jobs_tablet", "wireless_jobs_cost"};
    private static final StoredKey<ItemKey> STICK = StorageKeys.of(ItemKey.of(Items.STICK));
    private static final BlockPos CORE = new BlockPos(5, 1, 2);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        StorageTests.function(NAMES[0], StorageTestEnvironment.clearing(WirelessJobsGameTests::wirelessJobs));
        StorageTests.function(NAMES[1], StorageTestEnvironment.clearing(WirelessJobsGameTests::tabletJobs));
        StorageTests.function(NAMES[2], StorageTestEnvironment.clearing(WirelessJobsGameTests::wirelessCost));
    }

    private WirelessJobsGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("wireless_jobs"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 200);
        }
    }

    /** A player whose team completed the Wireless research, with a connection that drops every packet. */
    private static ServerPlayer researched(GameTestHelper helper, String name) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
        ResearchState team = StorageResearch.team(player);
        Research.addPoints(team, 2000);
        for (String node : List.of("port_tier_2", "antennas", "wireless")) {
            helper.assertValueEqual(Research.spendPoints(team, MaxtechStorage.id(node)), Research.Result.DONE, node);
        }
        return player;
    }

    /** A powered controller owned by {@code owner} with a wireless access mount and a storage device. */
    private static void wirelessNetwork(GameTestHelper helper, ServerPlayer owner) {
        helper.setBlock(CORE, ControllerContent.CONTROLLER.get());
        helper.setBlock(CORE.east(), ExpansionContent.WIRELESS_ACCESS_MOUNT.get());
        NetworkGameTests.device(helper, CORE.south());
        NetworkGameTests.power(helper, CORE, 1_000_000);
        NetworkGameTests.controllerEntity(helper, CORE).setOwner(OwnerRecord.of(owner));
        Vec3 centre = helper.absolutePos(CORE).getCenter().add(5, 0, 0);
        owner.setPos(centre);
    }

    private static ItemStack bound(GameTestHelper helper, ItemStack stack) {
        stack.set(ModDataComponents.WIRELESS_LINK.get(),
                GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(CORE)));
        stack.set(ModDataComponents.WIRELESS_ENERGY.get(), 100_000);
        return stack;
    }

    /**
     * Opens a terminal menu over {@code source} the way a screen does (contents asked for, then the job list watched)
     * and checks that the job list arrives.
     */
    private static TerminalMenu watchJobs(GameTestHelper helper, ServerPlayer player, TerminalSource source,
            List<CustomPacketPayload> sent, int containerId, String what) {
        TerminalMenu menu = TerminalMenu.server(containerId, player.getInventory(), source, update -> {
        }, sent::add);
        player.containerMenu = menu;
        helper.assertTrue(menu.networked(), what + ": networked, so the jobs tab shows");
        menu.clickMenuButton(player, new TerminalAction(TerminalAction.Kind.REFRESH, -1).buttonId());
        CraftingSession session = Objects.requireNonNull(menu.crafting());
        helper.assertTrue(session.network() != null, what + ": the session sees the network");
        helper.assertTrue(
                RequestContent.handle(player,
                        RequestPayloads.Request.of(containerId, RequestPayloads.Action.WATCH_JOBS)),
                what + ": watch the jobs");
        menu.broadcastChanges();
        boolean listed = false;
        for (CustomPacketPayload payload : sent) {
            listed |= payload instanceof RequestPayloads.Jobs jobs && jobs.containerId() == containerId;
        }
        helper.assertTrue(listed, what + ": the job list arrives");
        return menu;
    }

    /** The wireless terminal's menu is a network terminal, so its jobs tab and the job list work. */
    private static void wirelessJobs(GameTestHelper helper) {
        ServerPlayer player = researched(helper, "manager_wireless");
        wirelessNetwork(helper, player);
        player.setItemInHand(InteractionHand.MAIN_HAND,
                bound(helper, new ItemStack(SignalContent.WIRELESS_TERMINAL.get())));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.controllerEntity(helper, CORE).services(NetworkService.WIRELESS_ACCESS), 1,
                        "mount active"))
                .thenExecute(() -> {
                    WirelessTerminalSource source = WirelessTerminalItem.source(player, InteractionHand.MAIN_HAND);
                    if (source == null) {
                        throw new GameTestAssertException("the terminal reaches no network");
                    }
                    watchJobs(helper, player, source, new ArrayList<>(), 121, "wireless terminal");
                }).thenSucceed();
    }

    /**
     * The crafting tablet's jobs view: its source lists the jobs but shows no contents and moves nothing, and the jobs
     * button refuses a player without craft access while the owner's goes through.
     */
    private static void tabletJobs(GameTestHelper helper) {
        ServerPlayer player = researched(helper, "manager_tablet");
        wirelessNetwork(helper, player);
        player.setItemInHand(InteractionHand.MAIN_HAND,
                bound(helper, new ItemStack(CraftingTabletContent.TABLET.get())));
        ServerPlayer viewer = researched(helper, "manager_tablet_viewer");
        viewer.setPos(player.position());
        viewer.setItemInHand(InteractionHand.MAIN_HAND,
                bound(helper, new ItemStack(CraftingTabletContent.TABLET.get())));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.controllerEntity(helper, CORE).services(NetworkService.WIRELESS_ACCESS), 1,
                        "mount active"))
                .thenExecute(() -> {
                    TabletAccess access = CraftingTabletItem.access(player, InteractionHand.MAIN_HAND);
                    if (access == null) {
                        throw new GameTestAssertException("the tablet reaches no network");
                    }
                    NetworkState network = Objects.requireNonNull(access.network());
                    NetworkGameTests.insert(network, STICK, 5);
                    TabletJobs.Source source = new TabletJobs.Source(access);
                    watchJobs(helper, player, source, new ArrayList<>(), 131, "crafting tablet");
                    helper.assertTrue(source.contents().isEmpty(), "no contents shown");
                    helper.assertFalse(source.canTake(player) || source.canDeposit(player), "nothing moves");

                    CraftingTabletMenu tablet = CraftingTabletMenu.server(132, player.getInventory(), access);
                    player.containerMenu = tablet;
                    helper.assertTrue(tablet.clickMenuButton(player, CraftingTabletMenu.JOBS), "the owner's jobs");

                    TabletAccess theirs = CraftingTabletItem.access(viewer, InteractionHand.MAIN_HAND);
                    helper.assertTrue(theirs != null && !theirs.canCraft(), "a stranger without craft access");
                    CraftingTabletMenu other = CraftingTabletMenu.server(133, viewer.getInventory(),
                            Objects.requireNonNull(theirs));
                    viewer.containerMenu = other;
                    helper.assertFalse(other.clickMenuButton(viewer, CraftingTabletMenu.JOBS), "refused");
                }).thenSucceed();
    }

    /**
     * Through the wireless terminal, a crafting request pays one operation from the terminal's charge; watching the job
     * list is free; without the charge for one operation the request is refused and nothing is paid.
     */
    private static void wirelessCost(GameTestHelper helper) {
        ServerPlayer player = researched(helper, "manager_wireless_cost");
        wirelessNetwork(helper, player);
        player.setItemInHand(InteractionHand.MAIN_HAND,
                bound(helper, new ItemStack(SignalContent.WIRELESS_TERMINAL.get())));
        int cost = WirelessTerminalItem.energyPerOperation();
        TerminalMenu[] menu = new TerminalMenu[1];
        int[] start = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.controllerEntity(helper, CORE).services(NetworkService.WIRELESS_ACCESS), 1,
                        "mount active"))
                .thenExecute(() -> {
                    helper.assertTrue(cost > 0, "the preset charges per operation");
                    WirelessTerminalSource source = WirelessTerminalItem.source(player, InteractionHand.MAIN_HAND);
                    if (source == null) {
                        throw new GameTestAssertException("the terminal reaches no network");
                    }
                    start[0] = WirelessTerminalItem.energy(player.getMainHandItem());
                    menu[0] = watchJobs(helper, player, source, new ArrayList<>(), 161, "wireless terminal");
                    helper.assertValueEqual(WirelessTerminalItem.energy(player.getMainHandItem()), start[0],
                            "watching the jobs is free");
                }).thenIdle(1).thenExecute(() -> {
                    ItemStack held = player.getMainHandItem();
                    helper.assertTrue(RequestContent.handle(player, plan(menu[0])), "a plan request");
                    helper.assertValueEqual(WirelessTerminalItem.energy(held), start[0] - cost, "the request paid");
                }).thenWaitUntil(() -> helper.assertFalse(Objects.requireNonNull(menu[0].crafting()).planning(),
                        "the plan came back"))
                .thenIdle(1).thenExecute(() -> {
                    ItemStack held = player.getMainHandItem();
                    held.set(ModDataComponents.WIRELESS_ENERGY.get(), cost - 1);
                    helper.assertFalse(RequestContent.handle(player, plan(menu[0])), "refused without the charge");
                    helper.assertValueEqual(WirelessTerminalItem.energy(held), cost - 1, "nothing paid");
                }).thenSucceed();
    }

    private static RequestPayloads.Request plan(TerminalMenu menu) {
        return new RequestPayloads.Request(menu.containerId, RequestPayloads.Action.PLAN, 1, Optional.of(STICK), 1,
                Optional.empty());
    }
}
