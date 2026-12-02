package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Processing recipes with many inputs (owner decision 2026-12-01): any number up to {@link PatternCodecs#MAX_INPUTS} in
 * the codec, old patterns loading as they were, and an 81-input batch pushed all or nothing through an interface.
 * Layouts run along x at y = 1, z = 1.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class PatternInputsGameTests {
    private static final String[] NAMES = {"pattern_inputs_codec", "pattern_inputs_worker_push"};
    /** The inputs the Recipe Book editor offers a processing recipe. */
    static final int DEFAULT_CAP = 81;
    private static final StoredKey<ItemKey> IRON = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));

    static {
        CraftingTestContent.init();
        register(NAMES[0], PatternInputsGameTests::codec);
        register(NAMES[1], PatternInputsGameTests::providerPush);
    }

    private PatternInputsGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("pattern_inputs"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 300);
        }
    }

    /** The first {@code count} items of the registry that stack to 64, in registry order. */
    static List<Item> items(int count) {
        List<Item> items = new ArrayList<>(count);
        for (Item item : BuiltInRegistries.ITEM) {
            ItemStack stack = new ItemStack(item);
            if (items.size() < count && !stack.isEmpty() && stack.getMaxStackSize() == 64) {
                items.add(item);
            }
        }
        return items;
    }

    static StoredKey<ItemKey> key(Item item) {
        return StorageKeys.of(ItemKey.of(item));
    }

    /** A processing pattern with {@code inputs} inputs of one each, cycling through {@code kinds} different items. */
    static CraftingPattern wide(int inputs, int kinds) {
        List<Item> items = items(kinds);
        List<PatternInput> list = new ArrayList<>(inputs);
        for (int i = 0; i < inputs; i++) {
            list.add(new PatternInput(new PatternIngredient.Exact(key(items.get(i % kinds))), 1, Optional.empty(),
                    false));
        }
        return new CraftingPattern(CraftingPattern.Kind.PROCESSING, list, List.of(new PatternOutput(IRON, 1, 1f)),
                Optional.empty(), Optional.empty());
    }

    /** What {@code crafts} crafts of {@code pattern} take: every exact input's key and amount. */
    static Object2LongOpenHashMap<StoredKey<?>> needs(CraftingPattern pattern, int crafts) {
        Object2LongOpenHashMap<StoredKey<?>> needs = new Object2LongOpenHashMap<>();
        for (PatternInput input : pattern.inputs()) {
            needs.addTo(((PatternIngredient.Exact) input.ingredient()).key(), input.amount() * crafts);
        }
        return needs;
    }

    /** The pattern JSON as the codec wrote it before this change, for {@code count} inputs of {@code key}. */
    private static String oldJson(String key, int count) {
        StringBuilder inputs = new StringBuilder();
        for (int i = 0; i < count; i++) {
            inputs.append(i == 0 ? "" : ",").append("{\"ingredient\":{\"type\":\"exact\",\"key\":").append(key)
                    .append("},\"amount\":").append(i + 1).append('}');
        }
        return "{\"kind\":\"processing\",\"inputs\":[" + inputs + "],\"outputs\":[{\"key\":" + key + ",\"amount\":1}]}";
    }

    /**
     * 81 inputs round-trip through the codec and the stream codec; 256 still decode, 257 do not. Patterns of nine and
     * sixteen inputs written before decode equal to what they were and encode back to the same JSON.
     */
    private static void codec(GameTestHelper helper) {
        RegistryOps<JsonElement> ops = helper.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        CraftingPattern pattern = wide(DEFAULT_CAP, DEFAULT_CAP);
        JsonElement json = PatternCodecs.PATTERN.encodeStart(ops, pattern).getOrThrow();
        helper.assertValueEqual(PatternCodecs.PATTERN.parse(ops, json).getOrThrow(), pattern, "81 inputs in JSON");
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                helper.getLevel().registryAccess());
        try {
            PatternCodecs.STREAM_CODEC.encode(buffer, pattern);
            helper.assertValueEqual(PatternCodecs.STREAM_CODEC.decode(buffer), pattern, "81 inputs on the wire");
        } finally {
            buffer.release();
        }
        JsonElement most = PatternCodecs.PATTERN.encodeStart(ops, wide(PatternCodecs.MAX_INPUTS, 9)).getOrThrow();
        helper.assertTrue(PatternCodecs.PATTERN.parse(ops, most).isSuccess(), "the most inputs decode");
        JsonElement tooMany = most.deepCopy();
        JsonArray extra = tooMany.getAsJsonObject().getAsJsonArray("inputs");
        extra.add(extra.get(0).deepCopy());
        helper.assertTrue(PatternCodecs.PATTERN.parse(ops, tooMany).isError(), "one more does not");

        String keyJson = PatternCodecs.PATTERN.encodeStart(ops, wide(1, 1)).getOrThrow().getAsJsonObject()
                .getAsJsonArray("inputs").get(0).getAsJsonObject().getAsJsonObject("ingredient").get("key").toString();
        StoredKey<ItemKey> first = key(items(1).getFirst());
        for (int count : new int[]{9, 16}) {
            String old = oldJson(keyJson, count);
            List<PatternInput> inputs = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                inputs.add(new PatternInput(new PatternIngredient.Exact(first), i + 1, Optional.empty(), false));
            }
            CraftingPattern expected = new CraftingPattern(CraftingPattern.Kind.PROCESSING, inputs,
                    List.of(new PatternOutput(first, 1, 1f)), Optional.empty(), Optional.empty());
            CraftingPattern read = PatternCodecs.PATTERN.parse(ops, JsonParser.parseString(old)).getOrThrow();
            helper.assertValueEqual(read, expected, count + " inputs saved before");
            helper.assertValueEqual(PatternCodecs.PATTERN.encodeStart(ops, read).getOrThrow(),
                    JsonParser.parseString(old), count + " inputs written back the same");
        }

        helper.succeed();
    }

    /**
     * An 81-input batch goes into a barrel all or nothing: 81 different items, more than its 27 slots, are refused
     * whole and leave it empty; 81 inputs of 27 items go in, three of each.
     */
    private static void providerPush(GameTestHelper helper) {
        CraftingPattern distinct = wide(DEFAULT_CAP, DEFAULT_CAP);
        CraftingPattern fitting = wide(DEFAULT_CAP, 27);
        helper.setBlock(NetworkGameTests.at(4), Blocks.BARREL);
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        InterfaceBlockEntity provider = BookCrafting.iface(helper, NetworkGameTests.at(3));
        helper.startSequence().thenWaitUntil(() -> BookCrafting.network(provider, Direction.EAST)).thenExecute(() -> {
            NetworkState network = BookCrafting.network(provider, Direction.EAST);
            BarrelBlockEntity barrel = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(4),
                    BarrelBlockEntity.class);
            helper.assertValueEqual(BookCrafting.dispatch(network, distinct, Blocks.BARREL, 1, needs(distinct, 1)), 0,
                    "81 different items refused");
            helper.assertTrue(barrel.isEmpty(), "nothing went in");
            helper.assertValueEqual(BookCrafting.worker(provider, Direction.EAST).inFlight(), 0, "nothing in flight");
        }).thenWaitUntil(() -> helper.assertTrue(BookCrafting.worker(provider, Direction.EAST).stuck() == null,
                "the refused batch's stuck state wears off")).thenExecute(() -> {
                    NetworkState network = BookCrafting.network(provider, Direction.EAST);
                    BarrelBlockEntity barrel = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(4),
                            BarrelBlockEntity.class);
                    helper.assertValueEqual(
                            BookCrafting.dispatch(network, fitting, Blocks.BARREL, 1, needs(fitting, 1)), 1,
                            "81 inputs of 27 items pushed");
                    List<Item> items = items(27);
                    for (int i = 0; i < 27; i++) {
                        helper.assertValueEqual(barrel.countItem(items.get(i)), 3, "three of item " + i);
                    }
                }).thenSucceed();
    }
}
