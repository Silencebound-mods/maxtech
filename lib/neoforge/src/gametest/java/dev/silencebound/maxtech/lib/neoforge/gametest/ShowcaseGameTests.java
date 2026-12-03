package dev.silencebound.maxtech.lib.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseArea;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import dev.silencebound.maxtech.lib.api.showcase.FloorColor;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.showcase.HallData;
import dev.silencebound.maxtech.lib.showcase.ShowcaseCommand;
import dev.silencebound.maxtech.lib.showcase.ShowcaseEnvironment;
import dev.silencebound.maxtech.lib.showcase.ShowcasePlayer;
import dev.silencebound.maxtech.lib.showcase.ShowcaseRequest;
import dev.silencebound.maxtech.lib.showcase.ShowcaseServer;
import dev.silencebound.maxtech.lib.showcase.Showroom;
import dev.silencebound.maxtech.lib.showcase.SmokeTests;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import io.netty.channel.embedded.EmbeddedChannel;

/**
 * The showcase on its example station ({@link ShowcaseExample}): the registry, building and resetting through the
 * menu's requests, the layout check, a version change rebuilding on the next visit, per-player marks, refusals for
 * players who are neither op nor in creative, the smoke test passing and failing, and teleporting in and out. The
 * GameTest server has no datapack dimensions, so the hall stands in the End, far from its islands. Each test is its own
 * batch: they share the example's pad.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class ShowcaseGameTests {
    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, GameTestRegistries.TEST_FUNCTION);
    private static final String[] NAMES = {"showcase_registry", "showcase_build_reset", "showcase_layout",
            "showcase_version_rebuild", "showcase_player_marks", "showcase_permission_refused", "showcase_smoke_pass",
            "showcase_smoke_fail", "showcase_teleport_in_out"};

    static {
        ShowcaseExample.touch();
        ShowcaseEnvironment.useStandIn(Level.END, new BlockPos(600, 64, 600));
        FUNCTIONS.register(NAMES[0], () -> ShowcaseGameTests::registry);
        FUNCTIONS.register(NAMES[1], () -> ShowcaseGameTests::buildReset);
        FUNCTIONS.register(NAMES[2], () -> ShowcaseGameTests::layout);
        FUNCTIONS.register(NAMES[3], () -> ShowcaseGameTests::versionRebuild);
        FUNCTIONS.register(NAMES[4], () -> ShowcaseGameTests::playerMarks);
        FUNCTIONS.register(NAMES[5], () -> ShowcaseGameTests::permissionRefused);
        FUNCTIONS.register(NAMES[6], () -> ShowcaseGameTests::smokePass);
        FUNCTIONS.register(NAMES[7], () -> ShowcaseGameTests::smokeFail);
        FUNCTIONS.register(NAMES[8], () -> ShowcaseGameTests::teleportInOut);
    }

    private ShowcaseGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        for (String name : NAMES) {
            // One batch each: the tests share the example station's pad.
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id(name));
            event.registerTest(MaxtechLib.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechLib.id(name)),
                            new TestData<>(environment, LibGameTests.EMPTY_STRUCTURE, 400, 0, true)));
        }
    }

    private static Showroom.Hall hall(GameTestHelper helper) {
        return Showroom.hall(helper.getLevel().getServer()).orElseThrow();
    }

    private static ShowcaseStation example() {
        return Showcases.station(ShowcaseExample.ID).orElseThrow();
    }

    private static boolean send(ServerPlayer player, int action, int arg) {
        return ShowcaseServer.receive(ShowcaseRequest.of(action, ShowcaseExample.ID, arg), player);
    }

    private static void done(GameTestHelper helper, ServerPlayer... players) {
        for (ServerPlayer player : players) {
            Showroom.leave(player);
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    /** The example and its area are registered, and nothing registers after construction. */
    private static void registry(GameTestHelper helper) {
        ShowcaseStation station = example();
        helper.assertTrue(Showcases.available(station), "the example needs no other mod");
        helper.assertTrue(Showcases.available().contains(station), "the example is not listed as available");
        helper.assertTrue(Showcases.area(ShowcaseExample.AREA).isPresent(), "the examples area is missing");
        helper.assertValueEqual(station.steps().size(), 3, "example steps");
        helper.assertValueEqual(station.cameras().size(), 2, "example camera spots");
        helper.assertTrue(Showcases.station(MaxtechLib.id("no_such_station")).isEmpty(), "unknown station found");
        boolean refused = false;
        try {
            Showcases.registerArea(new ShowcaseArea(MaxtechLib.id("late"), Component.literal("Late"), FloorColor.RED));
        } catch (IllegalStateException expected) {
            refused = true;
        }
        helper.assertTrue(refused, "an area registered after construction was taken");
        helper.succeed();
    }

    /** Build lays the station on its pad and takes the player there; Reset puts a broken build back. */
    private static void buildReset(GameTestHelper helper) {
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper, "showcase_builder");
        try {
            helper.assertTrue(send(player, ShowcaseRequest.BUILD, 0), "Build was refused");
            Showroom.Hall hall = hall(helper);
            BlockPos origin = hall.pad(ShowcaseExample.ID).orElseThrow();
            helper.assertValueEqual(hall.data().builtVersion(ShowcaseExample.ID), example().version(), "built version");
            BlockPos chest = ShowcaseExample.chest(origin);
            helper.assertTrue(hall.level().getBlockState(chest).is(Blocks.CHEST), "no chest on the pad");
            helper.assertTrue(player.level().dimension().equals(hall.level().dimension()),
                    "Build did not take the player to the hall");
            helper.assertValueEqual(hall.data().markers(ShowcaseExample.ID).size(), 2, "floor markers");
            helper.assertValueEqual(
                    hall.level().getEntities(EntityType.TEXT_DISPLAY, new AABB(origin).inflate(16), e -> true).size(),
                    2, "marker displays");
            hall.level().setBlockAndUpdate(chest, Blocks.AIR.defaultBlockState());
            helper.assertTrue(send(player, ShowcaseRequest.RESET, 0), "Reset was refused");
            helper.assertTrue(hall.level().getBlockState(chest).is(Blocks.CHEST), "Reset did not put the chest back");
            helper.assertValueEqual(
                    hall.level().getEntities(EntityType.TEXT_DISPLAY, new AABB(origin).inflate(16), e -> true).size(),
                    2, "marker displays after the reset");
            helper.succeed();
        } finally {
            done(helper, player);
        }
    }

    /** The example keeps to the pad template. */
    private static void layout(GameTestHelper helper) {
        List<String> problems = Showcases.checkLayout(helper.getLevel().getServer(), ShowcaseExample.ID);
        helper.assertValueEqual(problems, List.of(), "layout problems");
        helper.succeed();
    }

    /** Go to leaves a current build alone and rebuilds one of another version. */
    private static void versionRebuild(GameTestHelper helper) {
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper, "showcase_visitor");
        try {
            helper.assertTrue(send(player, ShowcaseRequest.BUILD, 0), "Build was refused");
            Showroom.Hall hall = hall(helper);
            BlockPos chest = ShowcaseExample.chest(hall.pad(ShowcaseExample.ID).orElseThrow());
            hall.level().setBlockAndUpdate(chest, Blocks.AIR.defaultBlockState());
            helper.assertTrue(send(player, ShowcaseRequest.GOTO, 0), "Go to was refused");
            helper.assertTrue(hall.level().getBlockState(chest).isAir(), "Go to rebuilt a current station");
            hall.data().forceBuiltVersion(ShowcaseExample.ID, example().version() + 1);
            helper.assertTrue(send(player, ShowcaseRequest.GOTO, 0), "Go to was refused");
            helper.assertTrue(hall.level().getBlockState(chest).is(Blocks.CHEST),
                    "Go to did not rebuild a station of another version");
            helper.assertValueEqual(hall.data().builtVersion(ShowcaseExample.ID), example().version(),
                    "built version after the rebuild");
            helper.succeed();
        } finally {
            done(helper, player);
        }
    }

    /** New marks and ticks are each player's own, follow the station version and refuse steps it lacks. */
    private static void playerMarks(GameTestHelper helper) {
        ServerPlayer first = GameTestHelpers.makeMockServerPlayerInLevel(helper, "showcase_first");
        ServerPlayer second = GameTestHelpers.makeMockServerPlayerInLevel(helper, "showcase_second");
        try {
            int version = example().version();
            helper.assertTrue(ShowcasePlayer.of(first).isNew(ShowcaseExample.ID, version), "not new before a visit");
            helper.assertTrue(send(first, ShowcaseRequest.GOTO, 0), "Go to was refused");
            helper.assertFalse(ShowcasePlayer.of(first).isNew(ShowcaseExample.ID, version), "still new after a visit");
            helper.assertTrue(ShowcasePlayer.of(first).isNew(ShowcaseExample.ID, version + 1),
                    "a newer version is not new");
            helper.assertTrue(ShowcasePlayer.of(second).isNew(ShowcaseExample.ID, version),
                    "one player's visit marked another's");
            helper.assertTrue(send(first, ShowcaseRequest.TICK, 2), "ticking step 2 was refused");
            helper.assertValueEqual(ShowcasePlayer.of(first).ticks(ShowcaseExample.ID, version), 0b10, "ticks");
            helper.assertValueEqual(ShowcasePlayer.of(first).ticks(ShowcaseExample.ID, version + 1), 0,
                    "ticks of another version");
            helper.assertValueEqual(ShowcasePlayer.of(second).ticks(ShowcaseExample.ID, version), 0,
                    "one player's tick reached another");
            helper.assertFalse(send(first, ShowcaseRequest.TICK, 4), "a step the station lacks was ticked");
            helper.assertFalse(send(first, ShowcaseRequest.TICK, 0), "step 0 was ticked");
            helper.assertTrue(send(first, ShowcaseRequest.TICK, -2), "unticking was refused");
            helper.assertValueEqual(ShowcasePlayer.of(first).ticks(ShowcaseExample.ID, version), 0, "ticks after");
            helper.succeed();
        } finally {
            done(helper, first, second);
        }
    }

    /** A player who is neither op nor in creative gets nothing, from requests, the command or the lecterns. */
    private static void permissionRefused(GameTestHelper helper) {
        ServerPlayer player = survivalPlayer(helper, "showcase_survivor");
        try {
            ResourceKey<Level> before = player.level().dimension();
            helper.assertFalse(send(player, ShowcaseRequest.BUILD, 0), "Build was carried out");
            helper.assertFalse(send(player, ShowcaseRequest.GOTO, 0), "Go to was carried out");
            helper.assertFalse(send(player, ShowcaseRequest.TICK, 1), "a tick was saved");
            helper.assertFalse(send(player, ShowcaseRequest.TEST, 0), "a smoke test started");
            helper.assertFalse(SmokeTests.running(), "a smoke test is running");
            helper.assertTrue(player.level().dimension().equals(before), "the player was moved");
            helper.assertTrue(ShowcasePlayer.of(player).isNew(ShowcaseExample.ID, example().version()),
                    "the refused visit was marked");
            helper.assertValueEqual(ShowcasePlayer.of(player).ticks(ShowcaseExample.ID, example().version()), 0,
                    "refused tick");
            helper.assertFalse(ShowcaseCommand.allowed(player.createCommandSourceStack()),
                    "the command is open to the player");
            helper.assertFalse(Showcases.allowed(player), "the api allows the player");
            helper.succeed();
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    /** The smoke test builds the example, runs its checks (one waits two ticks) and records a pass. */
    private static void smokePass(GameTestHelper helper) {
        ShowcaseExample.broken = false;
        Showroom.Hall hall = hall(helper);
        helper.assertTrue(SmokeTests.start(hall, List.of(example()), null), "the smoke test did not start");
        helper.succeedWhen(() -> {
            helper.assertFalse(SmokeTests.running(), "still running");
            HallData.Result result = hall.data().result(ShowcaseExample.ID).orElseThrow();
            helper.assertValueEqual(result.status(), HallData.Result.PASS, "result " + result.message().getString());
        });
    }

    /** A failing check stops the station at its step with the check's reason. */
    private static void smokeFail(GameTestHelper helper) {
        ShowcaseExample.broken = true;
        Showroom.Hall hall = hall(helper);
        helper.assertTrue(SmokeTests.start(hall, List.of(example()), null), "the smoke test did not start");
        helper.succeedWhen(() -> {
            helper.assertFalse(SmokeTests.running(), "still running");
            ShowcaseExample.broken = false;
            HallData.Result result = hall.data().result(ShowcaseExample.ID).orElseThrow();
            helper.assertValueEqual(result.status(), HallData.Result.FAIL, "status");
            helper.assertValueEqual(result.step(), 1, "failing step");
            helper.assertValueEqual(result.message().getString(), "Expected a chest, found none", "reason");
        });
    }

    /** Entering remembers where the player came from; leaving takes them back there and forgets it. */
    private static void teleportInOut(GameTestHelper helper) {
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper, "showcase_traveller");
        try {
            Vec3 start = Vec3.atBottomCenterOf(helper.absolutePos(BlockPos.ZERO));
            player.teleportTo(helper.getLevel(), start.x, start.y, start.z, 0, 0);
            ResourceKey<Level> home = player.level().dimension();
            helper.assertTrue(send(player, ShowcaseRequest.GOTO, 0), "Go to was refused");
            Showroom.Hall hall = hall(helper);
            helper.assertTrue(player.level().dimension().equals(hall.level().dimension()), "not in the hall");
            BlockPos pad = hall.pad(ShowcaseExample.ID).orElseThrow();
            helper.assertTrue(
                    player.blockPosition().getX() - pad.getX() == 7 && player.blockPosition().getZ() == pad.getZ(),
                    "not at the pad's front centre: " + player.blockPosition().toShortString());
            Optional<ShowcasePlayer.ReturnPoint> back = ShowcasePlayer.of(player).back();
            helper.assertTrue(back.isPresent() && back.get().dimension().equals(home), "no way back remembered");
            helper.assertTrue(send(player, ShowcaseRequest.NEXT, 0), "Next station was refused");
            helper.assertTrue(ShowcasePlayer.of(player).back().map(b -> b.dimension().equals(home)).orElse(false),
                    "moving inside the hall replaced the way back");
            helper.assertTrue(ShowcaseServer.receive(ShowcaseRequest.of(ShowcaseRequest.LEAVE), player),
                    "Leave was refused");
            helper.assertTrue(player.level().dimension().equals(home), "Leave did not go home");
            helper.assertTrue(player.position().distanceTo(start) < 1.0, "Leave went elsewhere: " + player.position());
            helper.assertTrue(ShowcasePlayer.of(player).back().isEmpty(), "the way back was kept");
            helper.assertFalse(Showroom.leave(player), "left a hall the player is not in");
            helper.succeed();
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    /** A mock player in survival who is not an op. */
    private static ServerPlayer survivalPlayer(GameTestHelper helper, String name) {
        MinecraftServer server = helper.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name),
                false);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(),
                cookie.clientInformation()) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        GameTestHelpers.allowModPayloads(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }
}
