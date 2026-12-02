package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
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
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The pattern format and the network's recipe index (M7a): the pattern codec, which the Recipe Book's recipes and the
 * share item use, and a worker host's recipes reaching the craftable index. The pattern terminal's tests went with the
 * terminal; the Recipe Book editor's tests ({@code book_editor_*}) cover drafting recipes. Layouts run along x at y =
 * 1, z = 1.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class PatternGameTests {
    private static final String[] NAMES = {"pattern_codec_round_trip", "pattern_network_registry"};
    private static final StoredKey<ItemKey> IRON = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));
    private static final StoredKey<ItemKey> COAL = StorageKeys.of(ItemKey.of(Items.COAL));

    static {
        CraftingTestContent.init();
        register(NAMES[0], PatternGameTests::codecRoundTrip);
        register(NAMES[1], PatternGameTests::networkRegistry);
    }

    private PatternGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("pattern"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 200);
        }
    }

    /**
     * A pattern of another mod's machine with a tag input, a fluid input, a face, a returned input and a chance
     * byproduct.
     */
    static CraftingPattern sample() {
        return new CraftingPattern(CraftingPattern.Kind.PROCESSING,
                List.of(new PatternInput(new PatternIngredient.ItemTag(ItemTags.IRON_ORES), 2,
                        Optional.of(Direction.UP), false),
                        new PatternInput(new PatternIngredient.Exact(StorageKeys.of(FluidKey.of(Fluids.WATER))), 250,
                                Optional.empty(), false),
                        new PatternInput(new PatternIngredient.Exact(StorageKeys.of(ItemKey.of(Items.BUCKET))), 1,
                                Optional.empty(), true)),
                List.of(new PatternOutput(IRON, 2, 1f), new PatternOutput(COAL, 1, 0.25f)),
                Optional.of(ResourceLocation.fromNamespaceAndPath("othermod", "mixing")), Optional.empty());
    }

    /** The codec keeps every field; ten crafting inputs, a zero amount and a chance above 1 fail to decode. */
    private static void codecRoundTrip(GameTestHelper helper) {
        RegistryOps<JsonElement> ops = helper.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        CraftingPattern pattern = sample();
        JsonElement json = PatternCodecs.PATTERN.encodeStart(ops, pattern).getOrThrow();
        CraftingPattern back = PatternCodecs.PATTERN.parse(ops, json).getOrThrow();
        helper.assertValueEqual(back, pattern, "round trip");

        List<PatternInput> ten = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            ten.add(new PatternInput(new PatternIngredient.Exact(COAL), 1, Optional.empty(), false));
        }
        String crafting = json.toString().replace("\"processing\"", "\"crafting\"");
        helper.assertTrue(PatternCodecs.PATTERN.parse(ops, JsonParser.parseString(crafting)).isSuccess(),
                "three inputs are a valid crafting pattern");
        JsonElement tenJson = PatternCodecs.PATTERN
                .encodeStart(ops,
                        new CraftingPattern(CraftingPattern.Kind.PROCESSING, ten,
                                List.of(new PatternOutput(IRON, 1, 1f)), Optional.empty(), Optional.empty()))
                .getOrThrow();
        String tenCrafting = tenJson.toString().replace("\"processing\"", "\"crafting\"");
        DataResult<CraftingPattern> refused = PatternCodecs.PATTERN.parse(ops, JsonParser.parseString(tenCrafting));
        helper.assertTrue(refused.isError(), "ten crafting inputs decode");
        helper.assertTrue(PatternCodecs.PATTERN
                .parse(ops, JsonParser.parseString(json.toString().replace("\"amount\":2", "\"amount\":0"))).isError(),
                "a zero amount decodes");
        helper.assertTrue(PatternCodecs.PATTERN
                .parse(ops, JsonParser.parseString(json.toString().replace("0.25", "1.5"))).isError(),
                "a chance above 1 decodes");
        helper.succeed();
    }

    /**
     * A worker host's recipes in the book reach its network's recipe index and craftable keys once it joins, follow
     * changes to the book and leave with the worker.
     */
    private static void networkRegistry(GameTestHelper helper) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 100_000);
        BlockPos hostPos = NetworkGameTests.at(2);
        helper.setBlock(hostPos, CraftingTestContent.HOST.get());
        CraftingTestContent.Host host = GameTestHelpers.getBlockEntity(helper, hostPos, CraftingTestContent.Host.class);
        CraftingPattern pattern = sample();
        host.setPatterns(List.of(pattern));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(host.network() != null, "joined"))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, core);
                    helper.assertTrue(network.recipes().isCraftable(IRON), "iron craftable");
                    helper.assertTrue(!network.recipes().isCraftable(COAL), "a byproduct is not indexed");
                    helper.assertValueEqual(network.recipes().snapshot().recipesFor(IRON), host.recipes(),
                            "one recipe");
                    helper.assertTrue(network.recipes().craftableKeys().contains(IRON), "listed craftable");
                    long generation = network.recipes().craftableGeneration();
                    host.setPatterns(List.of());
                    helper.assertTrue(!network.recipes().isCraftable(IRON), "recipe removed");
                    helper.assertTrue(network.recipes().craftableGeneration() != generation, "generation moved");
                    host.setPatterns(List.of(pattern));
                    helper.assertTrue(network.recipes().isCraftable(IRON), "recipe back");
                    helper.setBlock(hostPos, Blocks.AIR);
                })
                .thenWaitUntil(() -> helper
                        .assertTrue(!NetworkGameTests.state(helper, core).recipes().isCraftable(IRON), "host gone"))
                .thenExecute(() -> helper.assertTrue(NetworkGameTests.state(helper, core).recipes().workers().isEmpty(),
                        "no workers left"))
                .thenSucceed();
    }
}
