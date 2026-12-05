package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.VatCageBlockEntity;
import dev.silencebound.maxtech.farms.vat.VatPanel;
import dev.silencebound.maxtech.farms.vat.VatStatus;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The gel vat's hologram panel values ({@link VatPanel}) travel with the core block's update tag: a running vat's
 * values reach the tag, a vat that keeps its cadence sends nothing from one cycle to the next, and a change (a speed
 * card) sends them again.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class VatPanelGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.of("vat_panel_sent_on_change_not_per_cycle",
            VatPanelGameTests::sentOnChange);

    private VatPanelGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("vat_panel"),
                FarmsConfigEnvironment.alwaysSucceeds("vat_panel"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 3 * RollGameTests.cycle() + 200, 0, true)));
        }
    }

    /**
     * A cow vat once running: the tag holds the cow, Culturing, the class I cycle, its kills an hour and the phase of
     * the next roll; two rolls later nothing more was sent; a speed card sends the shorter cycle.
     */
    private static void sentOnChange(GameTestHelper helper) {
        RollGameTests.lab(helper, 100_000, 100_000);
        GelVat vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        VatCageBlockEntity cage = GameTestHelpers.getBlockEntity(helper, RollGameTests.VAT, VatCageBlockEntity.class);
        int cycle = RollGameTests.cycle();
        int[] sent = new int[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    VatPanel panel = sentPanel(helper, cage);
                    helper.assertValueEqual(panel.mob(), ResourceLocation.withDefaultNamespace("cow"), "the mob");
                    helper.assertValueEqual(panel.status(), VatStatus.RUNNING, "running");
                    helper.assertValueEqual(panel.danger(), 1, "class I");
                    helper.assertValueEqual(panel.cycleTicks(), cycle, "the cycle");
                    helper.assertTrue(panel.killsPerHour() > 0, "kills an hour");
                    helper.assertValueEqual(panel.phase(), Math.floorMod(vat.nextRoll(), (long) cycle), "the phase");
                    sent[0] = cage.updatesSent();
                }).thenWaitUntil(() -> helper.assertTrue(RollGameTests.rolls(helper).rolled() >= 2, "two rolls"))
                .thenExecute(() -> {
                    helper.assertValueEqual(cage.updatesSent(), sent[0], "nothing sent from cycle to cycle");
                    vat.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 2));
                }).thenWaitUntil(() -> helper.assertTrue(cage.updatesSent() > sent[0], "the change was sent"))
                .thenExecute(() -> helper.assertValueEqual(sentPanel(helper, cage).cycleTicks(),
                        cycle * 100 / FarmsServerConfig.upgradesSpeedPercent(2), "the shorter cycle"))
                .thenSucceed();
    }

    /** The panel as a client reads it from the core's update tag. */
    private static VatPanel sentPanel(GameTestHelper helper, VatCageBlockEntity cage) {
        CompoundTag tag = cage.getUpdateTag(helper.getLevel().registryAccess());
        helper.assertTrue(tag.contains("panel"), "the update tag carries the panel");
        return VatPanel.read(tag.getCompound("panel"));
    }
}
