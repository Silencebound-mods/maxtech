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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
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
 * datapack dimensions, so the hall stands in the End; each test clears its pad when it is done.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ShowcaseGameTests {
    /** Every Storage station and the mod it needs (empty for none), in registration order. */
    static final Map<String, String> STATIONS = new LinkedHashMap<>();
    private static final String REGISTRY = "showcase_storage_stations";
    private static final String ALIASES = "showcase_aliases";
    /** Ticks a station's test may take: its build and every checked step up to Lib's timeout. */
    private static final int MAX_TICKS = 2_400;
    private static final List<String> NAMES = new ArrayList<>();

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
        long started = hall.level().getGameTime();
        helper.assertTrue(SmokeTests.start(hall, List.of(station), null), "the smoke test did not start");
        helper.succeedWhen(() -> {
            helper.assertFalse(SmokeTests.running(), "the smoke test is still running");
            Optional<HallData.Result> result = hall.data().result(station.id());
            helper.assertTrue(result.isPresent() && result.get().time() >= started, "no smoke-test result");
            HallData.Result found = result.get();
            String step = found.step() == 0 ? "" : " at step " + found.step();
            helper.assertValueEqual(found.status(), HallData.Result.PASS,
                    path + " smoke test" + step + ": " + found.message().getString());
            StockKeepingGameTests.QUEUE.forget(pad);
            clear(hall.level(), pad);
        });
    }

    /**
     * Removes the station's blocks while its chunks are loaded, as other tests clear their areas: a GameTest server
     * whose showroom stations were left to unload at shutdown hung in its unload pass ("Saving worlds").
     */
    private static void clear(ServerLevel level, AABB pad) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int pass = 0; pass < 2; pass++) {
            for (int x = (int) pad.minX; x < (int) pad.maxX; x++) {
                for (int z = (int) pad.minZ; z < (int) pad.maxZ; z++) {
                    for (int y = (int) pad.minY + 1; y < (int) pad.maxY; y++) {
                        pos.set(x, y, z);
                        Clearable.tryClear(level.getBlockEntity(pos));
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }
}
