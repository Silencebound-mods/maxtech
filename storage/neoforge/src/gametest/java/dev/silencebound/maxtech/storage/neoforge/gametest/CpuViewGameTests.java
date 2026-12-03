package dev.silencebound.maxtech.storage.neoforge.gametest;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.EncoderException;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.controller.module.SecuritySettings;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCluster;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuMenu;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuStats;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuStatus;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.job.JobRun;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.request.RequestContent;
import dev.silencebound.maxtech.storage.crafting.request.CraftingSession;
import dev.silencebound.maxtech.storage.crafting.request.RequestPayloads;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.subnet.SubnetBlockEntity;
import dev.silencebound.maxtech.storage.subnet.SubnetMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.RegistryOps;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The crafting CPU's progress view (owner decision 2026-12-01): the job's start time saved and loaded (and absent from
 * runs saved before it was kept), opening refused without network access, an idle CPU opening with its size, and Cancel
 * from the view cancelling the CPU's job without losing items while the view only ever names that job, refused for a
 * crafter who did not request it, and no tree of a job from a network the viewer may not access. A powered controller
 * at x = 1, a test storage device at x = 2, a pattern host at x = 3 and a tier-1 CPU core at x = 4.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CpuViewGameTests {
    private static final String[] NAMES = {"cpu_view_start_time_saved", "cpu_view_refused_without_access",
            "cpu_view_idle_opens", "cpu_view_cancel", "cpu_view_cancel_refused", "cpu_view_origin_access",
            "cpu_view_opens_from_part", "cpu_view_starter_and_lanes", "cpu_view_status_codec"};
    private static final StoredKey<ItemKey> PLANKS = StorageKeys.of(ItemKey.of(Items.OAK_PLANKS));
    private static final StoredKey<ItemKey> STICK = StorageKeys.of(ItemKey.of(Items.STICK));
    private static final CraftingPattern STICKS = new CraftingPattern(CraftingPattern.Kind.CRAFTING,
            List.of(in(Items.OAK_PLANKS, 2)), List.of(new PatternOutput(STICK, 4, 1f)), Optional.empty(),
            Optional.empty());

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        CraftingTestContent.init();
        register(NAMES[0], CpuViewGameTests::startTimeSaved);
        register(NAMES[1], CpuViewGameTests::refusedWithoutAccess);
        register(NAMES[2], CpuViewGameTests::idleOpens);
        register(NAMES[3], CpuViewGameTests::cancel);
        register(NAMES[4], CpuViewGameTests::cancelRefused);
        register(NAMES[5], CpuViewGameTests::originAccess);
        register(NAMES[6], CpuViewGameTests::opensFromPart);
        register(NAMES[7], CpuViewGameTests::starterAndLanes);
        register(NAMES[8], CpuViewGameTests::statusCodec);
    }

    private CpuViewGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("cpu_view"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 300);
        }
    }

    private static PatternInput in(Item item, long amount) {
        return new PatternInput(new PatternIngredient.Exact(StorageKeys.of(ItemKey.of(item))), amount, Optional.empty(),
                false);
    }

    private record Setup(BlockPos controller, CraftingTestContent.Host host, BlockPos cpu) {
    }

    private static Setup setUp(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        BlockPos hostPos = NetworkGameTests.at(3);
        helper.setBlock(hostPos, CraftingTestContent.HOST.get());
        CraftingTestContent.Host host = GameTestHelpers.getBlockEntity(helper, hostPos, CraftingTestContent.Host.class);
        host.setPatterns(List.of(STICKS));
        BlockPos cpu = NetworkGameTests.at(4);
        helper.setBlock(cpu, CpuContent.CORE_1.get());
        return new Setup(controller, host, cpu);
    }

    private static NetworkState network(Setup setup) {
        NetworkState network = setup.host().network();
        if (network == null) {
            throw new GameTestAssertException("the pattern host is in no network");
        }
        return network;
    }

    private static CpuCoreBlockEntity core(GameTestHelper helper, Setup setup) {
        CpuCoreBlockEntity core = GameTestHelpers.getBlockEntity(helper, setup.cpu(), CpuCoreBlockEntity.class);
        if (core.network() == null) {
            throw new GameTestAssertException("the core is in no network yet");
        }
        return core;
    }

    private static CraftingJob submit(NetworkState network, long amount) {
        return submit(network, amount, UUID.randomUUID());
    }

    private static CraftingJob submit(NetworkState network, long amount, UUID requester) {
        CraftingPlanner.Result plan = CraftingPlanner.planNow(network, STICK, amount);
        JobQueue.Submission submission = JobQueue.submit(network, network.nodes().iterator().nextLong(), plan,
                JobQueue.Request.player(requester));
        return submission.job().orElseThrow(() -> new GameTestAssertException("refused: " + submission.refusal()));
    }

    /** The status codec keeps the starter name up to its 16-character bound and refuses a longer one. */
    private static void statusCodec(GameTestHelper helper) {
        for (String starter : new String[]{"", "Steve", "a".repeat(CpuStatus.MAX_STARTER)}) {
            CpuStatus status = new CpuStatus(3, 2, new CpuStats(8, 4, 2, 5, 1), false, Optional.empty(), 100L, 12, 7,
                    false, List.of(new CpuStatus.Flight(1, 4)), starter,
                    List.of(new CpuStatus.Workers(1, 1, 2, List.of())));
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                    helper.getLevel().registryAccess());
            CpuStatus.CODEC.encode(buf, status);
            helper.assertValueEqual(CpuStatus.CODEC.decode(buf), status, "round trip of starter '" + starter + "'");
        }
        CpuStatus tooLong = new CpuStatus(3, 2, CpuStats.NONE, false, Optional.empty(), 0L, 0, 0, false, List.of(),
                "a".repeat(CpuStatus.MAX_STARTER + 1), List.of());
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                helper.getLevel().registryAccess());
        boolean refused = false;
        try {
            CpuStatus.CODEC.encode(buf, tooLong);
        } catch (EncoderException expected) {
            refused = true;
        }
        helper.assertTrue(refused, "a starter past the bound is refused");
        helper.succeed();
    }

    /**
     * The status carries who started the job (the requester's name, empty for a player the server does not know) and
     * how many lanes have crafts in flight, for the screen's usage line.
     */
    @SuppressWarnings("removal") // makeMockServerPlayerInLevel puts the player on the player list
    private static void starterAndLanes(GameTestHelper helper) {
        Setup setup = setUp(helper);
        // A mock player on the player list, so the server knows the name.
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        // The requester hears of its job's start: let the mock connection take the toast payload.
        ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection())
                .add(ResourceLocation.fromNamespaceAndPath(MaxtechStorage.MOD_ID, "job_toast"));
        List<CustomPacketPayload> sent = new ArrayList<>();
        helper.startSequence().thenWaitUntil(() -> {
            core(helper, setup);
            network(setup);
        }).thenExecute(() -> {
            NetworkState network = network(setup);
            NetworkGameTests.insert(network, PLANKS, 8);
            submit(network, 8, player.getUUID());
        }).thenWaitUntil(() -> helper.assertTrue(setup.host().pushed >= 1, "a craft sent")).thenExecute(() -> {
            near(helper, player, setup);
            CpuMenu menu = CpuMenu.server(5, player, core(helper, setup), sent::add);
            menu.clickMenuButton(player, CpuMenu.WATCH);
            menu.broadcastChanges();
            CpuStatus status = of(sent, CpuStatus.class).getLast();
            helper.assertValueEqual(status.starter(), player.getGameProfile().getName(), "who started it");
            helper.assertTrue(status.lanesInUse() >= 1, "a lane in use while a craft is out");
            helper.assertTrue(status.lanesInUse() <= status.stats().lanes(), "never more than the CPU has");
            menu.removed(player);
        }).thenSucceed();
    }

    /**
     * A right click on any part of a formed cluster opens its core's view, which stays valid near that part though the
     * core is out of reach; a part in no cluster, or whose core has unloaded, does nothing; with two cores reaching the
     * same parts it opens the oldest; a block in hand is placed against a part instead.
     */
    @SuppressWarnings("removal") // makeMockServerPlayerInLevel puts the player on the player list
    private static void opensFromPart(GameTestHelper helper) {
        Setup setup = setUp(helper);
        BlockPos[] parts = new BlockPos[10];
        for (int i = 0; i < parts.length; i++) {
            parts[i] = setup.cpu().above(i + 1);
        }
        BlockPos loose = setup.cpu().south(6);
        for (BlockPos part : parts) {
            helper.setBlock(part, CpuContent.STORAGE.get());
        }
        helper.setBlock(loose, CpuContent.CACHE.get());
        // A player on the player list whose mock connection takes the open-screen payload: the real open path.
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection())
                .add(ResourceLocation.fromNamespaceAndPath("neoforge", "advanced_open_screen"));
        helper.startSequence().thenWaitUntil(() -> {
            core(helper, setup);
            network(setup);
        }).thenExecute(() -> {
            BlockPos top = parts[parts.length - 1];
            BlockPos abs = helper.absolutePos(top);
            player.setPos(abs.getX() + 0.5, abs.getY() + 1, abs.getZ() + 0.5);
            helper.assertFalse(player.canInteractWithBlock(helper.absolutePos(setup.cpu()), 4.0),
                    "the core is out of reach");
            helper.assertValueEqual(use(helper, player, top), InteractionResult.SUCCESS, "used");
            helper.assertTrue(player.containerMenu instanceof CpuMenu, "the core's view opened from a part");
            helper.assertTrue(player.containerMenu.stillValid(player), "valid near the part");
            player.closeContainer();
            BlockPos looseAbs = helper.absolutePos(loose);
            player.setPos(looseAbs.getX() + 0.5, looseAbs.getY() + 1, looseAbs.getZ() + 0.5);
            helper.assertValueEqual(use(helper, player, loose), InteractionResult.PASS, "a loose part");
            helper.assertFalse(player.containerMenu instanceof CpuMenu, "no view from a loose part");
            BlockState state = helper.getLevel().getBlockState(abs);
            helper.assertValueEqual(
                    state.useItemOn(new ItemStack(CpuContent.STORAGE.get()), helper.getLevel(), player,
                            InteractionHand.MAIN_HAND, new BlockHitResult(abs.getCenter(), Direction.UP, abs, false)),
                    ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION, "a held block is placed, not a view");
            // The core's chunk unloads and loads again: until the core has joined, its parts are in no cluster.
            BlockPos topAbs = helper.absolutePos(top);
            player.setPos(topAbs.getX() + 0.5, topAbs.getY() + 1, topAbs.getZ() + 0.5);
            CpuConnectionGameTests.reloadCore(helper, setup.cpu());
            helper.assertValueEqual(use(helper, player, top), InteractionResult.PASS, "a part of an unloaded core");
            helper.assertFalse(player.containerMenu instanceof CpuMenu, "no view while the core is unloaded");
        }).thenWaitUntil(() -> {
            helper.assertTrue(
                    Multiblocks.core(CpuCluster.TYPE, helper.getLevel(), helper.absolutePos(setup.cpu())).isPresent(),
                    "the core joined again");
            core(helper, setup);
        }).thenExecute(() -> helper.setBlock(parts[4].east(), CpuContent.CORE_2.get()))
                .thenWaitUntil(() -> helper.assertTrue(core(helper, setup).conflict(), "a second core, a conflict"))
                .thenExecute(() -> {
                    helper.assertValueEqual(use(helper, player, parts[parts.length - 1]), InteractionResult.SUCCESS,
                            "used in a conflict");
                    helper.assertTrue(
                            player.containerMenu instanceof CpuMenu menu && menu.core() == core(helper, setup),
                            "the oldest core's view opened");
                }).thenSucceed();
    }

    private static InteractionResult use(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
        BlockPos abs = helper.absolutePos(pos);
        return helper.getLevel().getBlockState(abs).useWithoutItem(helper.getLevel(), player,
                new BlockHitResult(abs.getCenter(), Direction.UP, abs, false));
    }

    /** A player standing next to the core, so the menu's reach check passes. */
    private static ServerPlayer near(GameTestHelper helper, ServerPlayer player, Setup setup) {
        BlockPos at = helper.absolutePos(setup.cpu());
        player.setPos(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
        return player;
    }

    private static <T> List<T> of(List<CustomPacketPayload> sent, Class<T> type) {
        List<T> out = new ArrayList<>();
        for (CustomPacketPayload payload : sent) {
            if (type.isInstance(payload)) {
                out.add(type.cast(payload));
            }
        }
        return out;
    }

    /**
     * A job a CPU took has its start time; it survives a save and load, and a run saved before start times were kept
     * (no {@code started_at}) loads with none and otherwise unchanged.
     */
    private static void startTimeSaved(GameTestHelper helper) {
        Setup setup = setUp(helper);
        helper.startSequence().thenWaitUntil(() -> {
            core(helper, setup);
            network(setup);
        }).thenExecute(() -> {
            NetworkState network = network(setup);
            NetworkGameTests.insert(network, PLANKS, 8);
            long before = helper.getLevel().getGameTime();
            CraftingJob job = submit(network, 16);
            JobRun run = Objects.requireNonNull(JobQueue.progress(helper.getLevel(), job.id()), "progress");
            helper.assertTrue(run.startedAt() >= before, "start time set when the CPU took it: " + run.startedAt());
            RegistryOps<Tag> ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
            CompoundTag saved = (CompoundTag) JobRun.CODEC.encodeStart(ops, run).getOrThrow();
            JobRun loaded = JobRun.CODEC.parse(ops, saved).getOrThrow();
            helper.assertValueEqual(loaded.startedAt(), run.startedAt(), "start time after a load");
            CompoundTag old = saved.copy();
            old.remove("started_at");
            JobRun oldLoaded = JobRun.CODEC.parse(ops, old).getOrThrow();
            helper.assertValueEqual(oldLoaded.startedAt(), JobRun.NO_TIME, "an old run has no start time");
            helper.assertValueEqual(oldLoaded.job(), run.job(), "an old run's job");
            helper.assertValueEqual(oldLoaded.cpu(), run.cpu(), "an old run's CPU");
            helper.assertTrue(JobQueue.cancel(helper.getLevel(), job.id()), "cleaned up");
        }).thenSucceed();
    }

    /**
     * On an owned network a stranger may not open the view (refused, no menu, and an open one is no longer valid); the
     * owner may.
     */
    private static void refusedWithoutAccess(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "cpu_view_owner");
        ServerPlayer stranger = NetworkGameTests.connectedPlayer(helper.getLevel(), "cpu_view_stranger");
        Setup setup = setUp(helper);
        NetworkGameTests.controllerEntity(helper, setup.controller()).setOwner(OwnerRecord.of(owner));
        helper.startSequence().thenWaitUntil(() -> {
            core(helper, setup);
            network(setup);
        }).thenExecute(() -> {
            CpuCoreBlockEntity core = core(helper, setup);
            near(helper, stranger, setup);
            near(helper, owner, setup);
            helper.assertFalse(CpuMenu.mayOpen(stranger, core), "stranger may open");
            helper.assertFalse(CpuMenu.use(stranger, core, Component.empty()), "stranger opened it");
            helper.assertFalse(stranger.containerMenu instanceof CpuMenu, "a menu for the stranger");
            helper.assertFalse(CpuMenu.server(1, stranger, core, payload -> {
            }).stillValid(stranger), "a stranger's menu stays valid");
            helper.assertTrue(CpuMenu.mayOpen(owner, core), "the owner may open it");
            helper.assertTrue(CpuMenu.server(2, owner, core, payload -> {
            }).stillValid(owner), "the owner's menu is valid");
        }).thenSucceed();
    }

    /**
     * An idle CPU opens for a player with access: its first status names no job and the CPU's size; nothing else is
     * sent (no craftable list), and nothing more while nothing changes.
     */
    private static void idleOpens(GameTestHelper helper) {
        Setup setup = setUp(helper);
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "cpu_view_idle");
        helper.startSequence().thenWaitUntil(() -> {
            core(helper, setup);
            network(setup);
        }).thenExecute(() -> {
            CpuCoreBlockEntity core = core(helper, setup);
            near(helper, player, setup);
            // A mock connection refuses NeoForge's open-screen payload, so the server menu is built directly.
            helper.assertTrue(CpuMenu.mayOpen(player, core), "anyone with access may open it");
            List<CustomPacketPayload> sent = new ArrayList<>();
            CpuMenu menu = CpuMenu.server(3, player, core, sent::add);
            menu.broadcastChanges();
            helper.assertTrue(sent.isEmpty(), "nothing sent before the screen asked");
            helper.assertTrue(menu.clickMenuButton(player, CpuMenu.WATCH), "watch");
            menu.broadcastChanges();
            List<CpuStatus> statuses = of(sent, CpuStatus.class);
            helper.assertValueEqual(statuses.size(), 1, "statuses");
            helper.assertValueEqual(sent.size(), 1, "only the status is sent");
            CpuStatus status = statuses.getFirst();
            helper.assertTrue(status.job().isEmpty(), "idle");
            helper.assertValueEqual(status.tier(), 1, "tier");
            helper.assertValueEqual(status.stats(), core.stats(), "size and lanes");
            helper.assertTrue(status.stats().lanes() >= 1, "a core has a lane");
            menu.broadcastChanges();
            helper.assertValueEqual(sent.size(), 1, "nothing changed, nothing sent");
            menu.removed(player);
        }).thenSucceed();
    }

    /**
     * Cancel from the view cancels the CPU's job as the jobs screen does: unsent planks are back, the job is gone and
     * the CPU free, and the view then shows the CPU idle. The view only ever names its CPU's job, never a waiting one.
     */
    private static void cancel(GameTestHelper helper) {
        Setup setup = setUp(helper);
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "cpu_view_cancel");
        List<CustomPacketPayload> sent = new ArrayList<>();
        CraftingJob[] jobs = new CraftingJob[2];
        CpuMenu[] menu = new CpuMenu[1];
        helper.startSequence().thenWaitUntil(() -> {
            core(helper, setup);
            network(setup);
        }).thenExecute(() -> {
            NetworkState network = network(setup);
            NetworkGameTests.insert(network, PLANKS, 8);
            jobs[0] = submit(network, 16);
            jobs[1] = submit(network, 4);
            helper.assertTrue(jobs[0].id().equals(core(helper, setup).job()), "the first job is on the CPU");
        }).thenWaitUntil(() -> helper.assertTrue(setup.host().pushed >= 1, "a craft sent")).thenExecute(() -> {
            near(helper, player, setup);
            menu[0] = CpuMenu.server(4, player, core(helper, setup), sent::add);
            menu[0].clickMenuButton(player, CpuMenu.WATCH);
            menu[0].broadcastChanges();
            CpuStatus status = of(sent, CpuStatus.class).getLast();
            helper.assertValueEqual(status.job(), Optional.of(jobs[0].id()), "the status names the CPU's job");
            helper.assertTrue(status.startedAt() != JobRun.NO_TIME, "with its start time");
            helper.assertTrue(status.crafts() > 0, "and its crafts");
            List<RequestPayloads.Job> views = of(sent, RequestPayloads.Job.class);
            helper.assertTrue(!views.isEmpty(), "the job's tree is sent");
            int pushed = setup.host().pushed;
            helper.assertTrue(menu[0].clickMenuButton(player, CpuMenu.CANCEL), "cancelled from the view");
            NetworkState network = network(setup);
            helper.assertValueEqual(network.contents().amount(PLANKS), 8L - 2L * pushed, "unsent planks back");
            helper.assertTrue(CraftingJobs.get(helper.getLevel()).get(jobs[0].id()) == null, "job gone");
            List<RequestPayloads.Notice> notices = of(sent, RequestPayloads.Notice.class);
            helper.assertTrue(!notices.isEmpty() && notices.getLast().key().equals(RequestContent.CANCELLED_KEY),
                    "the jobs screen's notice");
        }).thenIdle(1).thenExecute(() -> {
            menu[0].broadcastChanges();
            CpuStatus status = of(sent, CpuStatus.class).getLast();
            UUID next = core(helper, setup).job();
            helper.assertValueEqual(status.job(), Optional.ofNullable(next), "the view follows the CPU");
            for (RequestPayloads.Job view : of(sent, RequestPayloads.Job.class)) {
                helper.assertTrue(view.id().equals(jobs[0].id()) || view.id().equals(next),
                        "only the CPU's own jobs are sent");
            }
            menu[0].removed(player);
            JobQueue.cancel(helper.getLevel(), jobs[1].id());
        }).thenSucceed();
    }

    /**
     * Cancel from the view follows the jobs screen's rule: a crafter (craft access) who did not request the job is
     * refused and the job keeps running; a player with full access who did not request it either may cancel it.
     */
    private static void cancelRefused(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "cpu_view_refused_owner");
        ServerPlayer crafter = NetworkGameTests.player(helper.getLevel(), "cpu_view_refused_crafter");
        ServerPlayer admin = NetworkGameTests.player(helper.getLevel(), "cpu_view_refused_admin");
        Setup setup = setUp(helper);
        NetworkGameTests.controllerEntity(helper, setup.controller()).setOwner(OwnerRecord.of(owner));
        ControllerClusterGameTests.expansion(helper, setup.controller().above(), ExpansionContent.SECURITY_MODULE);
        NetworkGameTests.controllerEntity(helper, setup.controller())
                .setSecurity(SecuritySettings.DEFAULT
                        .withPlayer(crafter.getUUID(), crafter.getGameProfile().getName(), AccessLevel.CRAFT)
                        .withPlayer(admin.getUUID(), admin.getGameProfile().getName(), AccessLevel.FULL));
        CraftingJob[] job = new CraftingJob[1];
        helper.startSequence().thenWaitUntil(() -> {
            core(helper, setup);
            helper.assertTrue(NetworkGameTests.controllerEntity(helper, setup.controller()).secured(), "module active");
        }).thenExecute(() -> {
            NetworkState network = network(setup);
            NetworkGameTests.insert(network, PLANKS, 8);
            job[0] = submit(network, 16);
        }).thenWaitUntil(() -> helper.assertTrue(setup.host().pushed >= 1, "a craft sent")).thenExecute(() -> {
            CpuCoreBlockEntity core = core(helper, setup);
            List<CustomPacketPayload> sent = new ArrayList<>();
            CpuMenu menu = CpuMenu.server(5, near(helper, crafter, setup), core, sent::add);
            menu.clickMenuButton(crafter, CpuMenu.WATCH);
            menu.broadcastChanges();
            helper.assertFalse(menu.clickMenuButton(crafter, CpuMenu.CANCEL), "a crafter cancelled another's job");
            CraftingJob still = CraftingJobs.get(helper.getLevel()).get(job[0].id());
            helper.assertTrue(still != null && job[0].id().equals(core.job()), "the job still runs on the CPU");
            menu.removed(crafter);
            CpuMenu full = CpuMenu.server(6, near(helper, admin, setup), core, payload -> {
            });
            full.clickMenuButton(admin, CpuMenu.WATCH);
            full.broadcastChanges();
            helper.assertTrue(full.clickMenuButton(admin, CpuMenu.CANCEL), "full access cancels it");
            helper.assertTrue(CraftingJobs.get(helper.getLevel()).get(job[0].id()) == null, "job gone");
            full.removed(admin);
        }).thenSucceed();
    }

    /**
     * A job of a parent network the viewer may not access runs on the CPU of a subnet sharing up, which they may: the
     * view never sends the job's tree and cannot cancel it. The failed watch is not tried again before
     * {@link CraftingSession#STATUS_INTERVAL} ticks passed; once the viewer may access the parent, the tree comes.
     */
    private static void originAccess(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "cpu_view_origin_owner");
        ServerPlayer viewer = NetworkGameTests.player(helper.getLevel(), "cpu_view_origin_viewer");
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.controllerEntity(helper, controller).setOwner(OwnerRecord.of(owner));
        ControllerClusterGameTests.expansion(helper, controller.above(), ExpansionContent.SECURITY_MODULE);
        helper.setBlock(NetworkGameTests.at(2), CraftingTestContent.HOST.get());
        NetworkGameTests.device(helper, new BlockPos(2, 1, 2));
        SubnetBlockEntity subnet = SubnetGameTests.subnet(helper, NetworkGameTests.at(3), Direction.WEST);
        BlockPos childHostPos = NetworkGameTests.at(4);
        helper.setBlock(childHostPos, CraftingTestContent.HOST.get());
        CraftingTestContent.Host childHost = GameTestHelpers.getBlockEntity(helper, childHostPos,
                CraftingTestContent.Host.class);
        childHost.setPatterns(List.of(STICKS));
        BlockPos cpu = NetworkGameTests.at(5);
        helper.setBlock(cpu, CpuContent.CORE_1.get());
        List<CustomPacketPayload> sent = new ArrayList<>();
        CraftingJob[] job = new CraftingJob[1];
        CpuMenu[] menu = new CpuMenu[1];
        helper.startSequence().thenWaitUntil(() -> {
            NetworkState parent = NetworkGameTests.state(helper, controller);
            helper.assertTrue(childHost.network() != null && childHost.network() != parent, "two networks");
            helper.assertTrue(subnet.parent() == parent, "uplink in the parent");
            helper.assertTrue(NetworkGameTests.controllerEntity(helper, controller).secured(), "module active");
        }).thenExecute(() -> {
            NetworkGameTests.power(helper, controller, 1_000_000);
            subnet.buffer().receive(1_000_000);
            subnet.setMode(SubnetMode.SHARES_UP);
        }).thenIdle(2).thenExecute(() -> {
            NetworkState parent = NetworkGameTests.state(helper, controller);
            NetworkGameTests.insert(parent, PLANKS, 8);
            CraftingPlanner.Result plan = CraftingPlanner.planNow(parent, STICK, 16);
            JobQueue.Submission submission = JobQueue.submit(parent, parent.nodes().iterator().nextLong(), plan,
                    JobQueue.Request.player(owner.getUUID()));
            job[0] = submission.job()
                    .orElseThrow(() -> new GameTestAssertException("refused: " + submission.refusal()));
            CpuCoreBlockEntity core = GameTestHelpers.getBlockEntity(helper, cpu, CpuCoreBlockEntity.class);
            helper.assertTrue(job[0].id().equals(core.job()), "the parent's job on the subnet's CPU");
            BlockPos at = helper.absolutePos(cpu);
            viewer.setPos(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
            helper.assertTrue(CpuMenu.mayOpen(viewer, core), "the viewer may open the subnet's CPU");
            helper.assertFalse(parent.canAccess(viewer), "the viewer may access the parent");
            menu[0] = CpuMenu.server(7, viewer, core, sent::add);
            menu[0].clickMenuButton(viewer, CpuMenu.WATCH);
            menu[0].broadcastChanges();
            helper.assertValueEqual(of(sent, CpuStatus.class).getLast().job(), Optional.of(job[0].id()),
                    "the status shows the CPU busy");
            helper.assertTrue(of(sent, RequestPayloads.Job.class).isEmpty(), "the tree of a job the viewer cannot see");
            helper.assertFalse(menu[0].clickMenuButton(viewer, CpuMenu.CANCEL),
                    "cancelled a job the viewer cannot see");
            helper.assertTrue(CraftingJobs.get(helper.getLevel()).get(job[0].id()) != null, "the job still there");
            NetworkGameTests.controllerEntity(helper, controller).setSecurity(SecuritySettings.DEFAULT
                    .withPlayer(viewer.getUUID(), viewer.getGameProfile().getName(), AccessLevel.VIEW));
            menu[0].broadcastChanges();
            helper.assertTrue(of(sent, RequestPayloads.Job.class).isEmpty(), "a failed watch tried again at once");
        }).thenIdle(CraftingSession.STATUS_INTERVAL).thenExecute(() -> {
            menu[0].broadcastChanges();
            List<RequestPayloads.Job> views = of(sent, RequestPayloads.Job.class);
            helper.assertTrue(!views.isEmpty() && views.getFirst().id().equals(job[0].id()),
                    "the tree once the viewer may access the parent");
            menu[0].removed(viewer);
            JobQueue.cancel(helper.getLevel(), job[0].id());
        }).thenSucceed();
    }
}
