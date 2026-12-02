package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.worker.StuckReason;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerDispatch;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterBlockEntity;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.network.NetworkState;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Table recipes (B09 item 16): stonecutting and smithing crafted by a Crafter from the Recipe Book through a job, and a
 * table recipe whose game recipe changed refused. The pattern terminal's draft tests went with the terminal; the Recipe
 * Book editor's tests cover table drafts. Jobs run on a controller at x = 1, a storage device at x = 2 with a CPU above
 * it, the Crafter at x = 3 and the library at x = 4.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class PatternTableGameTests {
    private static final String[] NAMES = {"pattern_stonecutting_job", "pattern_smithing_job",
            "pattern_table_recipe_changed"};
    private static final StoredKey<ItemKey> STONE = StorageKeys.of(ItemKey.of(Items.STONE));
    private static final StoredKey<ItemKey> SLAB = StorageKeys.of(ItemKey.of(Items.STONE_SLAB));
    private static final StoredKey<ItemKey> TEMPLATE = StorageKeys
            .of(ItemKey.of(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE));
    private static final StoredKey<ItemKey> DIAMOND_SWORD = StorageKeys.of(ItemKey.of(Items.DIAMOND_SWORD));
    private static final StoredKey<ItemKey> NETHERITE = StorageKeys.of(ItemKey.of(Items.NETHERITE_INGOT));
    private static final StoredKey<ItemKey> NETHERITE_SWORD = StorageKeys.of(ItemKey.of(Items.NETHERITE_SWORD));
    private static final ResourceLocation STONECUTTING = ResourceLocation.withDefaultNamespace("stonecutting");
    private static final ResourceLocation SMITHING = ResourceLocation.withDefaultNamespace("smithing");
    private static final ResourceLocation SLAB_RECIPE = ResourceLocation
            .withDefaultNamespace("stone_slab_from_stone_stonecutting");
    private static final ResourceLocation SWORD_RECIPE = ResourceLocation
            .withDefaultNamespace("netherite_sword_smithing");
    private static final ResourceLocation NETHERITE_TAG = ResourceLocation.fromNamespaceAndPath("c",
            "ingots/netherite");

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        CraftingTestContent.init();
        register(NAMES[0], helper -> job(helper, stonecuttingPattern(), SLAB, 6, List.of(STONE), 3));
        register(NAMES[2], PatternTableGameTests::recipeChanged);
        register(NAMES[1], helper -> job(helper, smithingPattern(), NETHERITE_SWORD, 1,
                List.of(TEMPLATE, DIAMOND_SWORD, NETHERITE), 1));
    }

    private PatternTableGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("pattern_table"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    /** The stone slab stonecutter recipe as a pattern: one stone to two slabs. */
    static CraftingPattern stonecuttingPattern() {
        return new CraftingPattern(CraftingPattern.Kind.CRAFTING, List.of(exact(STONE)),
                List.of(new PatternOutput(SLAB, 2, 1f)), Optional.of(STONECUTTING), Optional.of(SLAB_RECIPE));
    }

    /** The netherite sword recipe as a pattern: template, diamond sword, a netherite ingot (by tag). */
    static CraftingPattern smithingPattern() {
        return new CraftingPattern(CraftingPattern.Kind.CRAFTING,
                List.of(exact(TEMPLATE), exact(DIAMOND_SWORD),
                        new PatternInput(new PatternIngredient.ItemTag(TagKey.create(Registries.ITEM, NETHERITE_TAG)),
                                1, Optional.empty(), false)),
                List.of(new PatternOutput(NETHERITE_SWORD, 1, 1f)), Optional.of(SMITHING), Optional.of(SWORD_RECIPE));
    }

    private static PatternInput exact(StoredKey<?> key) {
        return new PatternInput(new PatternIngredient.Exact(key), 1, Optional.empty(), false);
    }

    /**
     * A job for {@code count} of {@code output} from {@code pattern} as a Recipe Book recipe: a Crafter crafts it from
     * exactly the {@code crafts} sets of {@code inputs} in storage, and the job ends with the outputs stored and the
     * inputs used up.
     */
    private static void job(GameTestHelper helper, CraftingPattern pattern, StoredKey<?> output, long count,
            List<StoredKey<?>> inputs, long crafts) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(NetworkGameTests.at(2).above(), CpuContent.CORE_1.get());
        BookCrafting.crafter(helper, NetworkGameTests.at(3));
        BookCrafting.library(helper, NetworkGameTests.at(4));
        Recipe recipe = BookCrafting.recipe(pattern);
        UUID[] id = new UUID[1];
        NetworkState[] at = new NetworkState[1];
        helper.startSequence()
                .thenWaitUntil(() -> at[0] = BookCrafting.book(helper, NetworkGameTests.at(4), List.of(recipe)))
                .thenExecute(() -> {
                    NetworkState network = at[0];
                    for (StoredKey<?> input : inputs) {
                        NetworkGameTests.insert(network, input, crafts);
                    }
                    CraftingPlanner.Result plan = CraftingPlanner.planNow(network, output, count);
                    helper.assertTrue(plan.plan().complete(), "the plan is complete");
                    JobQueue.Submission submission = JobQueue.submit(network, network.nodes().iterator().nextLong(),
                            plan, JobQueue.Request.player(UUID.randomUUID()));
                    id[0] = submission.job()
                            .orElseThrow(() -> new GameTestAssertException(("refused: " + submission.refusal()))).id();
                }).thenWaitUntil(() -> {
                    NetworkState network = at[0];
                    CraftingJob job = CraftingJobs.get(helper.getLevel()).get(id[0]);
                    helper.assertTrue(job == null, "the job finished");
                    helper.assertValueEqual(network.contents().amount(output), count, "the outputs stored");
                    for (StoredKey<?> input : inputs) {
                        helper.assertValueEqual(network.contents().amount(input), 0L, input + " used up");
                    }
                }).thenSucceed();
    }

    /**
     * A table recipe whose game recipe no longer gives its output (as after a datapack change) is refused whole: a
     * smithing recipe promising another item than every matching recipe makes, and a stonecutting recipe promising
     * another count, each on its own Crafter. Nothing is crafted or taken, and the Crafter names the reason.
     */
    private static void recipeChanged(GameTestHelper helper) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        CrafterBlockEntity smith = BookCrafting.crafter(helper, NetworkGameTests.at(3));
        CraftingPattern smithing = smithingPattern();
        CraftingPattern wrongItem = new CraftingPattern(CraftingPattern.Kind.CRAFTING, smithing.inputs(),
                List.of(new PatternOutput(StorageKeys.of(ItemKey.of(Items.NETHERITE_AXE)), 1, 1f)),
                smithing.recipeType(), smithing.recipe());
        CraftingPattern wrongCount = new CraftingPattern(CraftingPattern.Kind.CRAFTING, stonecuttingPattern().inputs(),
                List.of(new PatternOutput(SLAB, 3, 1f)), Optional.of(STONECUTTING), Optional.of(SLAB_RECIPE));
        helper.startSequence().thenWaitUntil(() -> BookCrafting.network(smith)).thenExecute(() -> {
            NetworkState network = BookCrafting.network(smith);
            Object2LongOpenHashMap<StoredKey<?>> swordInputs = new Object2LongOpenHashMap<>();
            swordInputs.put(TEMPLATE, 1);
            swordInputs.put(DIAMOND_SWORD, 1);
            swordInputs.put(NETHERITE, 1);
            helper.assertValueEqual(
                    WorkerDispatch.dispatch(network, BookCrafting.recipe(wrongItem), wrongItem, 1, swordInputs), 0,
                    "a smithing recipe whose game recipe makes another item");
            helper.assertTrue(smith.worker().stuck() == StuckReason.RECIPE_CHANGED, "the reason is named");
            helper.assertTrue(smith.core().contents().isEmpty(), "no sword crafted");
            helper.assertValueEqual(swordInputs.size(), 3, "the inputs stay with the job");
            BookCrafting.crafter(helper, NetworkGameTests.at(3).north());
        }).thenWaitUntil(() -> helper.assertValueEqual(BookCrafting.network(smith).recipes().workers().size(), 2,
                "a second Crafter")).thenExecute(() -> {
                    NetworkState network = BookCrafting.network(smith);
                    CrafterBlockEntity cutter = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(3).north(),
                            CrafterBlockEntity.class);
                    Object2LongOpenHashMap<StoredKey<?>> stone = new Object2LongOpenHashMap<>();
                    stone.put(STONE, 1);
                    helper.assertValueEqual(
                            WorkerDispatch.dispatch(network, BookCrafting.recipe(wrongCount), wrongCount, 1, stone), 0,
                            "a stonecutting recipe whose game recipe makes another count");
                    helper.assertTrue(cutter.worker().stuck() == StuckReason.RECIPE_CHANGED, "the reason again");
                    helper.assertTrue(cutter.core().contents().isEmpty(), "no slabs crafted");
                    helper.assertValueEqual(stone.getLong(STONE), 1L, "the stone stays with the job");
                }).thenSucceed();
    }
}
