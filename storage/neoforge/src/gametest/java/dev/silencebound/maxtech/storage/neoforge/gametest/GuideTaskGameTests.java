package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.guide.GuideContent;
import dev.silencebound.maxtech.storage.guide.task.GuideTask;
import dev.silencebound.maxtech.storage.guide.task.GuideTasks;
import dev.silencebound.maxtech.storage.guide.task.StarterTasks;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Guide tasks: task files are validated (one goal kind, counts in range, known items, a title), the starter tasks load
 * from Storage's data, and a player's progress is marked once when they carry the item and survives saving the player.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class GuideTaskGameTests {
    private static final List<String> NAMES = new ArrayList<>();
    private static final ResourceLocation MANUAL = MaxtechStorage.id("starter/manual");

    static {
        StorageTestEnvironment.init();
        register("guide_tasks_validation", GuideTaskGameTests::validation);
        register("guide_tasks_starters_loaded", GuideTaskGameTests::startersLoaded);
        register("guide_tasks_progress_saved", GuideTaskGameTests::progressSaved);
    }

    private GuideTaskGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("guide_tasks"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 100);
        }
    }

    private static boolean parses(GameTestHelper helper, String json) {
        JsonElement element = JsonParser.parseString(json);
        return GuideTask.CODEC
                .parse(helper.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE), element)
                .isSuccess();
    }

    /** A good file parses; two goals, no goal, a zero count, an unknown item and an empty title do not. */
    private static void validation(GameTestHelper helper) {
        helper.assertTrue(parses(helper,
                "{\"title\": \"Dig\", \"order\": 5, \"goal\": {\"item\": \"minecraft:dirt\", " + "\"count\": 4}}"),
                "a good item task");
        helper.assertTrue(parses(helper, "{\"title\": {\"translate\": \"x\"}, \"goal\": {\"advancement\": "
                + "\"minecraft:story/mine_stone\"}}"), "a good advancement task");
        helper.assertTrue(parses(helper, "{\"title\": \"Ingots\", \"goal\": {\"tag\": \"c:ingots\"}}"),
                "a good tag task");
        helper.assertFalse(parses(helper, "{\"title\": \"Two\", \"goal\": {\"item\": \"minecraft:dirt\", "
                + "\"advancement\": \"minecraft:story/mine_stone\"}}"), "two goals");
        helper.assertFalse(parses(helper, "{\"title\": \"None\", \"goal\": {}}"), "no goal");
        helper.assertFalse(
                parses(helper, "{\"title\": \"Zero\", \"goal\": {\"item\": \"minecraft:dirt\", " + "\"count\": 0}}"),
                "a zero count");
        helper.assertFalse(parses(helper, "{\"title\": \"Unknown\", \"goal\": {\"item\": \"nomod:nothing\"}}"),
                "an unknown item");
        helper.assertFalse(parses(helper, "{\"title\": \"\", \"goal\": {\"item\": \"minecraft:dirt\"}}"),
                "an empty title");
        helper.succeed();
    }

    /** Storage's starter tasks are loaded from its data, in their order. */
    private static void startersLoaded(GameTestHelper helper) {
        List<ResourceLocation> loaded = new ArrayList<>();
        for (GuideTasks.Loaded task : GuideTasks.tasks()) {
            loaded.add(task.id());
        }
        helper.assertTrue(loaded.containsAll(StarterTasks.all().keySet()), "starter tasks loaded: " + loaded);
        helper.assertValueEqual(loaded.indexOf(MANUAL) < loaded.indexOf(MaxtechStorage.id("starter/terminal")), true,
                "manual before terminal");
        helper.succeed();
    }

    /**
     * A player carrying the manual gets that task once; the progress is in the player's saved data and loads into
     * another player from it.
     */
    private static void progressSaved(GameTestHelper helper) {
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "task_reader");
        helper.assertFalse(GuideTasks.progress(player).has(MANUAL), "done before anything");
        helper.assertValueEqual(GuideTasks.check(player), 0, "done with an empty inventory");
        player.getInventory().add(new ItemStack(GuideContent.STORAGE_MANUAL.get()));
        helper.assertTrue(GuideTasks.check(player) >= 1, "the manual task done");
        helper.assertTrue(GuideTasks.progress(player).has(MANUAL), "the manual in the progress");
        helper.assertValueEqual(GuideTasks.check(player), 0, "done twice");
        CompoundTag saved = player.saveWithoutId(new CompoundTag());
        ServerPlayer loaded = NetworkGameTests.player(helper.getLevel(), "task_reader_again");
        loaded.load(saved);
        helper.assertTrue(GuideTasks.progress(loaded).has(MANUAL), "the progress after loading");
        helper.succeed();
    }
}
