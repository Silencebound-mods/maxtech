package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.material.MaterialContent;
import dev.silencebound.maxtech.farms.mixer.MixerBlockEntity;
import dev.silencebound.maxtech.farms.mixer.MixerNumbers;
import dev.silencebound.maxtech.farms.mixer.MixerRecipes;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.lib.api.energy.EnergyEndpoint;
import dev.silencebound.maxtech.lib.api.energy.EnergyNetwork;
import dev.silencebound.maxtech.lib.api.energy.EnergyNetworks;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipe;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.access.ItemAccess;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/**
 * Nucleotide gel: the mixer makes it from nucleotide mix and water with the config's gel numbers, canisters hold it but
 * still refuse other fluids, and the mix's crafting recipe and the mixer's gel recipe are in the data.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class NucleotideGelGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final BlockPos MIXER = new BlockPos(1, 1, 1);
    private static final BlockPos HUB = new BlockPos(3, 1, 1);
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("nucleotide_gel_mixer_config_numbers", NucleotideGelGameTests::mixerConfigNumbers),
            Map.entry("nucleotide_gel_canister", NucleotideGelGameTests::canister),
            Map.entry("nucleotide_gel_mixer_recipe", NucleotideGelGameTests::mixerRecipe),
            Map.entry("nucleotide_gel_mix_crafting", NucleotideGelGameTests::mixCrafting));

    private NucleotideGelGameTests() {
    }

    /** The test functions, registered on the mod bus; the GameTest source set only exists in dev runs. */
    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("nucleotide_gel"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 400, 0, true)));
        }
    }

    /**
     * The gel run takes the gel numbers, not the medium's: 2 mix and 300 mB water make 250 mB gel in 30 ticks, while
     * the basic numbers would make 1000 mB from one item.
     */
    private static void mixerConfigNumbers(GameTestHelper helper) {
        helper.setBlock(MIXER, FarmsContent.MIXER.get());
        MixerBlockEntity mixer = GameTestHelpers.getBlockEntity(helper, MIXER, MixerBlockEntity.class);
        mixer.useNumbers(tier -> new MixerNumbers(1, 100, 1000, 5, 1));
        mixer.useGelNumbers(() -> new MixerNumbers(2, 300, 250, 30, 10));
        EnergyEndpoint producer = EnergyEndpoint.producer();
        EnergyNetwork network = EnergyNetworks.of(helper.getLevel()).createNetwork();
        network.add(producer);
        network.add(mixer.energy());
        producer.setSupply(100);
        mixer.water().set(FluidKey.of(Fluids.WATER), 1000);
        mixer.slots().set(MixerBlockEntity.INPUT, new ItemStack(NutrientFluids.NUCLEOTIDE_MIX.get(), 3));
        helper.startSequence().thenExecuteAfter(20, () -> {
            helper.assertValueEqual(mixer.medium().amount(), 0L, "gel before the 30 ticks are over");
        }).thenWaitUntil(() -> helper.assertValueEqual(mixer.medium().amount(), 250L, "gel after one run"))
                .thenExecute(() -> {
                    helper.assertTrue(mixer.medium().resource().equals(Optional.of(gel())), "the tank holds gel");
                    helper.assertValueEqual(mixer.water().amount(), 700L, "water used");
                    helper.assertValueEqual(mixer.slots().stack(MixerBlockEntity.INPUT).getCount(), 1, "mix used");
                }).thenSucceed();
    }

    /**
     * A canister takes gel, then nothing else; an empty one still refuses water and lava. The lab hub's tank stays
     * medium only.
     */
    private static void canister(GameTestHelper helper) {
        ItemStack empty = new ItemStack(FarmsContent.CANISTER_SMALL.get());
        ResourceHandler<FluidResource> fresh = required(
                empty.getCapability(Capabilities.Fluid.ITEM, ItemAccess.forStack(empty)));
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(fresh.insert(FluidResource.of(Fluids.WATER), 500, transaction), 0, "water");
            helper.assertValueEqual(fresh.insert(FluidResource.of(Fluids.LAVA), 500, transaction), 0, "lava");
        }
        ItemStack canister = new ItemStack(FarmsContent.CANISTER_SMALL.get());
        ResourceHandler<FluidResource> handler = required(
                canister.getCapability(Capabilities.Fluid.ITEM, ItemAccess.forStack(canister)));
        int capacity = FarmsServerConfig.canisterSmallMb();
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(
                    handler.insert(FluidResource.of(NutrientFluids.GEL_SOURCE.get()), capacity + 100, transaction),
                    capacity, "gel up to the capacity");
            transaction.commit();
        }
        ResourceHandler<FluidResource> filled = required(
                canister.getCapability(Capabilities.Fluid.ITEM, ItemAccess.forStack(canister)));
        helper.assertValueEqual(filled.getAmountAsLong(0), (long) capacity, "gel kept");
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(
                    filled.extract(0, FluidResource.of(NutrientFluids.GEL_SOURCE.get()), 100, transaction), 100,
                    "gel comes out");
        }
        ItemStack half = new ItemStack(FarmsContent.CANISTER_SMALL.get());
        ResourceHandler<FluidResource> mixed = required(
                half.getCapability(Capabilities.Fluid.ITEM, ItemAccess.forStack(half)));
        try (Transaction transaction = Transaction.openRoot()) {
            mixed.insert(FluidResource.of(NutrientFluids.GEL_SOURCE.get()), 100, transaction);
            helper.assertValueEqual(mixed.insert(FluidResource.of(NutrientFluids.BASIC_SOURCE.get()), 100, transaction),
                    0, "no medium on top of gel");
        }
        helper.setBlock(HUB, FarmsContent.LAB_HUB.get());
        LabHubBlockEntity hub = GameTestHelpers.getBlockEntity(helper, HUB, LabHubBlockEntity.class);
        helper.assertFalse(hub.storage().tank().accepts(gel()), "the hub's medium tank takes no gel");
        helper.succeed();
    }

    /**
     * The mixer's gel recipe: nucleotide mix and water make gel, and its generated numbers are the preset's gel
     * numbers.
     */
    private static void mixerRecipe(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Optional<RecipeHolder<?>> holder = level.getRecipeManager().byKey(MaxtechFarms.id("mixer/nucleotide_gel"));
        if (holder.isEmpty() || !(holder.get().value() instanceof MachineRecipe recipe)) {
            throw new GameTestAssertException("no mixer recipe maxtech_farms:mixer/nucleotide_gel");
        }
        helper.assertTrue(recipe.type().equals(MixerRecipes.TYPE), "a mixer recipe");
        helper.assertTrue(
                recipe.inputs().getFirst().ingredient().test(new ItemStack(NutrientFluids.NUCLEOTIDE_MIX.get())),
                "takes nucleotide mix");
        helper.assertTrue(recipe.tankOutputs().getFirst().resource().as(ResourceTypes.FLUID).equals(Optional.of(gel())),
                "makes gel");
        helper.assertTrue(
                MixerRecipes.takes(level.getRecipeManager(), new ItemStack(NutrientFluids.NUCLEOTIDE_MIX.get())),
                "the mixer's slot takes the mix");
        MixerNumbers numbers = FarmsServerConfig.mixerGelNumbers();
        helper.assertValueEqual(recipe.inputs().getFirst().count(), numbers.items(), "mix count");
        helper.assertValueEqual(recipe.tankInputs().getFirst().amount(), (long) numbers.waterMb(), "water");
        helper.assertValueEqual(recipe.tankOutputs().getFirst().amount(), (long) numbers.mediumMb(), "gel");
        helper.assertValueEqual(recipe.duration(), numbers.durationTicks(), "ticks");
        helper.assertValueEqual(recipe.energyPerTick(), numbers.muPerTick(), "MU per tick");
        helper.succeed();
    }

    /** Biomass and phosphorite craft into one nucleotide mix; gel itself has no crafting recipe. */
    private static void mixCrafting(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CraftingInput input = CraftingInput.of(2, 1, List.of(new ItemStack(BioForgeContent.BIOMASS.get()),
                new ItemStack(MaterialContent.PHOSPHORITE.get())));
        var found = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level);
        helper.assertTrue(found.isPresent(), "a recipe for biomass and phosphorite");
        ItemStack result = found.get().value().assemble(input, level.registryAccess());
        helper.assertTrue(result.is(NutrientFluids.NUCLEOTIDE_MIX.get()) && result.getCount() == 1,
                "one nucleotide mix, got " + result);
        CraftingInput biomassAlone = CraftingInput.of(1, 1, List.of(new ItemStack(BioForgeContent.BIOMASS.get())));
        helper.assertTrue(level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, biomassAlone, level).isEmpty(),
                "biomass alone makes no mix");
        for (RecipeHolder<?> recipe : level.getRecipeManager().getRecipes()) {
            if (recipe.value().getType().equals(RecipeType.CRAFTING)) {
                helper.assertFalse(
                        recipe.value().getResultItem(level.registryAccess()).is(NutrientFluids.GEL_BUCKET.get()),
                        "no crafting recipe for gel: " + recipe.id());
            }
        }
        helper.succeed();
    }

    private static FluidKey gel() {
        return FluidKey.of(NutrientFluids.GEL_SOURCE.get());
    }

    private static <T> T required(@Nullable T value) {
        if (value == null) {
            throw new GameTestAssertException("missing capability");
        }
        return value;
    }
}
