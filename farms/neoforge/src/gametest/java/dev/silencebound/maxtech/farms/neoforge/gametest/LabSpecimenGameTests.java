package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabPass;
import dev.silencebound.maxtech.farms.lab.LabSpecimen;
import dev.silencebound.maxtech.farms.lab.LabSpecimenFinders;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/**
 * Specimen blocks of another kind than the gel vat join the lab's one batched pass: a test-only kind (a lodestone
 * beside the tube, found by its own finder) rolls in the same pass as a cow vat and pays its own price, and
 * {@code limits.maxVatsPerLab} counts both kinds together in placement order (owner 2026-12-07).
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class LabSpecimenGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final BlockPos TUBE = new BlockPos(2, 1, 1);
    /** The test kind's block, beside the tube on the side no vat uses. */
    private static final BlockPos OTHER = new BlockPos(2, 1, 0);
    private static final long OTHER_NUTRIENT = 7;
    private static final long OTHER_MU = 3;
    private static final String SUCCEED = "success.curve;success.maxPercent";
    private static final String SUCCEED_VALUES = "1=100;100";

    private record Test(Consumer<GameTestHelper> function, String options, String values) {
    }

    private static final Map<String, Test> TESTS = Map.of("lab_specimen_kinds_one_pass",
            new Test(LabSpecimenGameTests::kindsOnePass, SUCCEED, SUCCEED_VALUES), "lab_specimen_limit_counts_kinds",
            new Test(LabSpecimenGameTests::limitCountsKinds, SUCCEED + ";limits.maxVatsPerLab", SUCCEED_VALUES + ";1"));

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
     * A cow vat and the test kind start their cycles in the same pass and roll in the same pass: the first pass that
     * rolls rolls both, puts beef and the test kind's diamond into the hub and pays both prices.
     */
    private static void kindsOnePass(GameTestHelper helper) {
        OtherKind other = otherKind(helper, -1);
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(lab(helper).vatCount(), 2, "specimen blocks in the lab"))
                .thenWaitUntil(() -> helper.assertTrue(RollGameTests.rolls(helper).rolled() > 0, "a pass rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 2L, "both kinds in the first pass");
                    helper.assertValueEqual(other.succeeded, 1, "the test kind's successes");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.DIAMOND), 1, "the test kind's drop");
                    helper.assertTrue(RollGameTests.count(hub, Items.BEEF) >= 1, "the cow's beef");
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - FarmsServerConfig.rollsNutrientPerRoll() - OTHER_NUTRIENT, "nutrient left");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - FarmsServerConfig.rollsMuPerRoll() - OTHER_MU,
                            "MU left");
                    LabSpecimenFinders.unregister(other.finder);
                }).thenSucceed();
    }

    /**
     * With at most one specimen block per lab, a test-kind block placed before the cow vat takes the only place: the
     * vat shows the lab full and never rolls, though it is the only gel vat.
     */
    private static void limitCountsKinds(GameTestHelper helper) {
        OtherKind other = otherKind(helper, 0);
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        GelVat vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(lab(helper).vatCount(), 2, "specimen blocks in the lab"))
                .thenWaitUntil(() -> helper.assertTrue(other.succeeded >= 1, "the test kind rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(VatStatus.of(vat), VatStatus.LAB_FULL, "the newer vat's state");
                    helper.assertTrue(lab(helper).isOverVatLimit(vat), "the vat is over the limit");
                    helper.assertFalse(lab(helper).isOverVatLimit(other), "the older block is within it");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.BEEF), 0, "beef of the refused vat");
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), (long) other.succeeded,
                            "only the test kind rolled");
                    LabSpecimenFinders.unregister(other.finder);
                }).thenSucceed();
    }

    /**
     * A lodestone at {@link #OTHER} and a test kind for it, found by a finder registered for that one position; placed
     * before the lab's tube, so the tube's first look finds it.
     */
    private static OtherKind otherKind(GameTestHelper helper, long placedAt) {
        helper.setBlock(OTHER, Blocks.LODESTONE);
        BlockPos at = helper.absolutePos(OTHER);
        OtherKind other = new OtherKind(placedAt < 0 ? helper.getLevel().getGameTime() : placedAt, at.asLong());
        LabSpecimenFinders.register(other.finder);
        return other;
    }

    private static LabNetwork lab(GameTestHelper helper) {
        LabNetwork lab = LabNetwork.at(helper.getLevel(), helper.absolutePos(TUBE)).orElse(null);
        if (lab == null) {
            throw new GameTestAssertException("no lab network at the tube");
        }
        return lab;
    }

    /**
     * A specimen kind that is always ready, cycles like a class I mob, costs {@link #OTHER_NUTRIENT} and
     * {@link #OTHER_MU}, always succeeds and drops one diamond.
     */
    private static final class OtherKind implements LabSpecimen {
        private final long placedAt;
        private final long pos;
        final LabSpecimenFinders.Finder finder;
        private @Nullable LabNetwork lab;
        private long nextRoll = -1;
        int succeeded;

        OtherKind(long placedAt, long pos) {
            this.placedAt = placedAt;
            this.pos = pos;
            this.finder = (level, at,
                    entity) -> at.asLong() == pos && level.getBlockState(at).is(Blocks.LODESTONE) ? this : null;
        }

        @Override
        public boolean isAlive() {
            return true;
        }

        @Override
        public long placedAt() {
            return placedAt;
        }

        @Override
        public long anchorPos() {
            return pos;
        }

        @Override
        public boolean isFreeFor(LabNetwork network) {
            LabNetwork current = lab;
            return current == null || current == network || !current.isAlive();
        }

        @Override
        public void setLab(LabNetwork network, boolean joined) {
            if (joined) {
                lab = network;
            } else if (lab == network) {
                lab = null;
            }
        }

        @Override
        public boolean readyToRoll(LabPass pass) {
            return true;
        }

        @Override
        public long nextRoll() {
            return nextRoll;
        }

        @Override
        public void setNextRoll(long gameTime) {
            nextRoll = Math.max(-1, gameTime);
        }

        @Override
        public boolean updateBoost(int fillPercent, int boostAbove, int normalBelow) {
            return false;
        }

        @Override
        public void refreshLook() {
        }

        @Override
        public int cycleTicks(LabPass pass) {
            return Math.max(RollGameTests.cycle(), pass.floorTicks());
        }

        @Override
        public boolean quote(LabPass pass) {
            pass.quote(OTHER_NUTRIENT, OTHER_MU);
            return true;
        }

        @Override
        public int successChance(LabPass pass) {
            return SuccessCurve.CERTAIN;
        }

        @Override
        public void succeed(LabPass pass) {
            pass.drop(new ItemStack(Items.DIAMOND));
            succeeded++;
        }
    }
}
