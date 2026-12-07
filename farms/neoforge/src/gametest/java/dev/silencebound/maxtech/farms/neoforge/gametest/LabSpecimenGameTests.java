package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.VatStatus;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Gel vats and mineral vats in one lab (owner 2026-12-07): both kinds roll in the same batched pass, each at its own
 * price; {@code limits.maxVatsPerLab} counts both kinds together in placement order; and a lab short of nutrient pays
 * its due specimens in placement order across kinds, whichever kind is older.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class LabSpecimenGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final BlockPos TUBE = new BlockPos(2, 1, 1);
    /** The mineral vat, beside the tube on the side no gel vat uses. */
    private static final BlockPos MINERAL = new BlockPos(2, 1, 0);
    private static final long MINERAL_NUTRIENT = 7;
    private static final long MINERAL_MU = 3;
    /** Same cycles for both kinds, so they fall due in the same pass; a cheap mineral cycle. */
    private static final String OPTIONS = "success.curve;success.maxPercent;rolls.cycleTicksI;minerals.cycleTicks"
            + ";minerals.nutrientPerCycle;minerals.muPerCycle";
    private static final String VALUES = "1=100;100;400;400;" + MINERAL_NUTRIENT + ";" + MINERAL_MU;

    private record Test(Consumer<GameTestHelper> function, String options, String values) {
    }

    private static final Map<String, Test> TESTS = Map.of("lab_specimen_kinds_one_pass",
            new Test(LabSpecimenGameTests::kindsOnePass, OPTIONS, VALUES), "lab_specimen_limit_counts_kinds",
            new Test(LabSpecimenGameTests::limitCountsKinds, OPTIONS + ";limits.maxVatsPerLab", VALUES + ";1"),
            "lab_specimen_pay_order_mineral_first", new Test(helper -> payOrder(helper, true), OPTIONS, VALUES),
            "lab_specimen_pay_order_gel_first", new Test(helper -> payOrder(helper, false), OPTIONS, VALUES));

    private LabSpecimenGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            Consumer<GameTestHelper> function = test.getValue().function();
            event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                    MaxtechFarms.id(test.getKey()), () -> function);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            String name = test.getKey();
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(name),
                    new FarmsConfigEnvironment(name, test.getValue().options(), test.getValue().values()));
            event.registerTest(MaxtechFarms.id(name), new FunctionGameTestInstance(
                    ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(name)),
                    new TestData<>(environment, STRUCTURE, 3 * RollGameTests.cycle() + 200, 0, true)));
        }
    }

    /**
     * A cow vat and a phosphorite culture start their cycles in the same pass and roll in the same pass: the first pass
     * that rolls rolls both, puts beef and phosphorite into the hub and pays both prices.
     */
    private static void kindsOnePass(GameTestHelper helper) {
        RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        MineralVatGameTests.mineralVat(helper, MINERAL, MineralBed.PHOSPHORITE);
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        helper.startSequence()
                .thenWaitUntil(
                        () -> helper.assertValueEqual(lab(helper).specimenCount(), 2, "specimen blocks in the lab"))
                .thenWaitUntil(() -> helper.assertTrue(RollGameTests.rolls(helper).rolled() > 0, "a pass rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 2L, "both kinds in the first pass");
                    helper.assertTrue(RollGameTests.count(hub, MaterialContent.PHOSPHORITE.get()) >= 1,
                            "the culture's phosphorite");
                    helper.assertTrue(RollGameTests.count(hub, Items.BEEF) >= 1, "the cow's beef");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - FarmsServerConfig.rollsNutrientPerRoll() - MINERAL_NUTRIENT, "nutrient left");
                    helper.assertValueEqual(hub.energy().stored(),
                            5000 - FarmsServerConfig.rollsMuPerRoll() - MINERAL_MU, "MU left");
                }).thenSucceed();
    }

    /**
     * With at most one specimen block per lab, a mineral vat placed before the cow vat takes the only place: the gel
     * vat shows the lab full and never rolls, though it is the only gel vat.
     */
    private static void limitCountsKinds(GameTestHelper helper) {
        GelVat vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        MineralVatBlockEntity mineral = MineralVatGameTests.mineralVat(helper, MINERAL, MineralBed.PHOSPHORITE);
        mineral.setPlacedAt(0);
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        helper.startSequence()
                .thenWaitUntil(
                        () -> helper.assertValueEqual(lab(helper).specimenCount(), 2, "specimen blocks in the lab"))
                .thenWaitUntil(() -> helper.assertTrue(RollGameTests.rolls(helper).rolled() >= 1, "a pass rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(VatStatus.of(vat), VatStatus.LAB_FULL, "the newer vat's state");
                    helper.assertTrue(lab(helper).isOverVatLimit(vat), "the gel vat is over the limit");
                    helper.assertFalse(lab(helper).isOverVatLimit(mineral), "the older block is within it");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.BEEF), 0, "beef of the refused vat");
                    helper.assertTrue(RollGameTests.count(hub, MaterialContent.PHOSPHORITE.get()) >= 1,
                            "the mineral vat rolled");
                }).thenSucceed();
    }

    /**
     * A hub with nutrient for one cow cycle only, a cow vat and a mineral vat due in the same pass: the older of the
     * two pays and rolls, whatever its kind, and the newer waits. The cow costs all the nutrient, the mineral less, so
     * either one alone fits and both do not.
     */
    private static void payOrder(GameTestHelper helper, boolean mineralFirst) {
        RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        MineralVatBlockEntity mineral = MineralVatGameTests.mineralVat(helper, MINERAL, MineralBed.PHOSPHORITE);
        long now = helper.getLevel().getGameTime();
        mineral.setPlacedAt(mineralFirst ? now - 100 : now + 100);
        long nutrient = FarmsServerConfig.rollsNutrientPerRoll();
        LabHubBlockEntity hub = RollGameTests.lab(helper, nutrient, 5000);
        helper.startSequence()
                .thenWaitUntil(
                        () -> helper.assertValueEqual(lab(helper).specimenCount(), 2, "specimen blocks in the lab"))
                .thenWaitUntil(() -> helper.assertTrue(RollGameTests.rolls(helper).rolled() > 0, "a pass rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one specimen paid");
                    int phosphorite = RollGameTests.count(hub, MaterialContent.PHOSPHORITE.get());
                    int beef = RollGameTests.count(hub, Items.BEEF);
                    if (mineralFirst) {
                        helper.assertTrue(phosphorite >= 1, "the older mineral vat rolled");
                        helper.assertValueEqual(beef, 0, "beef of the newer gel vat");
                        helper.assertValueEqual(hub.storage().tank().amount(), nutrient - MINERAL_NUTRIENT,
                                "nutrient left");
                    } else {
                        helper.assertTrue(beef >= 1, "the older gel vat rolled");
                        helper.assertValueEqual(phosphorite, 0, "phosphorite of the newer mineral vat");
                        helper.assertValueEqual(hub.storage().tank().amount(), 0L, "nutrient left");
                    }
                }).thenSucceed();
    }

    private static LabNetwork lab(GameTestHelper helper) {
        LabNetwork lab = LabNetwork.at(helper.getLevel(), helper.absolutePos(TUBE)).orElse(null);
        if (lab == null) {
            throw new GameTestAssertException("no lab network at the tube");
        }
        return lab;
    }
}
