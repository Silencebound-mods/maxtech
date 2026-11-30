package dev.silencebound.maxtech.lib.neoforge.gametest;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.energy.EnergyScheduler;
import dev.silencebound.maxtech.lib.api.network.NetworkManager;
import dev.silencebound.maxtech.lib.api.schedule.TaskGroup;
import dev.silencebound.maxtech.lib.api.schedule.TaskScheduler;
import dev.silencebound.maxtech.lib.conduit.ConduitAttachments;
import dev.silencebound.maxtech.lib.energy.LevelEnergy;
import dev.silencebound.maxtech.lib.level.LevelState;
import dev.silencebound.maxtech.lib.machine.MachineTasks;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.lib.schedule.LevelTasks;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.transfer.PortRegistry;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Lib's per-level state ({@link LevelState}) follows a level's lifetime: a real {@code LevelEvent.Unload} for the
 * Nether drops what every user kept for it, closes its groups and leaves the test's own level alone, and the next use
 * makes new state. Uses the Nether, which no other test touches, and runs in its own batch.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class LevelStateGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechLib.id("empty_1x1x1");
    private static final String UNLOAD = "level_state_unload_drops_and_remakes";

    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, GameTestRegistries.TEST_FUNCTION);

    static {
        FUNCTIONS.register(UNLOAD, () -> LevelStateGameTests::unloadDropsAndRemakes);
    }

    private LevelStateGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        ResourceLocation id = MaxtechLib.id(UNLOAD);
        event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                new TestData<>(event.registerEnvironment(id), STRUCTURE, 20, 0, true)));
    }

    private static void unloadDropsAndRemakes(GameTestHelper helper) {
        ServerLevel own = helper.getLevel();
        ServerLevel nether = own.getServer().getLevel(Level.NETHER);
        if (nether == null) {
            helper.fail("the test server has no Nether");
            return;
        }
        TaskScheduler ownTasks = LevelTasks.of(own);
        TaskScheduler tasks = LevelTasks.of(nether);
        EnergyScheduler energy = LevelEnergy.of(nether);
        NetworkManager network = NetworkManager.get(nether);
        TaskGroup portGroup = PortRegistry.group(nether);
        TaskGroup machineGroup = MachineTasks.group(nether);
        // x = 0 sits on a chunk border, so the conduit is listed under the chunk across it.
        ConduitAttachments.track(nether, new BlockPos(0, 64, 5));
        helper.assertTrue(LevelState.tracks(nether) && PortRegistry.tracks(nether), "the Nether has no state");

        NeoForge.EVENT_BUS.post(new LevelEvent.Unload(nether));

        helper.assertFalse(LevelState.tracks(nether), "the unloaded Nether keeps state");
        helper.assertFalse(PortRegistry.tracks(nether), "the port registry keeps the unloaded Nether");
        helper.assertTrue(portGroup.isClosed(), "the transfer group of the unloaded Nether is open");
        helper.assertTrue(machineGroup.isClosed(), "the machine group of the unloaded Nether is open");
        helper.assertTrue(LevelState.tracks(own) && LevelTasks.of(own) == ownTasks,
                "unloading the Nether dropped the test level's state");

        helper.assertTrue(NetworkManager.get(nether) != network, "the network manager survived the unload");
        helper.assertTrue(LevelTasks.of(nether) != tasks, "the task scheduler survived the unload");
        helper.assertTrue(LevelEnergy.of(nether) != energy, "the energy scheduler survived the unload");
        TaskGroup newPortGroup = PortRegistry.group(nether);
        TaskGroup newMachineGroup = MachineTasks.group(nether);
        helper.assertTrue(newPortGroup != portGroup && !newPortGroup.isClosed(), "no new transfer group");
        helper.assertTrue(newMachineGroup != machineGroup && !newMachineGroup.isClosed(), "no new machine group");
        helper.succeed();
    }
}
