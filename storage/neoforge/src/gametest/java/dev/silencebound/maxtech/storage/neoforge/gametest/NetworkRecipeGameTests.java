package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.neoforge.api.perf.PerfBudget;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.plan.PlanTree;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.subnet.SubnetBlockEntity;
import dev.silencebound.maxtech.storage.subnet.SubnetMode;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.slf4j.Logger;

/**
 * The planner reading the network's Recipe Book (recipe book PR 4): routes by priority with fallback when the top route
 * lacks inputs, a deterministic order among equal priorities (book order, then providers), disabled recipes and recipes
 * without a worker left out, and substitutes (recipe-wide switches per kind, per-slot pins and open tags). A powered
 * controller at x = 1, a test storage device at x = 2, a library core at x = 3 with one shelf south of it, and a test
 * worker registered on the network that runs every worker type unless a test says otherwise.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class NetworkRecipeGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PERF = "perf_storage_planner_book";
    private static final String[] NAMES = {"network_recipes_priority_pick", "network_recipes_fallback",
            "network_recipes_tie", "network_recipes_disabled_ignored", "network_recipes_need_worker",
            "network_recipes_substitute_tag", "network_recipes_pin_refuses", "network_recipes_open_tag",
            "network_recipes_fluid_substitute", "network_recipes_exact_stays", "network_recipes_worker_gone",
            "network_recipes_library_changes", "network_recipes_subnet_links"};
    /** Capture and plan of two 511-step trees with 2,000 book recipes: the provider tree's budget for 1,023 steps. */
    private static final long BUDGET_NANOS = 50_000_000;
    /** Items per perf tree: an odd count gives a full binary tree. */
    private static final int PERF_TREE = 511;
    private static final int PERF_RECIPES = 2000;

    private static final StoredKey<ItemKey> INGOT = item(Items.IRON_INGOT);
    private static final StoredKey<ItemKey> ORE = item(Items.IRON_ORE);
    private static final StoredKey<ItemKey> RAW = item(Items.RAW_IRON);
    private static final StoredKey<ItemKey> DEEP_ORE = item(Items.DEEPSLATE_IRON_ORE);
    private static final StoredKey<ItemKey> OAK_LOG = item(Items.OAK_LOG);
    private static final StoredKey<ItemKey> BIRCH_LOG = item(Items.BIRCH_LOG);
    private static final StoredKey<ItemKey> OAK_PLANKS = item(Items.OAK_PLANKS);
    private static final StoredKey<ItemKey> BIRCH_PLANKS = item(Items.BIRCH_PLANKS);
    private static final StoredKey<ItemKey> STICK = item(Items.STICK);
    private static final StoredKey<ItemKey> DIRT = item(Items.DIRT);
    private static final StoredKey<ItemKey> MUD = item(Items.MUD);
    private static final StoredKey<ItemKey> GOLD = item(Items.GOLD_INGOT);
    private static final StoredKey<ItemKey> IRON_BLOCK = item(Items.IRON_BLOCK);
    private static final StoredKey<ItemKey> CHARCOAL = item(Items.CHARCOAL);
    private static final StoredKey<FluidKey> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));
    private static final StoredKey<FluidKey> FLOWING_WATER = StorageKeys.of(FluidKey.of(Fluids.FLOWING_WATER));
    private static final WorkerType SMELTERS = new WorkerType.Machine(new WorkerType.Target.Group("smelters"));
    private static final BlockPos CORE = NetworkGameTests.at(3);
    private static final BlockPos HOST = NetworkGameTests.at(2).north();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        CraftingTestContent.init();
        register(NAMES[0], NetworkRecipeGameTests::priorityPick);
        register(NAMES[1], NetworkRecipeGameTests::fallback);
        register(NAMES[2], NetworkRecipeGameTests::tie);
        register(NAMES[3], NetworkRecipeGameTests::disabledIgnored);
        register(NAMES[4], NetworkRecipeGameTests::needWorker);
        register(NAMES[5], NetworkRecipeGameTests::substituteTag);
        register(NAMES[6], NetworkRecipeGameTests::pinRefuses);
        register(NAMES[7], NetworkRecipeGameTests::openTag);
        register(NAMES[8], NetworkRecipeGameTests::fluidSubstitute);
        register(NAMES[9], NetworkRecipeGameTests::exactStays);
        register(NAMES[10], NetworkRecipeGameTests::workerGone);
        register(NAMES[11], NetworkRecipeGameTests::libraryChanges);
        register(NAMES[12], NetworkRecipeGameTests::subnetLinks);
        register(PERF, NetworkRecipeGameTests::perf);
    }

    private NetworkRecipeGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("network_recipes"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 200);
        }
        StorageTests.test(event, event.registerEnvironment(MaxtechStorage.id(PERF), StorageTestEnvironment.plain()),
                PERF, MaxtechStorage.id("empty_16x12x16"), 400);
    }

    private static StoredKey<ItemKey> item(Item item) {
        return StorageKeys.of(ItemKey.of(item));
    }

    /** A test worker running the worker types {@code runs} accepts; never takes work (no dispatch before PR 5). */
    private record StubWorker(Predicate<WorkerType> accepts) implements Worker {
        @Override
        public boolean runs(WorkerType type) {
            return accepts.test(type);
        }

        @Override
        public Status status() {
            return Status.IDLE;
        }

        @Override
        public int parallel() {
            return 1;
        }

        @Override
        public int inFlight() {
            return 0;
        }

        @Override
        public boolean canAccept(Recipe recipe) {
            return false;
        }

        @Override
        public boolean push(Recipe recipe, int crafts, Object2LongMap<StoredKey<?>> inputs) {
            return false;
        }
    }

    /** One input slot: what it accepts, the key the player placed and the amount per craft. */
    private record Slot(PatternIngredient ingredient, StoredKey<?> picked, long amount) {
        static Slot exact(StoredKey<?> key, long amount) {
            return new Slot(new PatternIngredient.Exact(key), key, amount);
        }
    }

    /** A recipe builder with the defaults most tests use: a smelter machine recipe, enabled, priority 0. */
    private static final class Builder {
        private final StoredKey<?> output;
        private final long count;
        private final List<Slot> slots = new ArrayList<>();
        private Recipe.Mode mode = Recipe.Mode.PROCESSING;
        private WorkerType worker = SMELTERS;
        private int priority;
        private boolean enabled = true;
        private Recipe.Substitutes substitutes = Recipe.Substitutes.NONE;
        private Optional<ResourceLocation> source = Optional.empty();
        private final Map<Integer, Recipe.SlotOverride> overrides = new HashMap<>();

        Builder(StoredKey<?> output, long count) {
            this.output = output;
            this.count = count;
        }

        Builder in(Slot slot) {
            slots.add(slot);
            return this;
        }

        Builder crafting() {
            mode = Recipe.Mode.CRAFTING;
            worker = WorkerType.crafter();
            return this;
        }

        Builder priority(int value) {
            priority = value;
            return this;
        }

        /** The game recipe it was taken from, which lets the substitute switches in. */
        Builder source(String path) {
            source = Optional.of(ResourceLocation.withDefaultNamespace(path));
            return this;
        }

        Builder disabled() {
            enabled = false;
            return this;
        }

        Builder substitutes(boolean items, boolean fluids) {
            substitutes = new Recipe.Substitutes(items, fluids);
            return this;
        }

        Builder override(int slot, Recipe.SlotOverride override) {
            overrides.put(slot, override);
            return this;
        }

        Recipe build() {
            List<PatternInput> inputs = new ArrayList<>();
            List<StoredKey<?>> picked = new ArrayList<>();
            for (Slot slot : slots) {
                inputs.add(new PatternInput(slot.ingredient(), slot.amount(), Optional.empty(), false));
                picked.add(slot.picked());
            }
            return new Recipe(UUID.randomUUID(), mode, inputs, picked, List.of(new PatternOutput(output, count, 1f)),
                    Optional.empty(), source, worker, priority, enabled, Recipe.Source.MANUAL, substitutes, overrides);
        }
    }

    private static Builder recipe(StoredKey<?> output, long count) {
        return new Builder(output, count);
    }

    private static LibraryCoreBlockEntity core(GameTestHelper helper) {
        return GameTestHelpers.getBlockEntity(helper, CORE, LibraryCoreBlockEntity.class);
    }

    /** Controller, storage device and a library core with one shelf holding tier 4 memory. */
    private static void setUp(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(CORE, LibraryContent.CORE.get());
        helper.setBlock(CORE.south(), LibraryContent.SHELF.get());
    }

    /** The network once the library serves it, with its shelf filled; the test worker is registered. */
    private static NetworkState ready(GameTestHelper helper, Worker worker) {
        LibraryCoreBlockEntity core = core(helper);
        if (!core.formed() || !core.inCharge()) {
            throw new GameTestAssertException("the library does not serve the network yet");
        }
        LibraryShelfBlockEntity shelf = GameTestHelpers.getBlockEntity(helper, CORE.south(),
                LibraryShelfBlockEntity.class);
        if (core.capacity() == 0) {
            shelf.insert(new ItemStack(LibraryContent.MEMORY_4.get()));
        }
        NetworkState network = NetworkGameTests.state(helper, NetworkGameTests.at(1));
        network.recipes().register(worker);
        return network;
    }

    private static NetworkState ready(GameTestHelper helper) {
        return ready(helper, new StubWorker(type -> true));
    }

    private static void add(GameTestHelper helper, Recipe... recipes) {
        for (Recipe recipe : recipes) {
            helper.assertValueEqual(core(helper).add(recipe), RecipeBook.AddResult.ADDED, "recipe added");
        }
    }

    /** Runs {@code test} once the library serves the network. */
    private static void run(GameTestHelper helper, Consumer<NetworkState> test) {
        setUp(helper);
        helper.startSequence().thenWaitUntil(() -> ready(helper))
                .thenExecute(() -> test.accept(NetworkGameTests.state(helper, NetworkGameTests.at(1)))).thenSucceed();
    }

    /** The book recipe the root step of {@code result} ran, failing when it ran none. */
    private static Recipe rootRecipe(CraftingPlanner.Result result) {
        int pattern = result.plan().steps().getFirst().pattern();
        return result.recipe(pattern)
                .orElseThrow(() -> new GameTestAssertException("the root ran no book recipe: " + pattern));
    }

    private static long used(CraftingPlanner.Result result, StoredKey<?> key) {
        return result.plan().used().getLong(key);
    }

    /** Of two routes with both inputs stored, the higher priority one plans, though it was added second. */
    private static void priorityPick(GameTestHelper helper) {
        run(helper, network -> {
            Recipe low = recipe(INGOT, 1).in(Slot.exact(RAW, 1)).priority(1).build();
            Recipe high = recipe(INGOT, 1).in(Slot.exact(ORE, 1)).priority(5).build();
            add(helper, low, high);
            NetworkGameTests.insert(network, RAW, 4);
            NetworkGameTests.insert(network, ORE, 4);
            CraftingPlanner.Result result = CraftingPlanner.planNow(network, INGOT, 2);
            helper.assertTrue(result.plan().complete(), "complete: " + result.plan().missing());
            helper.assertValueEqual(rootRecipe(result).id(), high.id(), "the higher priority route");
            helper.assertValueEqual(used(result, ORE), 2L, "ore reserved");
            helper.assertValueEqual(used(result, RAW), 0L, "no raw iron");
        });
    }

    /**
     * The top route lacks its input: the next one plans. Once the top route's input can be crafted (a sub-craft from
     * stock), the top route plans again.
     */
    private static void fallback(GameTestHelper helper) {
        run(helper, network -> {
            Recipe top = recipe(INGOT, 1).in(Slot.exact(ORE, 1)).priority(5).build();
            Recipe next = recipe(INGOT, 1).in(Slot.exact(RAW, 1)).priority(1).build();
            add(helper, top, next);
            NetworkGameTests.insert(network, RAW, 4);
            CraftingPlanner.Result result = CraftingPlanner.planNow(network, INGOT, 3);
            helper.assertTrue(result.plan().complete(), "complete: " + result.plan().missing());
            helper.assertValueEqual(rootRecipe(result).id(), next.id(), "fell back");
            helper.assertValueEqual(used(result, RAW), 3L, "raw iron reserved");

            add(helper, recipe(ORE, 1).in(Slot.exact(DEEP_ORE, 1)).build());
            NetworkGameTests.insert(network, DEEP_ORE, 3);
            CraftingPlanner.Result again = CraftingPlanner.planNow(network, INGOT, 3);
            helper.assertTrue(again.plan().complete(), "complete: " + again.plan().missing());
            helper.assertValueEqual(rootRecipe(again).id(), top.id(), "the top route through a sub-craft");
            helper.assertValueEqual(used(again, DEEP_ORE), 3L, "deepslate ore reserved");
            helper.assertValueEqual(used(again, RAW), 0L, "no raw iron");
        });
    }

    /**
     * Equal priorities: the recipe added first plans, and a book recipe goes before a provider's pattern of the same
     * priority.
     */
    private static void tie(GameTestHelper helper) {
        helper.setBlock(HOST, CraftingTestContent.HOST.get());
        CraftingTestContent.Host host = GameTestHelpers.getBlockEntity(helper, HOST, CraftingTestContent.Host.class);
        host.setPatterns(List.of(new CraftingPattern(CraftingPattern.Kind.PROCESSING,
                List.of(new PatternInput(new PatternIngredient.Exact(DEEP_ORE), 1, Optional.empty(), false)),
                List.of(new PatternOutput(INGOT, 1, 1f)), Optional.empty(), Optional.empty())));
        run(helper, network -> {
            helper.assertTrue(network.patterns().isCraftable(INGOT), "the provider's pattern is registered");
            Recipe first = recipe(INGOT, 1).in(Slot.exact(RAW, 1)).build();
            Recipe second = recipe(INGOT, 1).in(Slot.exact(ORE, 1)).build();
            add(helper, first, second);
            NetworkGameTests.insert(network, RAW, 4);
            NetworkGameTests.insert(network, ORE, 4);
            NetworkGameTests.insert(network, DEEP_ORE, 4);
            for (int i = 0; i < 3; i++) {
                CraftingPlanner.Result result = CraftingPlanner.planNow(network, INGOT, 1);
                helper.assertValueEqual(rootRecipe(result).id(), first.id(), "the first added, run " + i);
            }
            core(helper).remove(first.id());
            core(helper).remove(second.id());
            CraftingPlanner.Result provider = CraftingPlanner.planNow(network, INGOT, 1);
            helper.assertTrue(provider.recipe(provider.plan().steps().getFirst().pattern()).isEmpty(),
                    "the provider's pattern once the book has none");
            helper.assertValueEqual(used(provider, DEEP_ORE), 1L, "the provider's input");
        });
    }

    /** A disabled recipe is left out, whatever its priority; with every route disabled the item is missing. */
    private static void disabledIgnored(GameTestHelper helper) {
        run(helper, network -> {
            Recipe disabled = recipe(INGOT, 1).in(Slot.exact(ORE, 1)).priority(9).disabled().build();
            Recipe enabled = recipe(INGOT, 1).in(Slot.exact(RAW, 1)).build();
            add(helper, disabled, enabled);
            NetworkGameTests.insert(network, RAW, 4);
            NetworkGameTests.insert(network, ORE, 4);
            CraftingPlanner.Result result = CraftingPlanner.planNow(network, INGOT, 1);
            helper.assertValueEqual(rootRecipe(result).id(), enabled.id(), "the enabled route");
            core(helper).remove(enabled.id());
            CraftingPlanner.Result none = CraftingPlanner.planNow(network, INGOT, 1);
            helper.assertValueEqual(none.plan().missing().getLong(INGOT), 1L, "nothing makes the ingot");
        });
    }

    /** A recipe whose worker type no worker runs is left out until a worker that runs it registers. */
    private static void needWorker(GameTestHelper helper) {
        setUp(helper);
        Worker others = new StubWorker(type -> !type.equals(SMELTERS));
        helper.startSequence().thenWaitUntil(() -> ready(helper, others)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, NetworkGameTests.at(1));
            add(helper, recipe(INGOT, 1).in(Slot.exact(RAW, 1)).build());
            NetworkGameTests.insert(network, RAW, 4);
            CraftingPlanner.Result result = CraftingPlanner.planNow(network, INGOT, 1);
            helper.assertValueEqual(result.plan().missing().getLong(INGOT), 1L, "no smelter, no route");
            network.recipes().register(new StubWorker(SMELTERS::equals));
            CraftingPlanner.Result again = CraftingPlanner.planNow(network, INGOT, 1);
            helper.assertTrue(again.plan().complete(), "a smelter joined: " + again.plan().missing());
        }).thenSucceed();
    }

    /** A worker unregistering takes its recipes out of the next plan. */
    private static void workerGone(GameTestHelper helper) {
        setUp(helper);
        Worker smelter = new StubWorker(SMELTERS::equals);
        helper.startSequence().thenWaitUntil(() -> ready(helper, smelter)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, NetworkGameTests.at(1));
            add(helper, recipe(INGOT, 1).in(Slot.exact(RAW, 1)).build());
            NetworkGameTests.insert(network, RAW, 4);
            helper.assertTrue(CraftingPlanner.planNow(network, INGOT, 1).plan().complete(), "planned with a smelter");
            network.recipes().unregister(smelter);
            CraftingPlanner.Result result = CraftingPlanner.planNow(network, INGOT, 1);
            helper.assertValueEqual(result.plan().missing().getLong(INGOT), 1L, "the smelter left");
        }).thenSucceed();
    }

    /**
     * The library stops serving while a second core reaches its shelf (conflict) and serves again once that core is
     * gone; once the library's own core is broken, the network has no recipes.
     */
    private static void libraryChanges(GameTestHelper helper) {
        setUp(helper);
        BlockPos rival = CORE.south(2);
        helper.startSequence().thenWaitUntil(() -> ready(helper)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, NetworkGameTests.at(1));
            add(helper, recipe(INGOT, 1).in(Slot.exact(RAW, 1)).build());
            NetworkGameTests.insert(network, RAW, 4);
            helper.assertTrue(CraftingPlanner.planNow(network, INGOT, 1).plan().complete(), "planned");
            helper.setBlock(rival, LibraryContent.CORE.get());
        }).thenWaitUntil(() -> helper.assertTrue(core(helper).conflict(), "conflict")).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, NetworkGameTests.at(1));
            helper.assertValueEqual(CraftingPlanner.planNow(network, INGOT, 1).plan().missing().getLong(INGOT), 1L,
                    "no recipes while in conflict");
            helper.destroyBlock(rival);
        }).thenWaitUntil(() -> helper.assertFalse(core(helper).conflict(), "conflict over")).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, NetworkGameTests.at(1));
            helper.assertTrue(CraftingPlanner.planNow(network, INGOT, 1).plan().complete(), "serving again");
            helper.destroyBlock(CORE);
        }).thenIdle(2).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, NetworkGameTests.at(1));
            helper.assertValueEqual(CraftingPlanner.planNow(network, INGOT, 1).plan().missing().getLong(INGOT), 1L,
                    "no library, no recipes");
        }).thenSucceed();
    }

    /**
     * The library and its book sit on a subnet; the parent holds the worker and the stock. Merged, the parent plans
     * with the subnet's book; isolated, it has no recipes; merged again, it plans with them again.
     */
    private static void subnetLinks(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        SubnetBlockEntity subnet = SubnetGameTests.subnet(helper, NetworkGameTests.at(3), Direction.WEST);
        BlockPos childCore = NetworkGameTests.at(4);
        helper.setBlock(childCore, LibraryContent.CORE.get());
        helper.setBlock(childCore.south(), LibraryContent.SHELF.get());
        Worker smelter = new StubWorker(SMELTERS::equals);
        helper.startSequence().thenWaitUntil(() -> {
            LibraryCoreBlockEntity core = GameTestHelpers.getBlockEntity(helper, childCore,
                    LibraryCoreBlockEntity.class);
            helper.assertTrue(core.formed() && core.inCharge(), "the subnet's library serves it");
            helper.assertTrue(core.network() != NetworkGameTests.state(helper, controller), "two networks");
        }).thenExecute(() -> {
            subnet.buffer().receive(1_000_000);
            LibraryCoreBlockEntity core = GameTestHelpers.getBlockEntity(helper, childCore,
                    LibraryCoreBlockEntity.class);
            GameTestHelpers.getBlockEntity(helper, childCore.south(), LibraryShelfBlockEntity.class)
                    .insert(new ItemStack(LibraryContent.MEMORY_4.get()));
            helper.assertValueEqual(core.add(recipe(INGOT, 1).in(Slot.exact(RAW, 1)).build()),
                    RecipeBook.AddResult.ADDED, "recipe added");
            NetworkState parent = NetworkGameTests.state(helper, controller);
            parent.recipes().register(smelter);
            NetworkGameTests.insert(parent, RAW, 4);
            helper.assertTrue(CraftingPlanner.planNow(parent, INGOT, 1).plan().complete(), "merged: the subnet's book");
            subnet.setMode(SubnetMode.ISOLATED);
        }).thenIdle(2).thenExecute(() -> {
            NetworkState parent = NetworkGameTests.state(helper, controller);
            parent.recipes().register(smelter);
            helper.assertValueEqual(CraftingPlanner.planNow(parent, INGOT, 1).plan().missing().getLong(INGOT), 1L,
                    "isolated: no recipes");
            subnet.setMode(SubnetMode.MERGED);
        }).thenIdle(2).thenExecute(() -> {
            NetworkState parent = NetworkGameTests.state(helper, controller);
            parent.recipes().register(smelter);
            helper.assertTrue(CraftingPlanner.planNow(parent, INGOT, 1).plan().complete(), "merged again");
        }).thenSucceed();
    }

    /**
     * Item substitutes on, for recipes taken from a game recipe: a log tag input takes the stored birch log for the
     * picked oak log, and a plank tag slot takes birch planks. Off: only the picked oak log counts.
     */
    private static void substituteTag(GameTestHelper helper) {
        run(helper, network -> {
            Recipe planks = recipe(OAK_PLANKS, 4).crafting().source("oak_planks")
                    .in(new Slot(new PatternIngredient.ItemTag(ItemTags.LOGS), OAK_LOG, 1)).substitutes(true, false)
                    .build();
            Recipe sticks = recipe(STICK, 4).crafting().source("stick")
                    .in(new Slot(new PatternIngredient.ItemTag(ItemTags.PLANKS), OAK_PLANKS, 2))
                    .substitutes(true, false).build();
            add(helper, planks, sticks);
            NetworkGameTests.insert(network, BIRCH_LOG, 2);
            CraftingPlanner.Result result = CraftingPlanner.planNow(network, OAK_PLANKS, 8);
            helper.assertTrue(result.plan().complete(), "complete: " + result.plan().missing());
            helper.assertValueEqual(used(result, BIRCH_LOG), 2L, "birch logs reserved");

            NetworkGameTests.insert(network, BIRCH_PLANKS, 2);
            CraftingPlanner.Result stick = CraftingPlanner.planNow(network, STICK, 4);
            helper.assertValueEqual(rootRecipe(stick).id(), sticks.id(), "the stick recipe");
            helper.assertValueEqual(used(stick, BIRCH_PLANKS), 2L, "birch planks for the plank slot");

            Recipe exact = new Recipe(planks.id(), planks.mode(), planks.inputs(), planks.picked(), planks.outputs(),
                    planks.recipeType(), planks.recipe(), planks.worker(), planks.priority(), true, planks.source(),
                    Recipe.Substitutes.NONE, Map.of());
            helper.assertTrue(core(helper).update(exact), "switched off");
            CraftingPlanner.Result off = CraftingPlanner.planNow(network, OAK_PLANKS, 8);
            helper.assertValueEqual(off.plan().missing().getLong(OAK_LOG), 2L, "only oak logs count");
            helper.assertValueEqual(used(off, BIRCH_LOG), 0L, "birch untouched");
        });
    }

    /**
     * Item substitutes on let in only what the source recipe's ingredient allows: an exact iron slot refuses stored
     * gold (both are ingots), and a tag slot of a recipe without a source recipe (a manual processing recipe) stays its
     * picked key.
     */
    private static void exactStays(GameTestHelper helper) {
        run(helper, network -> {
            add(helper,
                    recipe(IRON_BLOCK, 1).crafting().source("iron_block").in(Slot.exact(INGOT, 9))
                            .substitutes(true, false).build(),
                    recipe(CHARCOAL, 1).in(new Slot(new PatternIngredient.ItemTag(ItemTags.LOGS), OAK_LOG, 1))
                            .substitutes(true, false).build());
            NetworkGameTests.insert(network, GOLD, 9);
            NetworkGameTests.insert(network, BIRCH_LOG, 2);
            CraftingPlanner.Result block = CraftingPlanner.planNow(network, IRON_BLOCK, 1);
            helper.assertValueEqual(block.plan().missing().getLong(INGOT), 9L, "iron missing");
            helper.assertValueEqual(used(block, GOLD), 0L, "gold refused");
            CraftingPlanner.Result charcoal = CraftingPlanner.planNow(network, CHARCOAL, 1);
            helper.assertValueEqual(charcoal.plan().missing().getLong(OAK_LOG), 1L, "the processing slot stays oak");
            helper.assertValueEqual(used(charcoal, BIRCH_LOG), 0L, "birch refused");
        });
    }

    /** With item substitutes on, a slot pinned to the oak log refuses the stored birch log. */
    private static void pinRefuses(GameTestHelper helper) {
        run(helper, network -> {
            add(helper,
                    recipe(OAK_PLANKS, 4).crafting().source("oak_planks")
                            .in(new Slot(new PatternIngredient.ItemTag(ItemTags.LOGS), OAK_LOG, 1))
                            .substitutes(true, false).override(0, new Recipe.SlotOverride.PinExact(OAK_LOG)).build());
            NetworkGameTests.insert(network, BIRCH_LOG, 2);
            CraftingPlanner.Result result = CraftingPlanner.planNow(network, OAK_PLANKS, 4);
            helper.assertValueEqual(result.plan().missing().getLong(OAK_LOG), 1L, "the pinned oak log is missing");
            helper.assertValueEqual(used(result, BIRCH_LOG), 0L, "birch refused");
        });
    }

    /**
     * With substitutes off and no source recipe, a slot opened to the planks tag takes birch planks for its picked oak
     * planks.
     */
    private static void openTag(GameTestHelper helper) {
        run(helper, network -> {
            add(helper, recipe(STICK, 4).crafting().in(Slot.exact(OAK_PLANKS, 2))
                    .override(0, new Recipe.SlotOverride.OpenTag(ItemTags.PLANKS)).build());
            NetworkGameTests.insert(network, BIRCH_PLANKS, 2);
            CraftingPlanner.Result result = CraftingPlanner.planNow(network, STICK, 4);
            helper.assertTrue(result.plan().complete(), "complete: " + result.plan().missing());
            helper.assertValueEqual(used(result, BIRCH_PLANKS), 2L, "birch planks reserved");
        });
    }

    /**
     * Fluid substitutes on: a water tag input of a recipe with a source recipe takes stored flowing water. With only
     * item substitutes on, the fluid input stays its picked water.
     */
    private static void fluidSubstitute(GameTestHelper helper) {
        run(helper, network -> {
            Recipe mud = recipe(MUD, 1).source("mud")
                    .in(new Slot(new PatternIngredient.FluidTag(FluidTags.WATER), WATER, 250)).in(Slot.exact(DIRT, 1))
                    .substitutes(false, true).build();
            add(helper, mud);
            NetworkGameTests.insert(network, FLOWING_WATER, 1000);
            NetworkGameTests.insert(network, DIRT, 4);
            CraftingPlanner.Result result = CraftingPlanner.planNow(network, MUD, 2);
            helper.assertTrue(result.plan().complete(), "complete: " + result.plan().missing());
            helper.assertValueEqual(used(result, FLOWING_WATER), 500L, "flowing water reserved");

            Recipe itemsOnly = new Recipe(mud.id(), mud.mode(), mud.inputs(), mud.picked(), mud.outputs(),
                    mud.recipeType(), mud.recipe(), mud.worker(), mud.priority(), true, mud.source(),
                    new Recipe.Substitutes(true, false), Map.of());
            helper.assertTrue(core(helper).update(itemsOnly), "fluid switch off");
            CraftingPlanner.Result off = CraftingPlanner.planNow(network, MUD, 2);
            helper.assertValueEqual(off.plan().missing().getLong(WATER), 500L, "only water counts");
        });
    }

    /**
     * Two binary trees of 511 steps made by book recipes, in a book of 2,000 enabled recipes (the rest more routes for
     * the stored leaves): the first with substitutes off, the second with item substitutes on and a plank tag input per
     * step from a source recipe, every plank stored. Capturing the snapshot and planning both stay within the provider
     * tree's budget. Plank items stay out of the trees, so the tag input never cuts a tree short. Runs in its own
     * batch.
     */
    private static void perf(GameTestHelper helper) {
        List<Item> items = new ArrayList<>();
        List<Item> planks = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item.builtInRegistryHolder().is(ItemTags.PLANKS)) {
                planks.add(item);
            } else if (!item.equals(Items.AIR) && items.size() < 2 * PERF_TREE) {
                items.add(item);
            }
        }
        List<Item> off = items.subList(0, PERF_TREE);
        List<Item> on = items.subList(PERF_TREE, 2 * PERF_TREE);
        int inner = (PERF_TREE - 1) / 2;
        setUp(helper);
        helper.startSequence().thenWaitUntil(() -> ready(helper)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, NetworkGameTests.at(1));
            for (int i = 0; i < inner; i++) {
                add(helper, recipe(item(off.get(i)), 1).crafting().in(Slot.exact(item(off.get(2 * i + 1)), 1))
                        .in(Slot.exact(item(off.get(2 * i + 2)), 1)).build());
                add(helper,
                        recipe(item(on.get(i)), 1).crafting().source("tree_" + i)
                                .in(Slot.exact(item(on.get(2 * i + 1)), 1)).in(Slot.exact(item(on.get(2 * i + 2)), 1))
                                .in(new Slot(new PatternIngredient.ItemTag(ItemTags.PLANKS), OAK_PLANKS, 1))
                                .substitutes(true, false).build());
            }
            int leaves = PERF_TREE - inner;
            for (int i = 2 * inner; i < PERF_RECIPES; i++) {
                List<Item> tree = i % 2 == 0 ? off : on;
                add(helper, recipe(item(tree.get(inner + i % leaves)), 1).in(Slot.exact(item(tree.get(i % inner)), 1))
                        .priority(i % 7).build());
            }
            for (int i = inner; i < PERF_TREE; i++) {
                NetworkGameTests.insert(network, item(off.get(i)), 64);
                NetworkGameTests.insert(network, item(on.get(i)), 64);
            }
            for (Item plank : planks) {
                NetworkGameTests.insert(network, item(plank), 1000);
            }
            helper.assertValueEqual(network.recipes().snapshot().size(), PERF_RECIPES, "every recipe indexed");
            StoredKey<ItemKey> offRoot = item(off.getFirst());
            StoredKey<ItemKey> onRoot = item(on.getFirst());
            CraftingPlanner.planNow(network, offRoot, 1);
            CraftingPlanner.planNow(network, onRoot, 1);
            PerfBudget.measureUnder(helper, PERF, BUDGET_NANOS, () -> {
                long start = System.nanoTime();
                CraftingPlanner.Result plain = CraftingPlanner.planNow(network, offRoot, 1);
                long between = System.nanoTime();
                CraftingPlanner.Result substituted = CraftingPlanner.planNow(network, onRoot, 1);
                long end = System.nanoTime();
                helper.assertTrue(plain.plan().complete(), "off complete: " + plain.plan().missing());
                helper.assertTrue(substituted.plan().complete(), "on complete: " + substituted.plan().missing());
                helper.assertValueEqual(plain.plan().steps().size(), PERF_TREE, "one step per item");
                helper.assertValueEqual(substituted.plan().steps().size(), PERF_TREE + inner,
                        "one step per item and one per plank input");
                rootRecipe(plain);
                rootRecipe(substituted);
                LOGGER.info(
                        "{}: {} + {} steps from {} book recipes against {} stored kinds in {} + {} ms (budget {} "
                                + "ms).",
                        PERF, plain.plan().steps().size(), substituted.plan().steps().size(), PERF_RECIPES,
                        network.contents().size(), (between - start) / 1e6, (end - between) / 1e6, BUDGET_NANOS / 1e6);
                return end - start;
            }, took -> "planning two trees took " + took / 1e6 + " ms");
        }).thenSucceed();
    }
}
