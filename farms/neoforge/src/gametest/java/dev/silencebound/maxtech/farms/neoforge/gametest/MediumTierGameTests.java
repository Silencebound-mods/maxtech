package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.mixer.MixerBlockEntity;
import dev.silencebound.maxtech.farms.mixer.MixerNumbers;
import dev.silencebound.maxtech.farms.nutrient.CanisterItem;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.lib.api.energy.EnergyEndpoint;
import dev.silencebound.maxtech.lib.api.energy.EnergyNetwork;
import dev.silencebound.maxtech.lib.api.energy.EnergyNetworks;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.access.ItemAccess;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/**
 * The enriched and the advanced medium: the mixer makes each from water and its dimension's additive on the tier's own
 * numbers, the lab hub's tank holds one medium and reports its tier, and canisters carry every tier.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class MediumTierGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final BlockPos MIXER = new BlockPos(1, 1, 1);
    private static final BlockPos HUB = new BlockPos(3, 1, 1);
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("medium_enriched_magma_cream",
                    helper -> mixes(helper, Items.MAGMA_CREAM, MediumTier.ENRICHED, 200)),
            Map.entry("medium_enriched_nether_wart",
                    helper -> mixes(helper, Items.NETHER_WART, MediumTier.ENRICHED, 200)),
            Map.entry("medium_advanced_chorus_fruit",
                    helper -> mixes(helper, Items.CHORUS_FRUIT, MediumTier.ADVANCED, 400)),
            Map.entry("medium_tier_numbers", MediumTierGameTests::tierNumbers),
            Map.entry("medium_hub_holds_one_tier", MediumTierGameTests::hubHoldsOneTier),
            Map.entry("medium_canister_round_trip", MediumTierGameTests::canisterRoundTrip));

    private MediumTierGameTests() {
    }

    /** The test functions, registered on the mod bus; the GameTest source set only exists in dev runs. */
    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                    MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("medium_tier"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(ResourceKey.create(
                            dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(name)), new TestData<>(environment, STRUCTURE, 800, 0, true)));
        }
    }

    /** Water and one {@code additive} make 1000 mB of {@code tier}'s medium, not before {@code ticks} are over. */
    private static void mixes(GameTestHelper helper, Item additive, MediumTier tier, int ticks) {
        MixerBlockEntity mixer = mixer(helper);
        power(helper, mixer);
        mixer.water().set(FluidKey.of(Fluids.WATER), 1000);
        mixer.slots().set(MixerBlockEntity.INPUT, new ItemStack(additive, 2));
        helper.startSequence().thenExecuteAfter(ticks - 20, () -> {
            helper.assertValueEqual(mixer.medium().amount(), 0L, "medium before the run ends");
        }).thenWaitUntil(() -> helper.assertValueEqual(mixer.medium().amount(), 1000L, "medium after one run"))
                .thenExecute(() -> {
                    Fluid made = mixer.medium().resource().orElseThrow().fluid();
                    helper.assertValueEqual(MediumTier.of(made), Optional.of(tier), "tier of the medium made");
                    helper.assertValueEqual(mixer.water().amount(), 0L, "water used");
                    helper.assertValueEqual(mixer.slots().stack(MixerBlockEntity.INPUT).getCount(), 1,
                            "one additive used");
                }).thenSucceed();
    }

    /** Each tier takes its own numbers from the config: the basic ones do not leak into the enriched run. */
    private static void tierNumbers(GameTestHelper helper) {
        MixerBlockEntity mixer = mixer(helper);
        mixer.useNumbers(tier -> tier == MediumTier.ENRICHED
                ? new MixerNumbers(2, 500, 250, 30, 10)
                : new MixerNumbers(1, 1000, 1000, 100, 10));
        power(helper, mixer);
        mixer.water().set(FluidKey.of(Fluids.WATER), 1000);
        mixer.slots().set(MixerBlockEntity.INPUT, new ItemStack(Items.MAGMA_CREAM, 3));
        helper.startSequence().thenWaitUntil(() -> helper.assertValueEqual(mixer.medium().amount(), 250L, "medium"))
                .thenExecute(() -> {
                    helper.assertValueEqual(mixer.water().amount(), 500L, "water used");
                    helper.assertValueEqual(mixer.slots().stack(MixerBlockEntity.INPUT).getCount(), 1,
                            "additives used");
                }).thenSucceed();
    }

    /** The hub's tank holds one medium: another tier is refused until it is empty; the tier is readable. */
    private static void hubHoldsOneTier(GameTestHelper helper) {
        LabHubBlockEntity hub = hub(helper);
        ResourceHandler<FluidResource> handler = hub.storage().fluidHandler();
        helper.assertValueEqual(hub.storage().mediumTier(), Optional.empty(), "tier of an empty tank");
        FluidResource enriched = FluidResource.of(NutrientFluids.ENRICHED_SOURCE.get());
        FluidResource advanced = FluidResource.of(NutrientFluids.ADVANCED_SOURCE.get());
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(handler.insert(enriched, 1000, transaction), 1000, "enriched into an empty tank");
            transaction.commit();
        }
        helper.assertValueEqual(hub.storage().mediumTier(), Optional.of(MediumTier.ENRICHED), "tier");
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(handler.insert(advanced, 1000, transaction), 0, "advanced into enriched");
            helper.assertValueEqual(
                    handler.insert(FluidResource.of(NutrientFluids.BASIC_SOURCE.get()), 1000, transaction), 0,
                    "basic into enriched");
            helper.assertValueEqual(handler.insert(enriched, 500, transaction), 500, "more enriched");
        }
        helper.assertValueEqual(hub.storage().tank().amount(), 1000L, "aborted inserts leave the tank");
        hub.storage().tank().set(FluidKey.of(NutrientFluids.ADVANCED_SOURCE.get()), 100);
        helper.assertValueEqual(hub.storage().mediumTier(), Optional.of(MediumTier.ADVANCED), "advanced tier");
        helper.succeed();
    }

    /** A canister takes each tier, gives it back and is a fresh canister again; nothing is gained or lost. */
    private static void canisterRoundTrip(GameTestHelper helper) {
        LabHubBlockEntity hub = hub(helper);
        for (Fluid fluid : new Fluid[]{NutrientFluids.ENRICHED_SOURCE.get(), NutrientFluids.ADVANCED_SOURCE.get()}) {
            ItemStack canister = new ItemStack(FarmsContent.CANISTER_MEDIUM.get());
            ResourceHandler<FluidResource> handler = required(
                    canister.getCapability(Capabilities.Fluid.ITEM, ItemAccess.forStack(canister)));
            FluidResource resource = FluidResource.of(fluid);
            try (Transaction transaction = Transaction.openRoot()) {
                helper.assertValueEqual(handler.insert(resource, 1500, transaction), 1500, "into the canister");
                transaction.commit();
            }
            helper.assertValueEqual(CanisterItem.content(canister).getAmount(), 1500, "canister content");
            hub.storage().tank().clear();
            try (Transaction transaction = Transaction.openRoot()) {
                int moved = handler.extract(resource, 1500, transaction);
                helper.assertValueEqual(hub.storage().fluidHandler().insert(resource, moved, transaction), 1500,
                        "into the hub");
                transaction.commit();
            }
            helper.assertValueEqual(hub.storage().tank().amount(), 1500L, "medium in the hub");
            helper.assertTrue(CanisterItem.content(canister).isEmpty(), "canister empty");
            hub.storage().tank().clear();
        }
        helper.succeed();
    }

    private static <T> T required(@Nullable T value) {
        if (value == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("missing capability");
        }
        return value;
    }

    private static MixerBlockEntity mixer(GameTestHelper helper) {
        helper.setBlock(MIXER, FarmsContent.MIXER.get());
        return dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper, MIXER,
                MixerBlockEntity.class);
    }

    private static LabHubBlockEntity hub(GameTestHelper helper) {
        helper.setBlock(HUB, FarmsContent.LAB_HUB.get());
        return dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper, HUB,
                LabHubBlockEntity.class);
    }

    private static void power(GameTestHelper helper, MixerBlockEntity mixer) {
        EnergyEndpoint producer = EnergyEndpoint.producer();
        EnergyNetwork network = EnergyNetworks.of(helper.getLevel()).createNetwork();
        network.add(producer);
        network.add(mixer.energy());
        producer.setSupply(100);
    }
}
