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
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterCards;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterContent;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterCore;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.CraftingRuns;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.job.JobRun;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.worker.StuckReason;
import dev.silencebound.maxtech.storage.crafting.worker.MachineRun;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerDispatch;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortSpeed;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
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
            "crafter_leftovers_back_off", "crafter_crafts_at_once", "crafter_group_label", "crafter_research_gate",
            "crafter_broken_in_flight", "crafter_lost_cancelled", "crafter_speed_cards", "crafter_piston_blocked",
            "crafter_unload_keeps_batch", "crafter_creative_drop", "crafter_moved_drops_batch",
            "crafter_split_moves_origin"};
    /** Runs with {@code crafting.crafterSpeedCards.slots} lowered to 1. */
    private static final String LOWERED_SLOTS = "crafter_lowered_card_slots";
    private static final StoredKey<ItemKey> LOG = StorageKeys.of(ItemKey.of(Items.OAK_LOG));
    private static final StoredKey<ItemKey> PLANKS = StorageKeys.of(ItemKey.of(Items.OAK_PLANKS));
    private static final StoredKey<ItemKey> STONE = StorageKeys.of(ItemKey.of(Items.STONE));
    private static final StoredKey<ItemKey> SLAB = StorageKeys.of(ItemKey.of(Items.STONE_SLAB));
    private static final StoredKey<ItemKey> TEMPLATE = StorageKeys
            .of(ItemKey.of(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE));
    private static final StoredKey<ItemKey> DIAMOND_SWORD = StorageKeys.of(ItemKey.of(Items.DIAMOND_SWORD));
    private static final StoredKey<ItemKey> NETHERITE = StorageKeys.of(ItemKey.of(Items.NETHERITE_INGOT));
    private static final StoredKey<ItemKey> NETHERITE_SWORD = StorageKeys.of(ItemKey.of(Items.NETHERITE_SWORD));
    private static final StoredKey<ItemKey> HONEY = StorageKeys.of(ItemKey.of(Items.HONEY_BOTTLE));
    private static final StoredKey<ItemKey> SUGAR = StorageKeys.of(ItemKey.of(Items.SUGAR));
    private static final StoredKey<ItemKey> BOTTLE = StorageKeys.of(ItemKey.of(Items.GLASS_BOTTLE));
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
        register(NAMES[11], CrafterGameTests::brokenInFlight);
        register(NAMES[12], CrafterGameTests::lostCancelled);
        register(NAMES[13], CrafterGameTests::speedCards);
        register(NAMES[14], CrafterGameTests::pistonBlocked);
        register(NAMES[15], CrafterGameTests::unloadKeepsBatch);
        register(NAMES[16], CrafterGameTests::creativeDrop);
        register(NAMES[17], CrafterGameTests::movedDropsBatch);
        register(NAMES[18], CrafterGameTests::splitMovesOrigin);
        register(LOWERED_SLOTS, CrafterGameTests::loweredCardSlots);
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
        StorageTests.test(event,
                event.registerEnvironment(MaxtechStorage.id("crafter_one_card_slot"),
                        new StorageTestEnvironment("crafting.crafterSpeedCards.slots", "1", false)),
                LOWERED_SLOTS, MaxtechStorage.id("empty_16x12x16"), 200);
    }

    /** One oak log to four oak planks. */
    static CraftingPattern planks() {
        return new CraftingPattern(CraftingPattern.Kind.CRAFTING,
                List.of(new PatternInput(new PatternIngredient.Exact(LOG), 1, Optional.empty(), false)),
                List.of(new PatternOutput(PLANKS, 4, 1f)),
                Optional.of(ResourceLocation.withDefaultNamespace("crafting")),
                Optional.of(ResourceLocation.withDefaultNamespace("oak_planks")));
    }

    /** One honey bottle to three sugar, leaving the glass bottle as a crafting remainder. */
    static CraftingPattern sugar() {
        return new CraftingPattern(CraftingPattern.Kind.CRAFTING,
                List.of(new PatternInput(new PatternIngredient.Exact(HONEY), 1, Optional.empty(), false)),
                List.of(new PatternOutput(SUGAR, 3, 1f)),
                Optional.of(ResourceLocation.withDefaultNamespace("crafting")),
                Optional.of(ResourceLocation.withDefaultNamespace("sugar_from_honey_bottle")));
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

    /** For a job: the powered network with the Crafter, a CPU and the library; returns the storage device. */
    private static TestStorage.TestDevice jobSetUp(GameTestHelper helper) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        TestStorage.TestDevice device = NetworkGameTests.device(helper, NetworkGameTests.at(2));
        BookCrafting.crafter(helper, CRAFTER);
        BookCrafting.library(helper, LIBRARY);
        helper.setBlock(NetworkGameTests.at(2).above(), CpuContent.CORE_1.get());
        return device;
    }

    private static UUID submit(GameTestHelper helper, NetworkState network, StoredKey<?> output, long count) {
        // The job's origin is a block no test removes (the storage device), so each test controls where it is.
        return submit(helper, network, output, count, NetworkGameTests.at(2));
    }

    private static UUID submit(GameTestHelper helper, NetworkState network, StoredKey<?> output, long count,
            BlockPos at) {
        CraftingPlanner.Result plan = CraftingPlanner.planNow(network, output, count);
        helper.assertTrue(plan.plan().complete(), "the plan is complete");
        long origin = helper.absolutePos(at).asLong();
        JobQueue.Submission submission = JobQueue.submit(network, origin, plan,
                JobQueue.Request.player(UUID.randomUUID()));
        return submission.job().orElseThrow(() -> new GameTestAssertException("refused: " + submission.refusal())).id();
    }

    private static JobRun run(GameTestHelper helper, UUID id) {
        JobRun run = CraftingRuns.get(helper.getLevel()).get(id);
        if (run == null) {
            throw new GameTestAssertException("no run for the job");
        }
        return run;
    }

    private static CrafterBlockEntity crafterAt(GameTestHelper helper) {
        return GameTestHelpers.getBlockEntity(helper, CRAFTER, CrafterBlockEntity.class);
    }

    /**
     * Broken with a batch in flight (storage takes none of its results), the Crafter drops the results in its item and
     * the job counts the craft as lost: not sent, its glass bottle no longer expected, so the retry on a new Crafter
     * expects one bottle, not two. The retry takes the spare honey, and the job ends with the sugar stored.
     */
    private static void brokenInFlight(GameTestHelper helper) {
        TestStorage.TestDevice device = jobSetUp(helper);
        Recipe recipe = BookCrafting.recipe(sugar());
        UUID[] id = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> BookCrafting.book(helper, LIBRARY, List.of(recipe)))
                .thenExecute(() -> {
                    NetworkState network = network(crafterAt(helper));
                    NetworkGameTests.insert(network, HONEY, 2);
                    device.provider.refuseInserts = true;
                    id[0] = submit(helper, network, SUGAR, 3);
                }).thenWaitUntil(() -> helper.assertTrue(crafterAt(helper).worker().inFlight() > 0, "crafting"))
                .thenExecute(() -> {
                    JobRun run = run(helper, id[0]);
                    helper.assertValueEqual(run.extras().getLong(BOTTLE), 1L, "the bottle is expected back");
                    List<ItemStack> drops = Block.getDrops(helper.getBlockState(CRAFTER), helper.getLevel(),
                            helper.absolutePos(CRAFTER), crafterAt(helper));
                    helper.assertValueEqual(drops.size(), 1, "one item drops");
                    ItemContainerContents buffer = drops.getFirst().get(ModDataComponents.CRAFTER_BUFFER.get());
                    List<ItemStack> held = buffer == null
                            ? List.of()
                            : buffer.nonEmptyStream().map(ItemStack::copy).toList();
                    helper.assertValueEqual(count(held, SUGAR), 3, "the dropped item holds the sugar");
                    helper.assertValueEqual(count(held, BOTTLE), 1, "and the bottle");
                    helper.destroyBlock(CRAFTER);
                    helper.assertValueEqual(run.sent(0), 0L, "the lost craft counts as not sent");
                    helper.assertValueEqual(run.extras().getLong(BOTTLE), 0L, "its bottle is no longer expected");
                    device.provider.refuseInserts = false;
                    BookCrafting.crafter(helper, CRAFTER);
                }).thenWaitUntil(() -> helper.assertTrue(CraftingJobs.get(helper.getLevel()).get(id[0]) == null,
                        "the job finished"))
                .thenExecute(() -> {
                    NetworkState network = network(crafterAt(helper));
                    helper.assertValueEqual(network.contents().amount(SUGAR), 3L, "the sugar, crafted again");
                    helper.assertValueEqual(network.contents().amount(HONEY), 0L, "the retry took the spare honey");
                    helper.assertValueEqual(network.contents().amount(BOTTLE), 1L, "the retry's bottle");
                }).thenSucceed();
    }

    /**
     * A Crafter broken with the batch of a job cancelled meanwhile leaves the job alone: the job ends cancelled, and
     * nothing takes the spare log from storage for a retry.
     */
    private static void lostCancelled(GameTestHelper helper) {
        TestStorage.TestDevice device = jobSetUp(helper);
        Recipe recipe = BookCrafting.recipe(planks());
        UUID[] id = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> BookCrafting.book(helper, LIBRARY, List.of(recipe)))
                .thenExecute(() -> {
                    NetworkState network = network(crafterAt(helper));
                    NetworkGameTests.insert(network, LOG, 3);
                    device.provider.refuseInserts = true;
                    id[0] = submit(helper, network, PLANKS, 8);
                }).thenWaitUntil(() -> helper.assertTrue(crafterAt(helper).worker().inFlight() > 0, "crafting"))
                .thenExecute(() -> helper.assertTrue(JobQueue.cancel(helper.getLevel(), id[0]), "cancelled"))
                .thenWaitUntil(() -> helper.assertTrue(CraftingRuns.get(helper.getLevel()).get(id[0]) == null,
                        "the job ended"))
                .thenExecute(() -> {
                    NetworkState network = network(crafterAt(helper));
                    helper.assertValueEqual(network.contents().amount(LOG), 1L, "the spare log");
                    CrafterBlockEntity crafter = crafterAt(helper);
                    helper.assertTrue(crafter.worker().inFlight() > 0, "the batch is still in the Crafter");
                    helper.destroyBlock(CRAFTER);
                    helper.assertValueEqual(crafter.worker().inFlight(), 0, "the broken Crafter let go of its batch");
                    helper.assertTrue(CraftingRuns.get(helper.getLevel()).get(id[0]) == null, "no run came back");
                    helper.assertValueEqual(network.contents().amount(LOG), 1L, "the spare log stays");
                }).thenIdle(10).thenExecute(() -> helper
                        .assertTrue(CraftingJobs.get(helper.getLevel()).get(id[0]) == null, "the job stays ended"))
                .thenSucceed();
    }

    /**
     * Nothing can push a Crafter with a batch in flight (a moved block entity would keep the batch and its results
     * while the job sends the batch again): it says so to movers, a piston leaves it, and the sugar ends up stored
     * exactly once. (Vanilla pistons never move block entities; the flag guards other movers.)
     */
    private static void pistonBlocked(GameTestHelper helper) {
        TestStorage.TestDevice device = jobSetUp(helper);
        Recipe recipe = BookCrafting.recipe(sugar());
        UUID[] id = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> BookCrafting.book(helper, LIBRARY, List.of(recipe)))
                .thenExecute(() -> {
                    NetworkState network = network(crafterAt(helper));
                    NetworkGameTests.insert(network, HONEY, 1);
                    device.provider.refuseInserts = true;
                    id[0] = submit(helper, network, SUGAR, 3);
                }).thenWaitUntil(() -> helper.assertTrue(crafterAt(helper).worker().inFlight() > 0, "crafting"))
                .thenExecute(() -> {
                    BlockPos piston = CRAFTER.south();
                    helper.setBlock(piston,
                            Blocks.PISTON.defaultBlockState().setValue(DirectionalBlock.FACING, Direction.NORTH));
                    helper.setBlock(piston.south(), Blocks.REDSTONE_BLOCK);
                }).thenIdle(20).thenExecute(() -> {
                    helper.assertTrue(helper.getBlockState(CRAFTER).getPistonPushReaction() == PushReaction.BLOCK,
                            "movers are told not to push it");
                    helper.assertBlock(CRAFTER, block -> block == CrafterContent.CRAFTER.get(),
                            () -> "the Crafter stayed");
                    helper.assertBlockNotPresent(CrafterContent.CRAFTER.get(), CRAFTER.north());
                    device.provider.refuseInserts = false;
                }).thenWaitUntil(() -> helper.assertTrue(CraftingJobs.get(helper.getLevel()).get(id[0]) == null,
                        "the job finished"))
                .thenExecute(() -> {
                    NetworkState network = network(crafterAt(helper));
                    helper.assertValueEqual(network.contents().amount(SUGAR), 3L, "the sugar exactly once");
                    helper.assertValueEqual(network.contents().amount(HONEY), 0L, "the one honey was used once");
                }).thenSucceed();
    }

    /**
     * Speed cards: each card in the Crafter's slots multiplies its crafts at once by
     * {@code crafting.crafterSpeedCards.multiplier}, so one dispatch hands it that many; only speed cards fit, and the
     * cards drop with the block and come back when it is placed.
     */
    private static void speedCards(GameTestHelper helper) {
        CrafterBlockEntity crafter = setUp(helper);
        Recipe planks = BookCrafting.recipe(planks());
        helper.startSequence().thenWaitUntil(() -> network(crafter)).thenExecute(() -> {
            CrafterCards cards = crafter.worker().cards();
            helper.assertTrue(CrafterCards.slots() >= 2, "room for two cards by default");
            helper.assertFalse(cards.canPlaceItem(0, new ItemStack(Items.STONE)), "only speed cards fit");
            cards.setItem(0, new ItemStack(PortContent.SPEED_CARD.get()));
            cards.setItem(1, new ItemStack(PortContent.SPEED_CARD.get()));
            int expected = (int) PortSpeed.rate(StorageServerConfig.CRAFTING_CRAFTER_CRAFTS_AT_ONCE.getAsInt(), 2,
                    StorageServerConfig.CRAFTING_CRAFTER_SPEED_CARD_MULTIPLIER.getAsDouble());
            helper.assertTrue(expected > 1, "cards raise the crafts at once");
            helper.assertValueEqual(crafter.worker().parallel(), expected, "two cards");
            NetworkState network = network(crafter);
            helper.assertValueEqual(
                    WorkerDispatch.dispatch(network, planks, planks(), expected + 1, inputs(LOG, expected + 1)),
                    expected, "one dispatch hands it that many crafts");
            List<ItemStack> drops = Block.getDrops(helper.getBlockState(CRAFTER), helper.getLevel(),
                    helper.absolutePos(CRAFTER), crafter);
            ItemStack drop = drops.getFirst();
            helper.assertValueEqual(drop.get(ModDataComponents.CRAFTER_SPEED_CARDS.get()), 2, "the cards in the item");
            BlockPos again = NetworkGameTests.at(6);
            helper.setBlock(again, CrafterContent.CRAFTER.get());
            CrafterBlockEntity placed = GameTestHelpers.getBlockEntity(helper, again, CrafterBlockEntity.class);
            placed.applyComponentsFromItemStack(drop);
            helper.assertValueEqual(placed.worker().cards().held(), 2, "the cards are back");
        }).thenSucceed();
    }

    /**
     * A chunk unloading with a batch in the Crafter is no break: the batch stays in flight and the job still counts it
     * as sent, so it is not crafted a second time.
     */
    private static void unloadKeepsBatch(GameTestHelper helper) {
        TestStorage.TestDevice device = jobSetUp(helper);
        Recipe recipe = BookCrafting.recipe(sugar());
        UUID[] id = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> BookCrafting.book(helper, LIBRARY, List.of(recipe)))
                .thenExecute(() -> {
                    NetworkState network = network(crafterAt(helper));
                    NetworkGameTests.insert(network, HONEY, 2);
                    device.provider.refuseInserts = true;
                    id[0] = submit(helper, network, SUGAR, 3);
                }).thenWaitUntil(() -> helper.assertTrue(crafterAt(helper).worker().inFlight() > 0, "crafting"))
                .thenExecute(() -> {
                    CrafterBlockEntity crafter = crafterAt(helper);
                    NetworkState network = network(crafter);
                    JobRun run = run(helper, id[0]);
                    helper.assertValueEqual(run.sent(0), 1L, "one craft sent");
                    // What NeoForge does when the chunk goes: the unload hook, then removal.
                    crafter.onChunkUnloaded();
                    crafter.setRemoved();
                    helper.assertTrue(crafter.worker().inFlight() > 0, "the batch stays in the Crafter");
                    helper.assertValueEqual(run.sent(0), 1L, "the job still counts it as sent");
                    helper.assertValueEqual(network.contents().amount(HONEY), 1L, "no retry took the spare honey");
                    JobQueue.cancel(helper.getLevel(), id[0]);
                }).thenSucceed();
    }

    /**
     * A creative player breaking a Crafter that holds results and cards gets it as an item with both, like a shulker
     * box; an empty Crafter broken in creative drops nothing.
     */
    private static void creativeDrop(GameTestHelper helper) {
        CrafterBlockEntity crafter = setUp(helper);
        helper.startSequence().thenWaitUntil(() -> network(crafter)).thenExecute(() -> {
            NetworkState network = network(crafter);
            helper.assertTrue(
                    crafter.core().craft(helper.getLevel(), planks(), 1, inputs(LOG, 1), network, crafter.deviceLink()),
                    "crafted into the buffer");
            crafter.worker().cards().setItem(0, new ItemStack(PortContent.SPEED_CARD.get()));
            Player creative = helper.makeMockPlayer(GameType.CREATIVE);
            // The mock player's abilities do not follow its game mode.
            creative.getAbilities().instabuild = true;
            BlockState state = helper.getBlockState(CRAFTER);
            BlockPos absolute = helper.absolutePos(CRAFTER);
            state.getBlock().playerWillDestroy(helper.getLevel(), absolute, state, creative);
            helper.getLevel().removeBlock(absolute, false);
            List<ItemStack> dropped = droppedCrafters(helper, CRAFTER);
            helper.assertValueEqual(dropped.size(), 1, "one Crafter dropped");
            ItemStack drop = dropped.getFirst();
            ItemContainerContents buffer = drop.get(ModDataComponents.CRAFTER_BUFFER.get());
            helper.assertValueEqual(
                    buffer == null ? 0 : count(buffer.nonEmptyStream().map(ItemStack::copy).toList(), PLANKS), 4,
                    "the planks in the item");
            helper.assertValueEqual(drop.get(ModDataComponents.CRAFTER_SPEED_CARDS.get()), 1, "the card in the item");

            BlockPos empty = NetworkGameTests.at(6);
            CrafterBlockEntity plain = BookCrafting.crafter(helper, empty);
            BlockState plainState = plain.getBlockState();
            plainState.getBlock().playerWillDestroy(helper.getLevel(), helper.absolutePos(empty), plainState, creative);
            helper.getLevel().removeBlock(helper.absolutePos(empty), false);
            helper.assertTrue(droppedCrafters(helper, empty).isEmpty(), "an empty Crafter drops nothing");
        }).thenSucceed();
    }

    /** The Crafter items lying around {@code pos}, which are taken away. */
    private static List<ItemStack> droppedCrafters(GameTestHelper helper, BlockPos pos) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemEntity entity : helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(pos)).inflate(1))) {
            if (entity.getItem().is(CrafterContent.CRAFTER.get().asItem())) {
                out.add(entity.getItem().copy());
            }
            entity.discard();
        }
        return out;
    }

    /**
     * Lowering {@code crafting.crafterSpeedCards.slots} to 1 leaves a Crafter's four cards in it (and in its item), but
     * only the card in the first slot speeds it up.
     */
    private static void loweredCardSlots(GameTestHelper helper) {
        CrafterBlockEntity crafter = setUp(helper);
        helper.startSequence().thenWaitUntil(() -> network(crafter)).thenExecute(() -> {
            helper.assertValueEqual(CrafterCards.slots(), 1, "one slot");
            CrafterCards cards = crafter.worker().cards();
            for (int i = 0; i < CrafterCards.MAX_SLOTS; i++) {
                cards.setItem(i, new ItemStack(PortContent.SPEED_CARD.get()));
            }
            helper.assertValueEqual(cards.held(), CrafterCards.MAX_SLOTS, "all cards kept");
            helper.assertValueEqual(cards.active(), 1, "one card counts");
            int expected = (int) PortSpeed.rate(StorageServerConfig.CRAFTING_CRAFTER_CRAFTS_AT_ONCE.getAsInt(), 1,
                    StorageServerConfig.CRAFTING_CRAFTER_SPEED_CARD_MULTIPLIER.getAsDouble());
            helper.assertValueEqual(crafter.worker().parallel(), expected, "sped up by one card");
            ItemStack drop = Block
                    .getDrops(helper.getBlockState(CRAFTER), helper.getLevel(), helper.absolutePos(CRAFTER), crafter)
                    .getFirst();
            helper.assertValueEqual(drop.get(ModDataComponents.CRAFTER_SPEED_CARDS.get()), CrafterCards.MAX_SLOTS,
                    "the item keeps every card");
        }).thenSucceed();
    }

    /**
     * A mover that ignores {@code PushReaction.BLOCK} takes a Crafter with a batch in flight: the old place is gone, so
     * the job sends the batch again, and the moved Crafter forgets the batch it was saved with. Its results go to
     * storage uncounted and the retry crafts the job's sugar, so each honey is used once.
     */
    private static void movedDropsBatch(GameTestHelper helper) {
        TestStorage.TestDevice device = jobSetUp(helper);
        Recipe recipe = BookCrafting.recipe(sugar());
        BlockPos moved = NetworkGameTests.at(2).north();
        UUID[] id = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> BookCrafting.book(helper, LIBRARY, List.of(recipe)))
                .thenExecute(() -> {
                    NetworkState network = network(crafterAt(helper));
                    NetworkGameTests.insert(network, HONEY, 2);
                    device.provider.refuseInserts = true;
                    id[0] = submit(helper, network, SUGAR, 3);
                }).thenWaitUntil(() -> helper.assertTrue(crafterAt(helper).worker().inFlight() > 0, "crafting"))
                .thenExecute(() -> {
                    CompoundTag saved = crafterAt(helper).saveWithFullMetadata(helper.getLevel().registryAccess());
                    // The mover: the block goes without drops, and its data is loaded into one placed elsewhere.
                    helper.setBlock(CRAFTER, Blocks.AIR);
                    helper.assertValueEqual(run(helper, id[0]).sent(0), 0L, "the job sends the batch again");
                    CrafterBlockEntity placed = BookCrafting.crafter(helper, moved);
                    placed.loadWithComponents(saved, helper.getLevel().registryAccess());
                    helper.assertValueEqual(placed.worker().inFlight(), 0, "the moved Crafter forgot the batch");
                    helper.assertValueEqual(count(placed.core().contents(), SUGAR), 3, "its results came along");
                    device.provider.refuseInserts = false;
                }).thenWaitUntil(() -> helper.assertTrue(CraftingJobs.get(helper.getLevel()).get(id[0]) == null,
                        "the job finished"))
                .thenWaitUntil(() -> {
                    CrafterBlockEntity placed = GameTestHelpers.getBlockEntity(helper, moved, CrafterBlockEntity.class);
                    helper.assertTrue(placed.core().contents().isEmpty(), "the moved results went to storage");
                    NetworkState network = network(placed);
                    helper.assertValueEqual(network.contents().amount(SUGAR), 6L, "the moved sugar and the retry's");
                    helper.assertValueEqual(network.contents().amount(HONEY), 0L, "the retry took the spare honey");
                }).thenSucceed();
    }

    /**
     * The job's origin is the Recipe Library; breaking the Crafter between them splits the library off into a piece
     * without the CPU or the controller. The job moves its origin to the CPU's piece (owner 2026-12-03) and finishes
     * there with a new Crafter: the sugar crafted again, the honey used and the bottle back.
     */
    private static void splitMovesOrigin(GameTestHelper helper) {
        TestStorage.TestDevice device = jobSetUp(helper);
        Recipe recipe = BookCrafting.recipe(sugar());
        BlockPos moved = NetworkGameTests.at(2).north();
        long library = helper.absolutePos(LIBRARY).asLong();
        UUID[] id = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> BookCrafting.book(helper, LIBRARY, List.of(recipe)))
                .thenExecute(() -> {
                    NetworkState network = network(crafterAt(helper));
                    NetworkGameTests.insert(network, HONEY, 2);
                    device.provider.refuseInserts = true;
                    id[0] = submit(helper, network, SUGAR, 3, LIBRARY);
                }).thenWaitUntil(() -> helper.assertTrue(crafterAt(helper).worker().inFlight() > 0, "crafting"))
                .thenExecute(() -> {
                    helper.destroyBlock(CRAFTER);
                    device.provider.refuseInserts = false;
                    BookCrafting.crafter(helper, moved);
                }).thenWaitUntil(() -> {
                    JobRun run = run(helper, id[0]);
                    NetworkState network = network(
                            GameTestHelpers.getBlockEntity(helper, moved, CrafterBlockEntity.class));
                    helper.assertTrue(run.origin() != library && network.nodes().contains(run.origin()),
                            "the origin moved to the CPU's piece");
                }).thenWaitUntil(() -> helper.assertTrue(CraftingJobs.get(helper.getLevel()).get(id[0]) == null,
                        "the job finished"))
                .thenExecute(() -> {
                    NetworkState network = network(
                            GameTestHelpers.getBlockEntity(helper, moved, CrafterBlockEntity.class));
                    helper.assertValueEqual(network.contents().amount(SUGAR), 3L, "the sugar, crafted again");
                    helper.assertValueEqual(network.contents().amount(HONEY), 0L, "the retry took the spare honey");
                    helper.assertValueEqual(network.contents().amount(BOTTLE), 1L, "the retry's bottle");
                }).thenSucceed();
    }

    private static CompoundTag update(GameTestHelper helper, CrafterBlockEntity entity) {
        return entity.getUpdateTag(helper.getLevel().registryAccess());
    }
}
