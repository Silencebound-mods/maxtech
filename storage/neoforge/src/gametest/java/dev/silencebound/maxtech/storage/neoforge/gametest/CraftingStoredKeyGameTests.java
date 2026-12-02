package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternProvider;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternContent;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternItem;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.plan.PlanTree;
import dev.silencebound.maxtech.storage.crafting.provider.CraftingDispatcher;
import dev.silencebound.maxtech.storage.crafting.provider.DispatchStrategy;
import dev.silencebound.maxtech.storage.crafting.provider.LockMode;
import dev.silencebound.maxtech.storage.crafting.provider.PatternProviderBlock;
import dev.silencebound.maxtech.storage.crafting.provider.PatternProviderBlockEntity;
import dev.silencebound.maxtech.storage.crafting.provider.ProviderContent;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.save.KeptValue;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.jspecify.annotations.Nullable;

/**
 * Autocrafting on Lib's stored keys (ADR-0017, StoredKey part c1): encoded patterns and pattern provider saves written
 * with stack keys load unchanged; the planner plans item and fluid recipes on the network's interned keys; energy and
 * keys of a kind no mod registers are never in a pattern and never planned; the api's stack key overloads still work.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CraftingStoredKeyGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_16x12x16");
    private static final List<String> NAMES = new ArrayList<>();
    private static final String MISSING_KIND = "maxtech_missing:essence";
    private static final StoredKey<ItemKey> STICK = StorageKeys.of(ItemKey.of(Items.STICK));
    private static final StoredKey<ItemKey> PLANKS = StorageKeys.of(ItemKey.of(Items.OAK_PLANKS));
    private static final StoredKey<ItemKey> BIRCH_LOG = StorageKeys.of(ItemKey.of(Items.BIRCH_LOG));
    private static final StoredKey<ItemKey> OAK_LOG = StorageKeys.of(ItemKey.of(Items.OAK_LOG));
    private static final StoredKey<ItemKey> ICE = StorageKeys.of(ItemKey.of(Items.ICE));
    private static final StoredKey<ItemKey> DIRT = StorageKeys.of(ItemKey.of(Items.DIRT));
    private static final StoredKey<ItemKey> MUD = StorageKeys.of(ItemKey.of(Items.MUD));
    private static final StoredKey<FluidKey> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));
    private static final StoredKey<ItemKey> RAW_IRON = StorageKeys.of(ItemKey.of(Items.RAW_IRON));
    private static final StoredKey<ItemKey> IRON = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));
    private static final StoredKey<ItemKey> SHEARS = StorageKeys.of(ItemKey.of(Items.SHEARS));
    private static final StoredKey<ItemKey> GOLD = StorageKeys.of(ItemKey.of(Items.GOLD_INGOT));

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        CraftingTestContent.init();
        ProviderTestContent.init();
        CatalystTestContent.init();
        register("kindkey_crafting_old_pattern_loads", CraftingStoredKeyGameTests::oldPatternLoads);
        register("kindkey_crafting_old_provider_loads", CraftingStoredKeyGameTests::oldProviderLoads);
        register("kindkey_crafting_provider_save_order", CraftingStoredKeyGameTests::providerSaveOrder);
        register("kindkey_crafting_plans_items_and_fluids", CraftingStoredKeyGameTests::plansItemsAndFluids);
        register("kindkey_crafting_energy_unknown_never_planned", CraftingStoredKeyGameTests::neverPlanned);
        register("kindkey_crafting_stack_key_overloads", CraftingStoredKeyGameTests::stackKeyOverloads);
        register("kindkey_crafting_old_push_provider", CraftingStoredKeyGameTests::oldPushProvider);
        register("kindkey_crafting_dispatch_fluid", CraftingStoredKeyGameTests::dispatchFluid);
    }

    private CraftingStoredKeyGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("crafting_kindkey"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 300);
        }
    }

    // ---- helpers

    private static PatternInput in(PatternIngredient ingredient, long amount, boolean returned) {
        return new PatternInput(ingredient, amount, Optional.empty(), returned);
    }

    private static PatternInput exact(StoredKey<?> key, long amount) {
        return in(new PatternIngredient.Exact(key), amount, false);
    }

    private static PatternOutput out(StoredKey<?> key, long amount) {
        return new PatternOutput(key, amount, 1f);
    }

    private static CraftingPattern pattern(CraftingPattern.Kind kind, List<PatternInput> inputs,
            List<PatternOutput> outputs) {
        return new CraftingPattern(kind, inputs, outputs, Optional.empty(), Optional.empty());
    }

    /** Sticks from planks, planks from any log, water from ice, mud from dirt and water. */
    private static List<CraftingPattern> itemAndFluidPatterns() {
        return List.of(pattern(CraftingPattern.Kind.CRAFTING, List.of(exact(PLANKS, 2)), List.of(out(STICK, 4))),
                pattern(CraftingPattern.Kind.CRAFTING,
                        List.of(in(new PatternIngredient.ItemTag(ItemTags.LOGS), 1, false)), List.of(out(PLANKS, 4))),
                pattern(CraftingPattern.Kind.PROCESSING, List.of(exact(ICE, 1)), List.of(out(WATER, 1_000))),
                pattern(CraftingPattern.Kind.PROCESSING, List.of(exact(DIRT, 1), exact(WATER, 250)),
                        List.of(out(MUD, 1))));
    }

    /** A pattern's tag with the key of its first input renamed to a kind no mod registers. */
    private static Tag withMissingKind(Tag pattern) {
        CompoundTag copy = (CompoundTag) pattern.copy();
        CompoundTag input = copy.getList("inputs", Tag.TAG_COMPOUND).getCompound(0);
        input.getCompound("ingredient").getCompound("key").putString(StoredKey.TYPE_FIELD, MISSING_KIND);
        return copy;
    }

    /** Controller, storage device and a pattern host holding {@code patterns}. */
    private static CraftingTestContent.Host host(GameTestHelper helper, List<CraftingPattern> patterns) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(NetworkGameTests.at(3), CraftingTestContent.HOST.get());
        CraftingTestContent.Host host = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(3),
                CraftingTestContent.Host.class);
        host.setPatterns(patterns);
        return host;
    }

    /** Controller, storage device and a pattern provider facing east holding {@code stacks}. */
    private static PatternProviderBlockEntity provider(GameTestHelper helper, List<ItemStack> stacks) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        BlockPos pos = NetworkGameTests.at(3);
        helper.setBlock(pos, ProviderContent.PROVIDER.get().defaultBlockState().setValue(PatternProviderBlock.FACING,
                Direction.EAST));
        PatternProviderBlockEntity provider = GameTestHelpers.getBlockEntity(helper, pos,
                PatternProviderBlockEntity.class);
        for (int i = 0; i < stacks.size(); i++) {
            provider.logic().slots().setItem(i, stacks.get(i));
        }
        return provider;
    }

    private static NetworkState network(@Nullable NetworkState network) {
        if (network == null || network.patterns().providerCount() == 0) {
            throw new GameTestAssertException("the patterns are in no network");
        }
        return network;
    }

    /** How often the steps making {@code key} run their pattern. */
    private static long crafts(PlanTree<StoredKey<?>> tree, StoredKey<?> key) {
        long total = 0;
        for (PlanTree.Step<StoredKey<?>> step : tree.steps()) {
            if (step.key().equals(key) && step.pattern() >= 0) {
                total += step.crafts();
            }
        }
        return total;
    }

    /**
     * The key {@code plan} takes of {@code stored}, which a tag input chose from the stock, is the index's own
     * instance: the planner made none. (Exact inputs plan with the pattern's own key.)
     */
    // The point is the instance: an equal key would be one the planner allocated.
    @SuppressWarnings("ReferenceEquality")
    private static void interned(GameTestHelper helper, NetworkState network, PlanTree<StoredKey<?>> plan,
            StoredKey<?> stored) {
        for (Object2LongMap.Entry<StoredKey<?>> entry : plan.used().object2LongEntrySet()) {
            if (entry.getKey().equals(stored)) {
                helper.assertTrue(network.interned(entry.getKey()) == entry.getKey(),
                        "the network's own key for " + entry.getKey());
                return;
            }
        }
        throw new GameTestAssertException("the plan takes no " + stored);
    }

    // ---- tests

    /**
     * An encoded pattern saved with stack keys ({@code kind: item|fluid}) loads equal to the pattern and is written
     * back with stored keys; one with a key of a missing kind, or an energy key, stays kept and saves back unchanged.
     */
    private static void oldPatternLoads(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CraftingPattern mud = itemAndFluidPatterns().get(3);
        Tag current = PatternCodecs.PATTERN.encodeStart(ops, mud).getOrThrow();
        int[] converted = new int[1];
        Tag old = LogicStoredKeyGameTests.oldFormat(ops, current, converted);
        helper.assertValueEqual(converted[0], 3, "old-format keys");
        KeptValue<CraftingPattern> read = PatternCodecs.KEPT_PATTERN.parse(ops, old).getOrThrow();
        helper.assertValueEqual(read.value(), mud, "the old pattern");
        helper.assertValueEqual(PatternCodecs.KEPT_PATTERN.encodeStart(ops, read).getOrThrow(), current,
                "written back with stored keys");

        Tag missing = withMissingKind(current);
        KeptValue<CraftingPattern> kept = PatternCodecs.KEPT_PATTERN.parse(ops, missing).getOrThrow();
        helper.assertTrue(kept.isKept(), "a pattern with a missing kind is kept");
        helper.assertValueEqual(PatternCodecs.KEPT_PATTERN.encodeStart(ops, kept).getOrThrow(), missing,
                "the kept pattern saved back unchanged");

        CompoundTag energy = (CompoundTag) current.copy();
        CompoundTag output = energy.getList("outputs", Tag.TAG_COMPOUND).getCompound(0);
        CompoundTag energyKey = new CompoundTag();
        energyKey.putString(StoredKey.TYPE_FIELD, ResourceTypes.ENERGY.id().toString());
        output.put("key", energyKey);
        helper.assertTrue(PatternCodecs.KEPT_PATTERN.parse(ops, energy).getOrThrow().isKept(),
                "a pattern making energy is kept");
        helper.succeed();
    }

    /**
     * A pattern provider saved with stack keys (its pattern items, a batch, the outputs it expects, a returned input
     * and the result lock's key) loads to the same state: saving it again gives exactly what saving the original gave.
     */
    private static void oldProviderLoads(GameTestHelper helper) {
        CraftingPattern pattern = pattern(CraftingPattern.Kind.PROCESSING,
                List.of(exact(RAW_IRON, 1), in(new PatternIngredient.Exact(SHEARS), 1, true)),
                List.of(out(IRON, 1), out(GOLD, 1)));
        PatternProviderBlockEntity provider = provider(helper, List.of(PatternItem.encode(pattern)));
        provider.logic().setLockMode(LockMode.UNTIL_RESULT);
        helper.setBlock(NetworkGameTests.at(4), CatalystTestContent.ITEM_MACHINE.get());
        helper.startSequence().thenWaitUntil(() -> network(provider.network())).thenExecute(() -> {
            Object2LongOpenHashMap<StoredKey<?>> inputs = new Object2LongOpenHashMap<>();
            inputs.put(RAW_IRON, 1);
            inputs.put(SHEARS, 1);
            helper.assertValueEqual(CraftingDispatcher.dispatch(network(provider.network()), pattern, 1, inputs,
                    DispatchStrategy.FASTEST), 1, "one craft in");
            CompoundTag saved = provider.saveWithoutMetadata(helper.getLevel().registryAccess());
            int[] converted = new int[1];
            CompoundTag old = (CompoundTag) LogicStoredKeyGameTests.oldFormat(CellGameTests.ops(helper), saved,
                    converted);
            // The pattern item's 4 keys and the batch's 4, the 2 expected outputs, the returned shears, the lock.
            helper.assertValueEqual(converted[0], 12, "old-format keys");
            PatternProviderBlockEntity copy = new PatternProviderBlockEntity(provider.getBlockPos(),
                    provider.getBlockState());
            copy.loadWithComponents(old, helper.getLevel().registryAccess());
            helper.assertValueEqual(copy.saveWithoutMetadata(helper.getLevel().registryAccess()), saved,
                    "saved again as the original saved");
            helper.assertValueEqual(PatternItem.pattern(copy.logic().slots().getItem(0)), pattern, "the pattern");
            helper.assertValueEqual(copy.logic().returnOwed(SHEARS), 1L, "the shears owed");
        }).thenSucceed();
    }

    /** The expected outputs save in the order the pattern lists them, not in a hash order, and load back the same. */
    private static void providerSaveOrder(GameTestHelper helper) {
        // Keys hash by identity, so 8 outputs only come out in pattern order by saving it: 1 chance in 40320 otherwise.
        List<Item> items = List.of(Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT, Items.DIAMOND, Items.EMERALD,
                Items.COAL, Items.REDSTONE, Items.LAPIS_LAZULI);
        List<PatternOutput> outputs = new ArrayList<>();
        for (Item item : items) {
            outputs.add(out(StorageKeys.of(ItemKey.of(item)), 1));
        }
        CraftingPattern ironFirst = pattern(CraftingPattern.Kind.PROCESSING, List.of(exact(RAW_IRON, 1)), outputs);
        PatternProviderBlockEntity a = provider(helper, List.of(PatternItem.encode(ironFirst)));
        helper.setBlock(NetworkGameTests.at(4), CatalystTestContent.ITEM_MACHINE.get());
        helper.startSequence().thenWaitUntil(() -> network(a.network())).thenExecute(() -> {
            Object2LongOpenHashMap<StoredKey<?>> inputs = new Object2LongOpenHashMap<>();
            inputs.put(RAW_IRON, 1);
            var access = helper.getLevel().registryAccess();
            helper.assertValueEqual(
                    CraftingDispatcher.dispatch(network(a.network()), ironFirst, 1, inputs, DispatchStrategy.FASTEST),
                    1, "one craft in");
            CompoundTag saved = a.saveWithoutMetadata(access);
            String list = String.valueOf(saved.get("expected"));
            int last = -1;
            for (Item item : items) {
                int at = list.indexOf(BuiltInRegistries.ITEM.getKey(item).getPath());
                helper.assertTrue(at > last, "pattern order: " + list);
                last = at;
            }
            PatternProviderBlockEntity copy = new PatternProviderBlockEntity(a.getBlockPos(), a.getBlockState());
            copy.loadWithComponents(saved, access);
            helper.assertValueEqual(copy.saveWithoutMetadata(access), saved, "saved again as loaded");
        }).thenSucceed();
    }

    /**
     * Items and fluids plan as before, on the network's own keys: 8 sticks take the one stored plank and one craft of
     * planks from the log held most (birch); 4 mud take the 300 mB stored and one craft of water from ice. An order of
     * both plans them together.
     */
    private static void plansItemsAndFluids(GameTestHelper helper) {
        CraftingTestContent.Host host = host(helper, itemAndFluidPatterns());
        helper.startSequence().thenWaitUntil(() -> network(host.network())).thenExecute(() -> {
            NetworkState network = network(host.network());
            NetworkGameTests.insert(network, PLANKS, 1);
            NetworkGameTests.insert(network, BIRCH_LOG, 3);
            NetworkGameTests.insert(network, OAK_LOG, 1);
            NetworkGameTests.insert(network, ICE, 2);
            NetworkGameTests.insert(network, DIRT, 8);
            NetworkGameTests.insert(network, WATER, 300);

            CraftingPlanner.Result sticks = CraftingPlanner.planNow(network, STICK, 8);
            PlanTree<StoredKey<?>> tree = sticks.plan();
            helper.assertTrue(tree.complete(), "sticks complete: " + tree.missing());
            helper.assertValueEqual(crafts(tree, STICK), 2L, "stick crafts");
            helper.assertValueEqual(crafts(tree, PLANKS), 1L, "plank crafts");
            helper.assertValueEqual(Map.copyOf(tree.used()), Map.of(PLANKS, 1L, BIRCH_LOG, 1L), "sticks take");
            interned(helper, network, sticks.plan(), BIRCH_LOG);

            CraftingPlanner.Result mud = CraftingPlanner.planNow(network, MUD, 4);
            tree = mud.plan();
            helper.assertTrue(tree.complete(), "mud complete: " + tree.missing());
            helper.assertValueEqual(crafts(tree, MUD), 4L, "mud crafts");
            helper.assertValueEqual(crafts(tree, WATER), 1L, "water crafts");
            helper.assertValueEqual(Map.copyOf(tree.used()), Map.of(DIRT, 4L, WATER, 300L, ICE, 1L), "mud takes");

            CraftingPlanner.Result order = CraftingPlanner.planOrderNow(network,
                    List.of(new CraftingPlanner.Root(STICK, 8), new CraftingPlanner.Root(MUD, 4)));
            tree = order.plan();
            helper.assertTrue(tree.complete(), "order complete: " + tree.missing());
            helper.assertValueEqual(crafts(tree, STICK) + crafts(tree, MUD), 6L, "order crafts");
            helper.assertValueEqual(Map.copyOf(tree.used()),
                    Map.of(PLANKS, 1L, BIRCH_LOG, 1L, DIRT, 4L, WATER, 300L, ICE, 1L), "the order takes");
        }).thenSucceed();
    }

    /**
     * No pattern holds energy or an unknown resource: the api refuses both, and a pattern item with a key of a missing
     * kind stays kept in its provider. Its output is not craftable and plans as missing, while the provider's other
     * pattern plans.
     */
    private static void neverPlanned(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        StoredKey<?> energy = new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE);
        CompoundTag unknownTag = new CompoundTag();
        unknownTag.putString(StoredKey.TYPE_FIELD, MISSING_KIND);
        unknownTag.putString("id", "maxtech_missing:essence_of_gold");
        StoredKey<?> unknown = StoredKey.CODEC.parse(ops, unknownTag).getOrThrow();
        helper.assertTrue(unknown.isUnknown(), "an unknown resource");
        for (StoredKey<?> refused : List.of(energy, unknown)) {
            try {
                new PatternOutput(refused, 1, 1f);
                throw new GameTestAssertException("an output of " + refused.typeId());
            } catch (IllegalArgumentException expected) {
                // refused
            }
            try {
                new PatternIngredient.Exact(refused);
                throw new GameTestAssertException("an input of " + refused.typeId());
            } catch (IllegalArgumentException expected) {
                // refused
            }
        }

        Tag missing = withMissingKind(PatternCodecs.PATTERN
                .encodeStart(ops,
                        pattern(CraftingPattern.Kind.PROCESSING, List.of(exact(RAW_IRON, 1)), List.of(out(GOLD, 1))))
                .getOrThrow());
        ItemStack keptItem = new ItemStack(PatternContent.ENCODED_PATTERN.get());
        keptItem.set(ModDataComponents.ENCODED_PATTERN.get(),
                PatternCodecs.KEPT_PATTERN.parse(ops, missing).getOrThrow());
        CraftingPattern iron = pattern(CraftingPattern.Kind.PROCESSING, List.of(exact(RAW_IRON, 1)),
                List.of(out(IRON, 1)));
        PatternProviderBlockEntity provider = provider(helper, List.of(keptItem, PatternItem.encode(iron)));
        helper.startSequence().thenWaitUntil(() -> network(provider.network())).thenExecute(() -> {
            NetworkState network = network(provider.network());
            NetworkGameTests.insert(network, RAW_IRON, 4);
            helper.assertValueEqual(provider.logic().patterns(), List.of(iron), "only the readable pattern runs");
            helper.assertTrue(!network.patterns().isCraftable(GOLD), "gold is not craftable");
            PlanTree<StoredKey<?>> gold = CraftingPlanner.planNow(network, GOLD, 1).plan();
            helper.assertValueEqual(gold.missing().getLong(GOLD), 1L, "gold missing");
            for (PlanTree.Step<StoredKey<?>> step : gold.steps()) {
                helper.assertTrue(step.pattern() == PlanTree.NO_PATTERN, "a step crafting " + step.key());
            }
            helper.assertTrue(CraftingPlanner.planNow(network, IRON, 2).plan().complete(), "iron plans");
            helper.assertValueEqual(network.amount(energy), 0L, "energy is no stored resource");
        }).thenSucceed();
    }

    /**
     * The api's stack key overloads give the same ingredients and outputs as the stored key ones, and match the same
     * keys; the network's stack key lookups find the stored key patterns.
     */
    @SuppressWarnings("deprecation") // the deprecated overloads are what this tests
    private static void stackKeyOverloads(GameTestHelper helper) {
        PatternIngredient.Exact byStack = new PatternIngredient.Exact(WATER.key());
        PatternIngredient.Exact byKind = new PatternIngredient.Exact(WATER);
        helper.assertValueEqual(byStack, byKind, "exact by stack key");
        helper.assertTrue(byStack.matches(WATER.key()) && byStack.matches(WATER), "exact matches water");
        helper.assertTrue(!byStack.matches(STICK.key()) && !byStack.matches(STICK), "exact matches sticks");
        helper.assertValueEqual(new PatternOutput(MUD.key(), 2, 0.5f), new PatternOutput(MUD, 2, 0.5f),
                "output by stack key");
        PatternIngredient logs = new PatternIngredient.ItemTag(ItemTags.LOGS);
        helper.assertTrue(logs.matches(OAK_LOG.key()) && logs.matches(OAK_LOG), "logs match oak");
        helper.assertTrue(!logs.matches(PLANKS.key()) && !logs.matches(PLANKS), "logs match planks");
        helper.assertTrue(!logs.matches(new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE)),
                "logs match energy");
        PatternIngredient water = new PatternIngredient.FluidTag(FluidTags.WATER);
        helper.assertTrue(water.matches(WATER.key()) && water.matches(WATER), "the water tag matches water");
        helper.assertTrue(!water.matches(ICE.key()) && !water.matches(ICE), "the water tag matches ice");

        CraftingTestContent.Host host = host(helper, itemAndFluidPatterns());
        helper.startSequence().thenWaitUntil(() -> network(host.network())).thenExecute(() -> {
            NetworkState network = network(host.network());
            helper.assertTrue(network.patterns().isCraftable(MUD), "mud craftable");
            helper.assertValueEqual(network.patterns().patternsFor(WATER).size(), 1, "water patterns");
            helper.assertTrue(network.patterns().craftableKeys().containsAll(List.of(STICK, PLANKS, WATER, MUD)),
                    "craftable keys");
        }).thenSucceed();
    }

    /** A provider written before Storage 0.10.0: it implements only the stack key {@code push}. */
    @SuppressWarnings("deprecation") // the old method is what such a provider overrides
    private static final class OldPushProvider implements PatternProvider {
        private final List<CraftingPattern> patterns;
        private final List<Map<StackKey, Long>> received = new ArrayList<>();

        OldPushProvider(List<CraftingPattern> patterns) {
            this.patterns = patterns;
        }

        @Override
        public List<CraftingPattern> patterns() {
            return patterns;
        }

        @Override
        public boolean canAccept(CraftingPattern pattern) {
            return patterns.contains(pattern);
        }

        @Override
        public boolean push(CraftingPattern pattern, int crafts, Object2LongMap<StackKey> inputs) {
            received.add(Map.copyOf(inputs));
            return true;
        }
    }

    /**
     * An addon provider that only overrides the old stack key {@code push} still gets the network's work: an item
     * pattern's and a fluid pattern's inputs arrive as stack keys and leave the caller.
     */
    private static void oldPushProvider(GameTestHelper helper) {
        ItemKey coal = ItemKey.of(Items.COAL);
        FluidKey lava = FluidKey.of(Fluids.LAVA);
        CraftingPattern torches = pattern(CraftingPattern.Kind.CRAFTING,
                List.of(exact(StorageKeys.of(coal), 1), exact(STICK, 1)),
                List.of(out(StorageKeys.of(ItemKey.of(Items.TORCH)), 4)));
        CraftingPattern obsidian = pattern(CraftingPattern.Kind.PROCESSING, List.of(exact(StorageKeys.of(lava), 1_000)),
                List.of(out(StorageKeys.of(ItemKey.of(Items.OBSIDIAN)), 1)));
        OldPushProvider old = new OldPushProvider(List.of(torches, obsidian));
        CraftingTestContent.Host host = host(helper, itemAndFluidPatterns());
        helper.startSequence().thenWaitUntil(() -> network(host.network())).thenExecute(() -> {
            NetworkState network = network(host.network());
            network.patterns().register(old);
            try {
                Object2LongOpenHashMap<StoredKey<?>> items = new Object2LongOpenHashMap<>();
                items.put(StorageKeys.of(coal), 2);
                items.put(STICK, 2);
                helper.assertValueEqual(
                        CraftingDispatcher.dispatch(network, torches, 2, items, DispatchStrategy.FASTEST), 2,
                        "torch crafts handed over");
                helper.assertTrue(items.isEmpty(), "the item inputs left the caller");
                Object2LongOpenHashMap<StoredKey<?>> fluid = new Object2LongOpenHashMap<>();
                fluid.put(StorageKeys.of(lava), 1_000);
                helper.assertValueEqual(
                        CraftingDispatcher.dispatch(network, obsidian, 1, fluid, DispatchStrategy.FASTEST), 1,
                        "obsidian craft handed over");
                helper.assertTrue(fluid.isEmpty(), "the lava left the caller");
                helper.assertValueEqual(old.received, List.of(Map.of(coal, 2L, STICK.key(), 2L), Map.of(lava, 1_000L)),
                        "what the old push got");
            } finally {
                network.patterns().unregister(old);
            }
        }).thenSucceed();
    }

    /**
     * The job driver's dispatch takes what the provider took out of its own map and leaves the rest: two crafts of
     * 1,000 mB of water go into a fluid machine, 500 mB and an unused item stay with the caller.
     */
    private static void dispatchFluid(GameTestHelper helper) {
        StoredKey<FluidKey> lava = StorageKeys.of(FluidKey.of(Fluids.LAVA));
        CraftingPattern pattern = new CraftingPattern(CraftingPattern.Kind.PROCESSING,
                List.of(new PatternInput(new PatternIngredient.Exact(WATER), 1_000, Optional.of(Direction.UP), false)),
                List.of(out(lava, 1_000)), Optional.empty(), Optional.empty());
        helper.setBlock(NetworkGameTests.at(4), ProviderTestContent.FLUID_MACHINE.get());
        PatternProviderBlockEntity provider = provider(helper, List.of(PatternItem.encode(pattern)));
        helper.startSequence().thenWaitUntil(() -> network(provider.network())).thenExecute(() -> {
            Object2LongOpenHashMap<StoredKey<?>> inputs = new Object2LongOpenHashMap<>();
            inputs.put(WATER, 2_500);
            inputs.put(DIRT, 3);
            helper.assertValueEqual(CraftingDispatcher.dispatch(network(provider.network()), pattern, 2, inputs), 2,
                    "two crafts handed over");
            helper.assertValueEqual(Map.copyOf(inputs), Map.of(WATER, 500L, DIRT, 3L), "what stays with the caller");
            ProviderTestContent.FluidMachine machine = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(4),
                    ProviderTestContent.FluidMachine.class);
            helper.assertValueEqual(machine.input.getAmountAsInt(0), 2_000, "water in the machine");
        }).thenSucceed();
    }
}
