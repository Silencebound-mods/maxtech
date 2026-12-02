package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.neoforge.api.perf.PerfBudget;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.GameRecipeReaders;
import dev.silencebound.maxtech.storage.crafting.detect.RecipeReader;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeIndex;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.slf4j.Logger;

/**
 * Detection of a machine with 1,000 recipes, once (recipe book design, "Performance"): a thousand smelting recipes,
 * half of them with a tag input, read through the furnace's reader into one sorted, indexed list. The recipes are built
 * in the test and handed to the reader directly, so the server's own recipes stay untouched. Own batch.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class DetectPerfGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PERF = "perf_storage_detect";
    private static final int RECIPES = 1000;
    private static final int WARMUP_ROUNDS = 20;
    /** Median time to read 1,000 smelting recipes into the index's sorted list and id map. */
    private static final long BUDGET_NANOS = 3_000_000;

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        StorageTests.function(PERF, StorageTestEnvironment.clearing(DetectPerfGameTests::detect));
    }

    private DetectPerfGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        StorageTests.test(event, event.registerEnvironment(MaxtechStorage.id(PERF), StorageTestEnvironment.plain()),
                PERF, MaxtechStorage.id("empty_16x12x16"), 200);
    }

    private static void detect(GameTestHelper helper) {
        List<Item> items = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (!item.equals(Items.AIR) && items.size() < RECIPES) {
                items.add(item);
            }
        }
        List<RecipeHolder<?>> recipes = new ArrayList<>(RECIPES);
        for (int i = 0; i < RECIPES; i++) {
            Ingredient input = i % 2 == 0 ? Ingredient.of(items.get(i % items.size())) : Ingredient.of(ItemTags.LOGS);
            recipes.add(new RecipeHolder<>(MaxtechStorage.id("perf/smelt_" + i), new SmeltingRecipe("",
                    CookingBookCategory.MISC, input, new ItemStack(items.get((i + 1) % items.size())), 0f, 200)));
        }
        ResourceLocation smelting = ResourceLocation.withDefaultNamespace("smelting");
        RecipeReader reader = (level, type, sink) -> {
            for (RecipeHolder<?> holder : recipes) {
                DetectedRecipe read = GameRecipeReaders.read(holder, level);
                if (read != null) {
                    sink.accept(read);
                }
            }
        };
        // A path new to the JVM: warm it so the window measures compiled code, not the interpreter.
        for (int i = 0; i < WARMUP_ROUNDS; i++) {
            WorkerRecipeIndex.read(helper.getLevel(), smelting, reader);
        }
        PerfBudget.measureUnder(helper, PERF, BUDGET_NANOS, () -> {
            long start = System.nanoTime();
            WorkerRecipeIndex.TypeRecipes read = WorkerRecipeIndex.read(helper.getLevel(), smelting, reader);
            long took = System.nanoTime() - start;
            helper.assertValueEqual(read.recipes().size(), RECIPES, "every recipe detected");
            helper.assertValueEqual(read.byId().size(), RECIPES, "every recipe indexed by id");
            LOGGER.info("{}: {} recipes detected in {} ms (budget {} ms).", PERF, RECIPES, took / 1e6,
                    BUDGET_NANOS / 1e6);
            return took;
        }, took -> "detecting " + RECIPES + " recipes took " + took / 1e6 + " ms");
        helper.succeed();
    }
}
