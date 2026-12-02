package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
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
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterBlockEntity;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterContent;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterCore;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.provider.StuckReason;
import dev.silencebound.maxtech.storage.crafting.worker.MachineRun;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerDispatch;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The Crafter as a Recipe Book worker (recipe book PR 6): crafting-table, stonecutting and smithing jobs from the book,
 * a recipe that no longer gives its output, the buffer dropping with the block, the item display, results left in the
 * buffer, the crafts-at-once limit, the label group and the research gate. Layout: a powered controller at x = 1, a
 * test storage device at x = 2, the Crafter at x = 3 and, for jobs, a CPU above x = 2 and the library at x = 4.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CrafterGameTests {
    private static final String[] NAMES = {"crafter_planks_job", "crafter_stonecutting_job", "crafter_smithing_job",
            "crafter_recipe_changed", "crafter_break_keeps_contents", "crafter_display", "crafter_returns_leftovers",
            "crafter_leftovers_back_off", "crafter_crafts_at_once", "crafter_group_label", "crafter_research_gate"};
    private static final StoredKey<ItemKey> LOG = StorageKeys.of(ItemKey.of(Items.OAK_LOG));
    private static final StoredKey<ItemKey> PLANKS = StorageKeys.of(ItemKey.of(Items.OAK_PLANKS));
    private static final StoredKey<ItemKey> STONE = StorageKeys.of(ItemKey.of(Items.STONE));
    private static final StoredKey<ItemKey> SLAB = StorageKeys.of(ItemKey.of(Items.STONE_SLAB));
    private static final StoredKey<ItemKey> TEMPLATE = StorageKeys
            .of(ItemKey.of(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE));
    private static final StoredKey<ItemKey> DIAMOND_SWORD = StorageKeys.of(ItemKey.of(Items.DIAMOND_SWORD));
    private static final StoredKey<ItemKey> NETHERITE = StorageKeys.of(ItemKey.of(Items.NETHERITE_INGOT));
    private static final StoredKey<ItemKey> NETHERITE_SWORD = StorageKeys.of(ItemKey.of(Items.NETHERITE_SWORD));
    private static final BlockPos CRAFTER = NetworkGameTests.at(3);
    private static final BlockPos LIBRARY = NetworkGameTests.at(4);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        CraftingTestContent.init();
        register(NAMES[0], helper -> job(helper, planks(), PLANKS, 8, List.of(LOG), 2));
        register(NAMES[1],
                helper -> job(helper, PatternTableGameTests.stonecuttingPattern(), SLAB, 6, List.of(STONE), 3));
        register(NAMES[2], helper -> job(helper, PatternTableGameTests.smithingPattern(), NETHERITE_SWORD, 1,
                List.of(TEMPLATE, DIAMOND_SWORD, NETHERITE), 1));
        register(NAMES[3], CrafterGameTests::recipeChanged);
        register(NAMES[4], CrafterGameTests::breakKeepsContents);
        register(NAMES[5], CrafterGameTests::display);
        register(NAMES[6], CrafterGameTests::returnsLeftovers);
        register(NAMES[7], CrafterGameTests::leftoversBackOff);
        register(NAMES[8], CrafterGameTests::craftsAtOnce);
        register(NAMES[9], CrafterGameTests::groupLabel);
        register(NAMES[10], CrafterGameTests::researchGate);
    }

    private CrafterGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("crafter"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            // The back-off test waits through the doubling retries up to the cap and then once more.
            int timeout = name.equals("crafter_leftovers_back_off") || name.equals("crafter_recipe_changed")
                    ? 900
                    : 400;
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), timeout);
        }
    }

    /** One oak log to four oak planks. */
    static CraftingPattern planks() {
        return new CraftingPattern(CraftingPattern.Kind.CRAFTING,
                List.of(new PatternInput(new PatternIngredient.Exact(LOG), 1, Optional.empty(), false)),
                List.of(new PatternOutput(PLANKS, 4, 1f)),
                Optional.of(ResourceLocation.withDefaultNamespace("crafting")),
                Optional.of(ResourceLocation.withDefaultNamespace("oak_planks")));
    }

    /** Controller, powered, the storage device and the Crafter. */
    private static CrafterBlockEntity setUp(GameTestHelper helper) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        return BookCrafting.crafter(helper, CRAFTER);
    }

    /** The Crafter's network once its worker is registered there; throws until then. */
    private static NetworkState network(CrafterBlockEntity crafter) {
        NetworkState network = crafter.network();
        if (network == null || !network.recipes().workers().contains(crafter.worker())) {
            throw new GameTestAssertException("the crafter is not a worker of a network yet");
        }
        return network;
    }

    private static Object2LongOpenHashMap<StoredKey<?>> inputs(StoredKey<?> key, long amount) {
        Object2LongOpenHashMap<StoredKey<?>> map = new Object2LongOpenHashMap<>();
        map.put(key, amount);
        return map;
    }

    private static int count(List<ItemStack> stacks, StoredKey<?> key) {
        int total = 0;
        for (ItemStack stack : stacks) {
            if (ItemKey.of(stack).equals(key.key())) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /**
     * A job for {@code count} of {@code output} from a book recipe: the Crafter crafts it from exactly the
     * {@code crafts} sets of {@code inputs} in storage; the job ends with the outputs stored, the inputs used up once,
     * the buffer empty and the MU paid per craft.
     */
    private static void job(GameTestHelper helper, CraftingPattern pattern, StoredKey<?> output, long count,
            List<StoredKey<?>> inputs, long crafts) {
        CrafterBlockEntity crafter = setUp(helper);
        BookCrafting.library(helper, LIBRARY);
        helper.setBlock(NetworkGameTests.at(2).above(), CpuContent.CORE_1.get());
        UUID[] id = new UUID[1];
        long[] energy = new long[1];
        Recipe recipe = BookCrafting.recipe(pattern);
        helper.startSequence().thenWaitUntil(() -> BookCrafting.book(helper, LIBRARY, List.of(recipe)))
                .thenExecute(() -> {
                    NetworkState network = network(crafter);
                    for (StoredKey<?> input : inputs) {
                        NetworkGameTests.insert(network, input, crafts);
                    }
                    CraftingPlanner.Result plan = CraftingPlanner.planNow(network, output, count);
                    helper.assertTrue(plan.plan().complete(), "the plan is complete");
                    energy[0] = network.storedEnergy();
                    JobQueue.Submission submission = JobQueue.submit(network, network.nodes().iterator().nextLong(),
                            plan, JobQueue.Request.player(UUID.randomUUID()));
                    id[0] = submission.job()
                            .orElseThrow(() -> new GameTestAssertException(("refused: " + submission.refusal()))).id();
                }).thenWaitUntil(() -> {
                    NetworkState network = network(crafter);
                    helper.assertTrue(CraftingJobs.get(helper.getLevel()).get(id[0]) == null, "the job finished");
                    helper.assertValueEqual(network.contents().amount(output), count, "the outputs stored");
                    for (StoredKey<?> input : inputs) {
                        helper.assertValueEqual(network.contents().amount(input), 0L, input + " used up");
                    }
                    helper.assertTrue(crafter.core().contents().isEmpty(), "the buffer emptied into the network");
                }).thenExecute(() -> {
                    NetworkState network = network(crafter);
                    long paid = energy[0] - network.storedEnergy();
                    long perCraft = StorageServerConfig.CRAFTING_CRAFTER_ENERGY_PER_CRAFT.getAsLong();
                    helper.assertTrue(perCraft > 0, "a craft costs MU by default");
                    helper.assertTrue(paid >= crafts * perCraft, "the crafts were paid, " + paid);
                    helper.assertValueEqual(crafter.worker().status(), Worker.Status.IDLE, "idle again");
                }).thenSucceed();
    }

    /**
     * A stonecutting recipe whose game recipe gives another count (as after a datapack change) is refused whole:
     * nothing crafted, nothing taken, the Crafter names the reason and is stuck; after its retry wait it takes the real
     * recipe.
     */
    private static void recipeChanged(GameTestHelper helper) {
        CraftingPattern real = PatternTableGameTests.stonecuttingPattern();
        CraftingPattern wrongCount = new CraftingPattern(CraftingPattern.Kind.CRAFTING, real.inputs(),
                List.of(new PatternOutput(SLAB, 3, 1f)), real.recipeType(), real.recipe());
        Recipe wrong = BookCrafting.recipe(wrongCount);
        Recipe right = BookCrafting.recipe(real);
        CrafterBlockEntity crafter = setUp(helper);
        Object2LongOpenHashMap<StoredKey<?>> stone = inputs(STONE, 1);
        helper.startSequence().thenWaitUntil(() -> network(crafter)).thenExecute(() -> {
            NetworkState network = network(crafter);
            helper.assertValueEqual(WorkerDispatch.dispatch(network, wrong, wrongCount, 1, stone), 0,
                    "a recipe that makes another count");
            helper.assertValueEqual(stone.getLong(STONE), 1L, "the input stays with the job");
            helper.assertTrue(crafter.worker().stuck() == StuckReason.RECIPE_CHANGED, "the reason is named");
            helper.assertValueEqual(crafter.worker().status(), Worker.Status.STUCK, "stuck");
            helper.assertTrue(crafter.core().contents().isEmpty(), "nothing crafted");
            helper.assertValueEqual(WorkerDispatch.dispatch(network, right, real, 1, stone), 0,
                    "stuck: the real recipe waits");
        }).thenWaitUntil(() -> helper.assertTrue(crafter.worker().stuck() == null, "looked again")).thenExecute(() -> {
            NetworkState network = network(crafter);
            helper.assertValueEqual(WorkerDispatch.dispatch(network, right, real, 1, stone), 1, "the real recipe runs");
            helper.assertValueEqual(stone.getLong(STONE), 0L, "its input handed over");
        }).thenSucceed();
    }

    /**
     * Broken with a crafted batch still in its buffer (crafted straight through its core, so no output task has pulled
     * it yet), the Crafter drops one item holding it; placed again, it has it back. The batch's inputs were used once:
     * nothing of them is in the item.
     */
    private static void breakKeepsContents(GameTestHelper helper) {
        CrafterBlockEntity crafter = setUp(helper);
        helper.startSequence().thenWaitUntil(() -> network(crafter)).thenExecute(() -> {
            NetworkState network = network(crafter);
            helper.assertTrue(
                    crafter.core().craft(helper.getLevel(), planks(), 2, inputs(LOG, 2), network, crafter.deviceLink()),
                    "crafted into the buffer");
            helper.assertValueEqual(count(crafter.core().contents(), PLANKS), 8, "eight planks wait");
            BlockPos absolute = helper.absolutePos(CRAFTER);
            List<ItemStack> drops = Block.getDrops(helper.getBlockState(CRAFTER), helper.getLevel(), absolute, crafter);
            helper.assertValueEqual(drops.size(), 1, "one item drops");
            ItemStack drop = drops.getFirst();
            helper.assertTrue(drop.is(CrafterContent.CRAFTER.get().asItem()), "the crafter itself");
            ItemContainerContents buffer = drop.get(ModDataComponents.CRAFTER_BUFFER.get());
            helper.assertValueEqual(
                    buffer == null ? 0 : count(buffer.nonEmptyStream().map(ItemStack::copy).toList(), PLANKS), 8,
                    "the planks in the item");
            helper.assertValueEqual(
                    buffer == null ? 0 : count(buffer.nonEmptyStream().map(ItemStack::copy).toList(), LOG), 0,
                    "no input kept");
            BlockPos again = NetworkGameTests.at(6);
            helper.setBlock(again, CrafterContent.CRAFTER.get());
            CrafterBlockEntity placed = GameTestHelpers.getBlockEntity(helper, again, CrafterBlockEntity.class);
            placed.applyComponentsFromItemStack(drop);
            helper.assertValueEqual(count(placed.core().contents(), PLANKS), 8, "the planks are back");
        }).thenSucceed();
    }

    /**
     * The item display: a batch sets the crafting item, the client update carries it, and once
     * {@link CrafterCore#DISPLAY_TICKS} pass without a batch it clears, the update too.
     */
    private static void display(GameTestHelper helper) {
        CrafterBlockEntity crafter = setUp(helper);
        Recipe planks = BookCrafting.recipe(planks());
        helper.startSequence().thenWaitUntil(() -> network(crafter)).thenExecute(() -> {
            NetworkState network = network(crafter);
            helper.assertTrue(crafter.craftingItem().isEmpty(), "the crafter shows nothing while idle");
            helper.assertTrue(
                    helper.getBlockState(CRAFTER).isRedstoneConductor(helper.getLevel(), helper.absolutePos(CRAFTER)),
                    "the see-through crafter still conducts redstone");
            helper.assertValueEqual(WorkerDispatch.dispatch(network, planks, planks(), 1, inputs(LOG, 1)), 1, "planks");
            helper.assertTrue(crafter.craftingItem().is(Items.OAK_PLANKS), "the crafter shows the planks");
            helper.assertTrue(update(helper, crafter).contains("crafting"), "the update carries it");
        }).thenIdle(CrafterCore.DISPLAY_TICKS + 1).thenExecute(() -> {
            helper.assertTrue(crafter.craftingItem().isEmpty(), "the crafter clears once idle");
            helper.assertFalse(update(helper, crafter).contains("crafting"), "the update clears it");
        }).thenSucceed();
    }

    /**
     * Results in the Crafter's buffer without a batch in flight (the network had no room when they were made) go to the
     * network on the next wake of its output task, without waiting for another batch.
     */
    private static void returnsLeftovers(GameTestHelper helper) {
        CrafterBlockEntity crafter = setUp(helper);
        helper.startSequence().thenWaitUntil(() -> network(crafter)).thenExecute(() -> {
            NetworkState network = network(crafter);
            helper.assertTrue(
                    crafter.core().craft(helper.getLevel(), planks(), 2, inputs(LOG, 2), network, crafter.deviceLink()),
                    "crafted straight into the buffer");
            crafter.worker().run().wake();
        }).thenWaitUntil(() -> {
            NetworkState network = network(crafter);
            helper.assertValueEqual(network.contents().amount(PLANKS), 8L, "the planks reached the network");
            helper.assertTrue(crafter.core().isEmpty(), "the buffer is empty");
        }).thenSucceed();
    }

    /**
     * A Crafter on a network without storage holds results nobody takes: its output task retries with a delay that
     * doubles from the pull interval on each run that moves nothing, up to {@link MachineRun#MAX_LEFTOVER_TICKS}. Once
     * a storage device joins, the results reach the network within the cap and the delay resets.
     */
    private static void leftoversBackOff(GameTestHelper helper) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        CrafterBlockEntity crafter = BookCrafting.crafter(helper, NetworkGameTests.at(2));
        List<Integer> delays = new ArrayList<>();
        long[] joined = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(crafter.network() != null, "on a network"))
                .thenExecute(() -> {
                    NetworkState network = crafter.network();
                    helper.assertTrue(network != null && crafter.core().craft(helper.getLevel(), planks(), 2,
                            inputs(LOG, 2), network, crafter.deviceLink()), "crafted into the buffer");
                    crafter.worker().run().wake();
                }).thenWaitUntil(() -> {
                    int delay = crafter.worker().run().leftoverDelay();
                    if (delay > 0 && (delays.isEmpty() || delays.getLast() != delay)) {
                        delays.add(delay);
                    }
                    helper.assertValueEqual(delay, MachineRun.MAX_LEFTOVER_TICKS, "the delay reached the cap");
                }).thenExecute(() -> {
                    helper.assertTrue(delays.size() >= 3, "several retries, " + delays);
                    for (int i = 1; i < delays.size(); i++) {
                        helper.assertTrue(delays.get(i) > delays.get(i - 1), "each retry waits longer, " + delays);
                    }
                    helper.assertValueEqual(count(crafter.core().contents(), PLANKS), 8, "the planks still wait");
                    NetworkGameTests.device(helper, NetworkGameTests.at(3));
                    joined[0] = helper.getTick();
                }).thenWaitUntil(() -> {
                    NetworkState network = crafter.network();
                    helper.assertTrue(network != null && network.contents().amount(PLANKS) == 8L,
                            "the planks reached the network");
                }).thenExecute(() -> {
                    helper.assertTrue(helper.getTick() - joined[0] <= MachineRun.MAX_LEFTOVER_TICKS + 5,
                            "picked up within the cap, after " + (helper.getTick() - joined[0]));
                    helper.assertTrue(crafter.core().isEmpty(), "the buffer is empty");
                    helper.assertValueEqual(crafter.worker().run().leftoverDelay(), 0, "the delay reset");
                }).thenSucceed();
    }

    /**
     * Each Crafter takes {@code crafting.crafterCraftsAtOnce} crafts (1 by default) until they are in the network: a
     * step of five goes one to each of two Crafters, the rest stays with the job; once the results are in, both take
     * one again.
     */
    private static void craftsAtOnce(GameTestHelper helper) {
        CrafterBlockEntity first = setUp(helper);
        CrafterBlockEntity second = BookCrafting.crafter(helper, CRAFTER.north());
        Recipe planks = BookCrafting.recipe(planks());
        Object2LongOpenHashMap<StoredKey<?>> logs = inputs(LOG, 5);
        helper.startSequence().thenWaitUntil(() -> {
            network(first);
            network(second);
        }).thenExecute(() -> {
            NetworkState network = network(first);
            helper.assertValueEqual(first.worker().parallel(), 1, "one craft at once by default");
            helper.assertValueEqual(WorkerDispatch.dispatch(network, planks, planks(), 5, logs), 2,
                    "one craft to each Crafter");
            helper.assertValueEqual(logs.getLong(LOG), 3L, "three logs stay with the job");
            helper.assertValueEqual(first.worker().inFlight(), 1, "the first runs one");
            helper.assertValueEqual(second.worker().inFlight(), 1, "the second runs one");
            helper.assertValueEqual(first.worker().status(), Worker.Status.BUSY, "busy");
            helper.assertFalse(first.worker().canAccept(planks), "a busy Crafter takes no more");
        }).thenWaitUntil(() -> {
            helper.assertValueEqual(network(first).contents().amount(PLANKS), 8L, "both crafts in the network");
            helper.assertValueEqual(first.worker().status(), Worker.Status.IDLE, "idle again");
        }).thenExecute(() -> helper.assertValueEqual(WorkerDispatch.dispatch(network(first), planks, planks(), 3, logs),
                2, "one each again")).thenSucceed();
    }

    /**
     * A recipe for Crafters labelled "planks" runs only on a Crafter with that label (in any case); a recipe for any
     * Crafter runs on the labelled one too. Relabelling tells the network, so the book plans with the new label.
     */
    private static void groupLabel(GameTestHelper helper) {
        CrafterBlockEntity labelled = setUp(helper);
        CrafterBlockEntity plain = BookCrafting.crafter(helper, CRAFTER.north());
        labelled.setLabel(DeviceLabel.of("Planks", DyeColor.WHITE));
        WorkerType group = new WorkerType.Crafter(Optional.of("planks"));
        Recipe grouped = BookCrafting.recipe(planks(), group);
        Recipe any = BookCrafting.recipe(planks());
        helper.startSequence().thenWaitUntil(() -> {
            network(labelled);
            network(plain);
        }).thenExecute(() -> {
            helper.assertTrue(labelled.worker().runs(group), "the labelled Crafter is in the group");
            helper.assertFalse(plain.worker().runs(group), "the plain one is not");
            helper.assertTrue(labelled.worker().runs(WorkerType.crafter()), "any Crafter includes the labelled one");
            helper.assertTrue(plain.worker().runs(WorkerType.crafter()), "and the plain one");
            NetworkState network = network(labelled);
            helper.assertValueEqual(WorkerDispatch.dispatch(network, grouped, planks(), 2, inputs(LOG, 2)), 1,
                    "the grouped recipe goes to the labelled Crafter only");
            helper.assertValueEqual(labelled.worker().inFlight(), 1, "the labelled one runs it");
            helper.assertValueEqual(plain.worker().inFlight(), 0, "the plain one does not");
            helper.assertValueEqual(WorkerDispatch.dispatch(network, any, planks(), 1, inputs(LOG, 1)), 1,
                    "a recipe for any Crafter finds the free one");
            helper.assertValueEqual(plain.worker().inFlight(), 1, "the plain one runs it");
        }).thenSucceed();
    }

    /**
     * Owned by a player whose team lacks the Interface research, the Crafter registers no worker; once the team has it,
     * the worker is registered without any other change. Revoked again, the next dispatch refuses and the network drops
     * the worker.
     */
    private static void researchGate(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "crafter_research");
        ResearchState team = dev.silencebound.maxtech.storage.research.StorageResearch.team(owner);
        CrafterBlockEntity crafter = setUp(helper);
        BlockState state = helper.getBlockState(CRAFTER);
        state.getBlock().setPlacedBy(helper.getLevel(), helper.absolutePos(CRAFTER), state, owner, ItemStack.EMPTY);
        Recipe planks = BookCrafting.recipe(planks());
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(crafter.network() != null, "joined")).thenIdle(20)
                .thenExecute(() -> {
                    NetworkState network = crafter.network();
                    helper.assertTrue(network != null && !network.recipes().workers().contains(crafter.worker()),
                            "no worker without the research");
                    helper.assertTrue(crafter.workers().isEmpty(), "none offered");
                    Research.addPoints(team, 1000);
                    helper.assertValueEqual(Research.spendPoints(team, MaxtechStorage.id("port_tier_2")),
                            Research.Result.DONE, "Port Tier 2");
                    helper.assertValueEqual(Research.spendPoints(team, MaxtechStorage.id("interface")),
                            Research.Result.DONE, "Interface");
                }).thenWaitUntil(() -> network(crafter)).thenExecute(() -> {
                    Research.revoke(team, MaxtechStorage.id("interface"));
                    NetworkState network = network(crafter);
                    helper.assertFalse(crafter.worker().canAccept(planks), "refused once revoked");
                    helper.assertFalse(network.recipes().workers().contains(crafter.worker()),
                            "the network dropped the worker");
                }).thenSucceed();
    }

    private static CompoundTag update(GameTestHelper helper, CrafterBlockEntity entity) {
        return entity.getUpdateTag(helper.getLevel().registryAccess());
    }
}
