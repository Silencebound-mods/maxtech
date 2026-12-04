package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import dev.silencebound.maxtech.lib.api.showcase.ChecklistStep;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.Showcases;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.showcase.HallData;
import dev.silencebound.maxtech.lib.showcase.Pads;
import dev.silencebound.maxtech.lib.showcase.ShowcaseEnvironment;
import dev.silencebound.maxtech.lib.showcase.Showroom;
import dev.silencebound.maxtech.lib.showcase.SmokeTests;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.showcase.ShowcaseAliases;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Clearable;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Storage's showcase stations on Lib's showcase: every station keeps to the pad template (Lib's layout check) and its
 * smoke test passes, one test per station ({@code showcase_<station>}) in a batch of its own, since the smoke test runs
 * one station at a time. Stations of an optional mod are tested only with that mod loaded (the {@code -PwithX=true}
 * runs). The station list here is the expected one, so a station lost from registration fails
 * {@code showcase_storage_stations}; {@code showcase_aliases} checks the old command names. The GameTest server has no
 * datapack dimensions, so the hall stands in the End; the batch teardown clears a test's pad whatever the outcome
 * (checked by {@code showcase_cleanup}).
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ShowcaseGameTests {
    /** Every Storage station and the mod it needs (empty for none), in registration order. */
    static final Map<String, String> STATIONS = new LinkedHashMap<>();
    private static final String REGISTRY = "showcase_storage_stations";
    private static final String ALIASES = "showcase_aliases";
    /**
     * Ticks a station's test may take: its build and every checked step up to Lib's timeout, after the wait for the
     * pad's chunks, which is in real time with a short sleep per tick.
     */
    private static final int MAX_TICKS = 6_000;
    /** Real time the pad's chunks get to start ticking before a station test fails. */
    private static final long TICKING_WAIT_NANOS = 20_000_000_000L;
    /** Holds a station test's pad ticking until the smoke test's own ticket takes over; expires on its own. */
    private static final TicketType<ChunkPos> PAD_TICKET = TicketType.create("maxtech_storage_showcase_test",
            Comparator.comparingLong(ChunkPos::toLong), 200);
    private static final String CLEANUP = "showcase_cleanup";
    private static final List<String> NAMES = new ArrayList<>();
    private static final List<Built> BUILT = new ArrayList<>();

    static {
        for (String station : List.of("core", "access", "chests", "priority", "tools", "cables", "channels", "hubs",
                "controllers", "subnet", "antennas", "p2p", "energy", "ports", "world", "display", "script", "logic",
                "crafting", "keeper", "card", "progress", "cpus", "machines")) {
            STATIONS.put(station, "");
        }
        STATIONS.put("bridge_ae2", "ae2");
        STATIONS.put("bridge_rs", "refinedstorage");
        STATIONS.put("create", "create");
        STATIONS.put("building_gadgets", "buildinggadgets2");
        STATIONS.put("construction_wand", "constructionwand");
        STATIONS.put("ars_source", "ars_nouveau");
        STATIONS.put("thaumaturge_essentia", "thaumaturge");
        STATIONS.put("jei", "jei");
        STATIONS.put("rei", "rei");
        STATIONS.put("emi", "emi");
        for (String station : List.of("cells", "separator", "bus", "terminal", "crafting", "display", "radioactive",
                "ore", "fuel", "universal")) {
            STATIONS.put("mekanism_" + station, "mekanism");
        }
        StorageTestEnvironment.init();
        ShowcaseEnvironment.useStandIn(Level.END, new BlockPos(-1_600, 64, -1_600));
        StorageTests.function(REGISTRY, ShowcaseGameTests::registry);
        StorageTests.function(ALIASES, ShowcaseGameTests::aliases);
        StorageTests.function(CLEANUP, ShowcaseGameTests::cleanup);
        for (Map.Entry<String, String> station : STATIONS.entrySet()) {
            // Building the Thaumaturge station in the stand-in hall hangs the GameTest server (its unload pass spins,
            // even with only the jar placed); the station is left to the in-game check until that is understood.
            if (!station.getKey().equals("thaumaturge_essentia")
                    && (station.getValue().isEmpty() || ModList.get().isLoaded(station.getValue()))) {
                String name = "showcase_" + station.getKey();
                NAMES.add(name);
                StorageTests.function(name, helper -> station(helper, station.getKey()));
            }
        }
    }

    private ShowcaseGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        StorageTests.test(event, event.registerEnvironment(MaxtechStorage.id(REGISTRY), StorageTestEnvironment.plain()),
                REGISTRY, StorageTests.SMALL, 20);
        StorageTests.test(event, event.registerEnvironment(MaxtechStorage.id(ALIASES), StorageTestEnvironment.plain()),
                ALIASES, StorageTests.SMALL, 20);
        StorageTests.test(event, event.registerEnvironment(MaxtechStorage.id(CLEANUP), StorageTestEnvironment.plain()),
                CLEANUP, StorageTests.SMALL, 100);
        for (String name : NAMES) {
            // One batch each: the smoke test runs one station at a time.
            StorageTests.test(event, event.registerEnvironment(MaxtechStorage.id(name), StorageTestEnvironment.plain()),
                    name, StorageTests.SMALL, MAX_TICKS);
        }
    }

    /**
     * Storage registers exactly the expected stations, in order; each has a title, a sign line, at least one checked
     * step, two camera spots, and needs no mod but the one listed.
     */
    private static void registry(GameTestHelper helper) {
        List<String> found = new ArrayList<>();
        for (ShowcaseStation station : Showcases.stations()) {
            if (!station.mod().equals(MaxtechStorage.MOD_ID)) {
                continue;
            }
            String id = station.id().getPath();
            found.add(id);
            String mod = STATIONS.getOrDefault(id, "?");
            helper.assertValueEqual(station.requiredMods(), mod.isEmpty() ? List.of() : List.of(mod), id + " needs");
            helper.assertFalse(station.line().getString().isEmpty(), id + " has no sign line");
            helper.assertValueEqual(station.cameras().size(), 2, id + " camera spots");
            boolean checked = false;
            for (ChecklistStep step : station.steps()) {
                checked |= step.check().isPresent();
            }
            helper.assertTrue(checked, id + " has no step the smoke test checks");
        }
        helper.assertValueEqual(found, new ArrayList<>(STATIONS.keySet()), "Storage's stations");
        helper.succeed();
    }

    /** {@code /maxtech_storage showcase} keeps every old station name and the group names. */
    private static void aliases(GameTestHelper helper) {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        dispatcher.register(ShowcaseAliases.build());
        CommandNode<CommandSourceStack> showcase = dispatcher.getRoot().getChild(MaxtechStorage.MOD_ID)
                .getChild("showcase");
        helper.assertTrue(showcase != null, "no showcase literal");
        for (String name : List.of("core", "access", "chests", "priority", "ports", "p2p", "display", "world", "cables",
                "channels", "hubs", "controllers", "subnet", "antennas", "bridges", "machines", "energy", "cpus",
                "crafting", "keeper", "card", "tools", "logic", "script", "progress", "create", "builders", "mekanism",
                "mekanism_cells", "mekanism_universal", "list", "clear")) {
            CommandNode<CommandSourceStack> alias = showcase.getChild(name);
            helper.assertTrue(alias != null, "no alias " + name);
            if (!name.equals("list") && !name.equals("clear")) {
                helper.assertTrue(alias.getChild("here") != null, "no " + name + " here");
            }
        }
        helper.succeed();
    }

    /** The station keeps to the pad template, and its smoke test passes. */
    private static void station(GameTestHelper helper, String path) {
        Showroom.Hall hall = Showroom.hall(helper.getLevel().getServer()).orElseThrow();
        ShowcaseStation station = Showcases.station(MaxtechStorage.id(path)).orElseThrow();
        Showroom.ensure(hall);
        AABB pad = Pads.bounds(hall.pad(station.id()).orElseThrow());
        // Background crafts (stock keeper, crafting card, the logic sticks graph) go to the real job queue.
        StockKeepingGameTests.QUEUE.realIn(pad);
        List<String> problems = Showcases.checkLayout(helper.getLevel().getServer(), station.id());
        helper.assertValueEqual(problems, List.of(), path + " layout problems");
        // Cleared by the batch's teardown (StorageTestEnvironment), whether the test passes, fails or times out.
        BUILT.add(new Built(hall.level(), pad));
        long[] started = new long[1];
        long since = System.nanoTime();
        // The smoke test starts once the pad's chunks tick, as they do around a player at the pad. They get there on
        // the chunk system's threads while GameTest ticks run unthrottled, and the steps' patience is in ticks: an AE2
        // grid only boots in a ticking chunk, so on a slow machine its station ran out of patience before that.
        helper.startSequence().thenWaitUntil(() -> {
            boolean ticking = holdTicking(hall.level(), pad);
            if (!ticking) {
                if (System.nanoTime() - since > TICKING_WAIT_NANOS) {
                    throw new IllegalStateException("the pad's chunks were not ticking after 20 s");
                }
                pause();
            }
            helper.assertTrue(ticking, "the pad's chunks are not ticking yet");
        }).thenExecute(() -> {
            started[0] = hall.level().getGameTime();
            helper.assertTrue(SmokeTests.start(hall, List.of(station), null), "the smoke test did not start");
        }).thenWaitUntil(() -> {
            helper.assertFalse(SmokeTests.running(), "the smoke test is still running");
            Optional<HallData.Result> result = hall.data().result(station.id());
            helper.assertTrue(result.isPresent() && result.get().time() >= started[0], "no smoke-test result");
            HallData.Result found = result.get();
            String step = found.step() == 0 ? "" : " at step " + found.step();
            helper.assertValueEqual(found.status(), HallData.Result.PASS,
                    path + " smoke test" + step + ": " + found.message().getString());
        }).thenSucceed();
    }

    /**
     * Keeps {@code pad}'s chunks ticking (renewing a ticket like the smoke test's, which expires on its own) and
     * returns whether they all tick now.
     */
    private static boolean holdTicking(ServerLevel level, AABB pad) {
        ChunkPos centre = new ChunkPos(BlockPos.containing(pad.getCenter()));
        level.getChunkSource().addRegionTicket(PAD_TICKET, centre, 3, centre);
        ChunkPos min = new ChunkPos(BlockPos.containing(pad.minX, 0, pad.minZ));
        ChunkPos max = new ChunkPos(BlockPos.containing(pad.maxX - 1, 0, pad.maxZ - 1));
        for (int x = min.x; x <= max.x; x++) {
            for (int z = min.z; z <= max.z; z++) {
                if (!level.getChunkSource().isPositionTicking(ChunkPos.asLong(x, z))) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Gives the chunk system's threads a moment on a busy machine while a wait polls. */
    private static void pause() {
        try {
            Thread.sleep(5);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** A pad a test builds on, in the level of the hall. */
    private record Built(ServerLevel level, AABB pad) {
    }

    /**
     * Stops a smoke test still running and removes the blocks of every pad a showcase test built on, while the chunks
     * are loaded, as other tests clear their areas: a GameTest server whose showroom stations were left to unload hung
     * in its unload pass ("Saving worlds"). Called from the batch's teardown, which runs after a failed or timed-out
     * test too. Returns how many pads it cleared.
     */
    static int clearBuilt() {
        int cleared = BUILT.size();
        if (cleared > 0) {
            SmokeTests.stop();
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (Built built : BUILT) {
            AABB pad = built.pad();
            for (int pass = 0; pass < 2; pass++) {
                for (int x = (int) pad.minX; x < (int) pad.maxX; x++) {
                    for (int z = (int) pad.minZ; z < (int) pad.maxZ; z++) {
                        for (int y = (int) pad.minY + 1; y < (int) pad.maxY; y++) {
                            pos.set(x, y, z);
                            Clearable.tryClear(built.level().getBlockEntity(pos));
                            built.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }
        BUILT.clear();
        return cleared;
    }

    /**
     * The batch teardown clears a pad whose test failed: a pad is registered, a block is placed on it, and the
     * environment's teardown (what the framework runs after a failed test as after a passing one) removes it.
     */
    private static void cleanup(GameTestHelper helper) {
        Showroom.Hall hall = Showroom.hall(helper.getLevel().getServer()).orElseThrow();
        ShowcaseStation station = Showcases.station(MaxtechStorage.id("core")).orElseThrow();
        Showroom.ensure(hall);
        AABB pad = Pads.bounds(hall.pad(station.id()).orElseThrow());
        BlockPos probe = BlockPos.containing(pad.minX + 1, pad.minY + 1, pad.minZ + 1);
        BUILT.add(new Built(hall.level(), pad));
        hall.level().setBlock(probe, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        StorageTestEnvironment.plain().teardown(helper.getLevel(), "");
        helper.assertTrue(hall.level().getBlockState(probe).isAir(), "teardown left the pad's block");
        helper.assertTrue(BUILT.isEmpty(), "teardown kept the pad");
        helper.succeed();
    }
}
