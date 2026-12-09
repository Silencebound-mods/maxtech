package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.machine.HologramMode;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.rack.PlotStatus;
import dev.silencebound.maxtech.farms.rack.RackLook;
import dev.silencebound.maxtech.farms.rack.RackPanel;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilRackControllerBlockEntity;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlockEntity;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The soil rack's hologram (FM5 item 3d, part one): the controller sends its panel to clients only when something the
 * panel shows changed, and not from one cycle to the next of a plot that keeps its cadence; a plot that waits on the
 * medium shows an Idle marker and one stopped by a full output a Full marker; the display settings are saved, kept
 * across a reload and sent to clients, and a new rack's panels are on.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class SoilRackHologramGameTests {
    private static final ResourceLocation SMALL = MaxtechFarms.id("empty_7x5x4");
    private static final BlockPos CONTROLLER = new BlockPos(3, 1, 1);
    private static final BlockPos TRAY = new BlockPos(4, 1, 1);
    private static final String SUCCEED = "success.curve;success.maxPercent";
    private static final String SUCCEED_VALUES = "1=100;100";

    private record Test(Consumer<GameTestHelper> function, ResourceLocation structure, String options, String values) {
    }

    private static final Map<String, Test> TESTS = Map.of("soil_rack_hologram_sync_on_change",
            new Test(SoilRackHologramGameTests::syncOnChange, SMALL, SUCCEED, SUCCEED_VALUES),
            "soil_rack_hologram_full_marker",
            new Test(SoilRackHologramGameTests::fullMarker, SMALL, SUCCEED, SUCCEED_VALUES),
            "soil_rack_hologram_settings",
            new Test(SoilRackHologramGameTests::settings, SMALL, SUCCEED, SUCCEED_VALUES));

    private SoilRackHologramGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            Consumer<GameTestHelper> function = test.getValue().function();
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), () -> function);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            String name = test.getKey();
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(name),
                    new FarmsConfigEnvironment(name, test.getValue().options(), test.getValue().values()));
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, test.getValue().structure(),
                                    3 * SoilRackGameTests.cropCycle() + 200, 0, true)));
        }
    }

    /**
     * A running wheat plot sends one update when it starts and none over a whole cycle, a roll and the next cycle; a
     * second plot that waits for enriched medium sends exactly one more and shows an Idle marker; taking its plant out
     * sends one more and ends the marker.
     */
    private static void syncOnChange(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        SoilRackGameTests.rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        SoilRackControllerBlockEntity controller = SoilRackGameTests.controller(helper, CONTROLLER);
        int[] sent = new int[1];
        int[] built = new int[1];
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(hub.nextRoll() >= 0, "a cycle started");
            RackPanel panel = controller.look().serverPanel();
            helper.assertValueEqual(panel.running(), 1, "the plot runs in the panel");
            helper.assertValueEqual(panel.plotCount(), 1, "the plot count");
        }).thenExecute(() -> {
            sent[0] = controller.look().updatesSent();
            built[0] = controller.look().panelsBuilt();
            helper.assertTrue(sent[0] >= 1, "the panel was sent once the plot ran");
            helper.assertValueEqual(controller.look().serverPanel().marker(0), RackPanel.Marker.NONE,
                    "no marker for a running plot");
        }).thenIdle(SoilRackGameTests.cropCycle() + 20).thenExecute(() -> {
            helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "a cycle rolled meanwhile");
            helper.assertValueEqual(controller.look().updatesSent(), sent[0], "no update from cycle to cycle");
            helper.assertValueEqual(controller.look().panelsBuilt(), built[0], "no panel made from cycle to cycle");
            SoilTrayBlockEntity wart = SoilRackGameTests.withPlant(placeTray(helper, TRAY.east()), Blocks.NETHER_WART,
                    SpecimenKind.CROP);
            helper.assertTrue(wart.rack() != null || controller.plots().size() == 2, "the second plot joined");
        }).thenWaitUntil(() -> {
            RackPanel panel = controller.look().serverPanel();
            helper.assertValueEqual(panel.plotCount(), 2, "the second plot is in the panel");
            helper.assertValueEqual(panel.status(1), PlotStatus.NEEDS_ENRICHED, "the second plot's status");
        }).thenExecute(() -> {
            helper.assertTrue(controller.look().updatesSent() > sent[0], "the change was sent");
            RackPanel panel = controller.look().serverPanel();
            helper.assertValueEqual(panel.marker(1), RackPanel.Marker.IDLE, "the idle marker");
            helper.assertValueEqual(panel.idle(), 1, "one idle plot");
            helper.assertValueEqual(panel.running(), 1, "one running plot");
            sent[0] = controller.look().updatesSent();
        }).thenIdle(SoilRackGameTests.cropCycle() + 20).thenExecute(() -> {
            helper.assertValueEqual(controller.look().updatesSent(), sent[0], "no update while it stands");
            SoilRackGameTests.tray(helper, TRAY.east()).take();
        }).thenWaitUntil(() -> helper.assertValueEqual(controller.look().serverPanel().idle(), 0, "no idle"))
                .thenExecute(() -> helper.assertValueEqual(controller.look().updatesSent(), sent[0] + 1,
                        "one update for the change back"))
                .thenSucceed();
    }

    /** A hub with a full output stops the plot: a Full marker, counted as full, and it ends when room opens. */
    private static void fullMarker(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
            hub.storage().slots().set(slot, new ItemStack(Items.STONE, 64));
        }
        SoilRackGameTests.rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        SoilRackControllerBlockEntity controller = SoilRackGameTests.controller(helper, CONTROLLER);
        helper.startSequence().thenWaitUntil(() -> {
            RackPanel panel = controller.look().serverPanel();
            helper.assertValueEqual(panel.full(), 1, "one full plot");
            helper.assertValueEqual(panel.marker(0), RackPanel.Marker.FULL, "the full marker");
            helper.assertValueEqual(panel.running(), 0, "none running");
        }).thenExecute(() -> {
            try (Transaction transaction = Transaction.openRoot()) {
                for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.OUTPUT_FIRST + 2; slot++) {
                    hub.storage().itemHandler().extract(slot, ItemResource.of(Items.STONE), 64, transaction);
                }
                transaction.commit();
            }
        }).thenWaitUntil(() -> {
            RackPanel panel = controller.look().serverPanel();
            helper.assertValueEqual(panel.full(), 0, "no full plot after room opened");
            helper.assertValueEqual(panel.marker(0), RackPanel.Marker.NONE, "the marker ended");
        }).thenSucceed();
    }

    /**
     * A new rack's panels are on and always lit; other settings are saved, survive a reload, are sent in the update tag
     * a client reads, and make the controller worth keeping on its item.
     */
    private static void settings(GameTestHelper helper) {
        SoilRackGameTests.rackWith(helper, Blocks.WHEAT, SpecimenKind.CROP);
        SoilRackControllerBlockEntity controller = SoilRackGameTests.controller(helper, CONTROLLER);
        helper.assertValueEqual(controller.display(), RackLook.DEFAULT_DISPLAY, "a new rack's settings");
        helper.assertTrue(controller.display().hologram(), "panels on");
        helper.assertValueEqual(controller.display().mode(), HologramMode.ALWAYS, "always lit");
        helper.assertTrue(controller.isPristine(), "a new controller is pristine");
        MachineDisplay chosen = new MachineDisplay(false, HologramMode.LOOKED_AT, PanelSide.LEFT, false);
        controller.setDisplay(chosen);
        helper.assertFalse(controller.isPristine(), "settings are worth keeping");
        ServerLevel level = helper.getLevel();
        CompoundTag saved = controller.saveWithFullMetadata(level.registryAccess());
        controller.onChunkUnloaded();
        BlockEntity loaded = BlockEntity.loadStatic(controller.getBlockPos(), controller.getBlockState(), saved,
                level.registryAccess());
        if (!(loaded instanceof SoilRackControllerBlockEntity again)) {
            throw new GameTestAssertException("the controller did not load");
        }
        level.setBlockEntity(again);
        again.onLoad();
        helper.assertValueEqual(again.display(), chosen, "the settings after a reload");
        SoilRackControllerBlockEntity client = new SoilRackControllerBlockEntity(again.getBlockPos(),
                again.getBlockState());
        client.handleUpdateTag(again.getUpdateTag(level.registryAccess()), level.registryAccess());
        helper.assertValueEqual(client.display(), chosen, "the settings a client reads");
        helper.assertValueEqual(client.shownPanel(), again.look().serverPanel(), "the panel a client reads");
        helper.assertValueEqual(client.shownPanel().plotCount(), 1, "the client's plots");
        MachineDisplay back = RackLook.DEFAULT_DISPLAY;
        again.setDisplay(back);
        client.handleUpdateTag(again.getUpdateTag(level.registryAccess()), level.registryAccess());
        helper.assertValueEqual(client.display(), back, "the default sent again");
        helper.assertTrue(again.isPristine(), "pristine again");
        helper.succeed();
    }

    private static SoilTrayBlockEntity placeTray(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, SoilRackContent.SOIL_TRAY.get());
        return SoilRackGameTests.tray(helper, pos);
    }
}
