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
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternContent;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternItem;
import dev.silencebound.maxtech.storage.crafting.provider.CraftingDispatcher;
import dev.silencebound.maxtech.storage.crafting.provider.DispatchStrategy;
import dev.silencebound.maxtech.storage.crafting.provider.PatternProviderBlock;
import dev.silencebound.maxtech.storage.crafting.provider.PatternProviderBlockEntity;
import dev.silencebound.maxtech.storage.crafting.provider.ProviderContent;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternDraft;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternEncoder;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternPanel;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternPanel.Action;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTerminalBlockEntity;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTerminalContent;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTransfer;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Processing patterns with many inputs (owner decision 2026-12-01): up to {@code crafting.patternMaxInputs} (81 by
 * default) in the terminal, any number up to {@link PatternCodecs#MAX_INPUTS} in the codec, old patterns loading as
 * they were, and an 81-input batch pushed all or nothing. Layouts run along x at y = 1, z = 1.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class PatternInputsGameTests {
    private static final String[] NAMES = {"pattern_inputs_codec", "pattern_inputs_terminal_cap",
            "pattern_inputs_provider_push", "pattern_inputs_table_slots"};
    private static final String LOWERED = "pattern_inputs_lowered_cap";
    /** The cap {@link #LOWERED}'s environment sets. */
    private static final int LOWERED_CAP = 20;
    /** The default cap in both presets. */
    static final int DEFAULT_CAP = 81;
    private static final StoredKey<ItemKey> IRON = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));

    static {
        CraftingTestContent.init();
        register(NAMES[0], PatternInputsGameTests::codec);
        register(NAMES[1], PatternInputsGameTests::terminalCap);
        register(NAMES[2], PatternInputsGameTests::providerPush);
        register(NAMES[3], PatternInputsGameTests::tableSlots);
        register(LOWERED, PatternInputsGameTests::loweredCap);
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
        StorageTests.test(event,
                event.registerEnvironment(MaxtechStorage.id(LOWERED),
                        new StorageTestEnvironment("crafting.patternMaxInputs", String.valueOf(LOWERED_CAP), false)),
                LOWERED, MaxtechStorage.id("empty_16x12x16"), 300);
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
     * 81 inputs round-trip through the codec, the stream codec and the item; 256 still decode, 257 do not. Patterns of
     * nine and sixteen inputs written before decode equal to what they were and encode back to the same JSON. The
     * tooltip lists nine inputs and counts the rest.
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
        ItemStack stack = PatternItem.encode(pattern);
        helper.assertValueEqual(PatternItem.pattern(stack), pattern, "81 inputs on the item");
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

        List<Component> lines = new ArrayList<>();
        stack.getItem().appendHoverText(stack, Item.TooltipContext.EMPTY, lines, TooltipFlag.NORMAL);
        // Kind, Makes:, the output, Takes:, nine inputs and the count of the rest.
        helper.assertValueEqual(lines.size(), 4 + PatternItem.TOOLTIP_INPUTS, "tooltip lines");
        helper.assertValueEqual(lines.getLast().getString(),
                Component.translatable(PatternContent.MORE_INPUTS_KEY, DEFAULT_CAP - 9).getString(), "the rest");
        helper.succeed();
    }

    private static PatternTerminalBlockEntity terminal(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, PatternTerminalContent.TERMINAL.get());
        return GameTestHelpers.getBlockEntity(helper, pos, PatternTerminalBlockEntity.class);
    }

    private static void click(TerminalMenu menu, ServerPlayer player, Action action, int slot) {
        menu.clickMenuButton(player, action.button(slot));
    }

    private static int count(ServerPlayer player, Item item) {
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /**
     * The terminal encodes up to the configured cap: slots above it are refused, a draft above it (filled behind the
     * panel's back) does not encode and keeps its blank, a recipe viewer's longer recipe is cut with the same message,
     * and a loaded pattern above the cap stays in the draft and editable.
     */
    private static void terminalCap(GameTestHelper helper) {
        helper.assertValueEqual(StorageServerConfig.CRAFTING_PATTERN_MAX_INPUTS.getAsInt(), DEFAULT_CAP,
                "the preset's cap");
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "pattern_inputs");
        PatternTerminalBlockEntity terminal = terminal(helper, NetworkGameTests.at(2));
        TerminalMenu menu = TerminalMenu.server(1, player.getInventory(), terminal, update -> {
        });
        PatternPanel panel = PatternGameTests.panel(menu);
        click(menu, player, Action.MODE_PROCESSING, 0);
        List<Item> items = items(DEFAULT_CAP + 20);
        helper.assertTrue(panel.ghost(player, DEFAULT_CAP - 1, key(items.get(DEFAULT_CAP - 1))), "the last slot");
        helper.assertTrue(!panel.ghost(player, DEFAULT_CAP, key(items.get(DEFAULT_CAP))), "a slot above the cap");
        PatternEncoder encoder = terminal.encoder();
        for (int i = 0; i < DEFAULT_CAP; i++) {
            encoder.setKey(i, key(items.get(i)));
        }
        encoder.setKey(PatternDraft.INPUTS, IRON);
        player.getInventory().add(new ItemStack(PatternContent.BLANK_PATTERN.get(), 2));
        click(menu, player, Action.ENCODE, 0);
        helper.assertTrue(panel.result() == PatternEncoder.Result.ENCODED, "81 inputs encode");
        ItemStack encoded = ItemStack.EMPTY;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (player.getInventory().getItem(i).is(PatternContent.ENCODED_PATTERN.get())) {
                encoded = player.getInventory().getItem(i);
            }
        }
        CraftingPattern pattern = Objects.requireNonNull(PatternItem.pattern(encoded));
        helper.assertTrue(pattern != null, "an encoded pattern");
        helper.assertValueEqual(pattern.inputs().size(), DEFAULT_CAP, "inputs on the pattern");
        helper.assertValueEqual(pattern.inputs().get(DEFAULT_CAP - 1).ingredient(),
                new PatternIngredient.Exact(key(items.get(DEFAULT_CAP - 1))), "the last input in its place");

        encoder.setKey(DEFAULT_CAP, key(items.get(DEFAULT_CAP)));
        click(menu, player, Action.ENCODE, 0);
        helper.assertTrue(panel.result() == PatternEncoder.Result.TOO_MANY_INPUTS, "82 inputs refused");
        helper.assertValueEqual(count(player, PatternContent.BLANK_PATTERN.get()), 1, "the blank kept");

        List<PatternTransfer.Entry> entries = new ArrayList<>();
        for (int i = 0; i < DEFAULT_CAP + 9; i++) {
            entries.add(new PatternTransfer.Entry(key(items.get(i)), 1, Optional.empty(), 1f));
        }
        panel.receiveProcessing(player, new PatternTransfer(menu.containerId, Optional.empty(), Optional.empty(),
                entries, List.of(new PatternTransfer.Entry(IRON, 1, Optional.empty(), 1f))));
        helper.assertValueEqual(panel.draft().filledInputs(), DEFAULT_CAP, "the recipe cut at the cap");
        helper.assertTrue(panel.result() == PatternEncoder.Result.TOO_MANY_INPUTS, "and the player told");

        CraftingPattern above = wide(DEFAULT_CAP + 19, DEFAULT_CAP + 19);
        menu.setCarried(PatternItem.encode(above));
        click(menu, player, Action.LOAD, 0);
        menu.setCarried(ItemStack.EMPTY);
        helper.assertValueEqual(panel.draft().filledInputs(), DEFAULT_CAP + 19, "a pattern above the cap loads whole");
        helper.assertTrue(panel.ghost(player, DEFAULT_CAP + 18, IRON), "and its inputs stay editable");
        helper.succeed();
    }

    /**
     * The crafting, stonecutting and smithing modes take inputs only in the slots they show (nine, one, three): a click
     * or a ghost on a hidden slot is refused and leaves the draft as it was; processing takes slots up to the cap.
     */
    private static void tableSlots(GameTestHelper helper) {
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "pattern_inputs_table");
        PatternTerminalBlockEntity terminal = terminal(helper, NetworkGameTests.at(2));
        TerminalMenu menu = TerminalMenu.server(1, player.getInventory(), terminal, update -> {
        });
        PatternPanel panel = PatternGameTests.panel(menu);
        record Mode(Action action, int shown) {
        }
        for (Mode mode : List.of(new Mode(Action.MODE_CRAFTING, 9), new Mode(Action.MODE_STONECUTTING, 1),
                new Mode(Action.MODE_SMITHING, 3))) {
            click(menu, player, Action.CLEAR, 0);
            click(menu, player, mode.action(), 0);
            helper.assertTrue(panel.ghost(player, mode.shown() - 1, IRON), mode + ": the last slot shown");
            helper.assertTrue(!panel.ghost(player, mode.shown(), IRON), mode + ": a hidden slot by ghost");
            menu.setCarried(new ItemStack(Items.IRON_INGOT));
            helper.assertTrue(!menu.clickMenuButton(player, Action.SET.button(PatternDraft.GRID)),
                    mode + ": a hidden slot by click");
            menu.setCarried(ItemStack.EMPTY);
            helper.assertValueEqual(panel.draft().filledInputs(), 1, mode + ": only the shown slot filled");
            helper.assertTrue(panel.draft().input(mode.shown() - 1).isPresent(), mode + ": in its place");
        }
        click(menu, player, Action.MODE_PROCESSING, 0);
        helper.assertTrue(panel.ghost(player, PatternDraft.GRID, IRON), "processing takes slot nine");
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
        helper.setBlock(NetworkGameTests.at(3), ProviderContent.PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.FACING, Direction.EAST));
        PatternProviderBlockEntity provider = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(3),
                PatternProviderBlockEntity.class);
        provider.logic().slots().setItem(0, PatternItem.encode(distinct));
        provider.logic().slots().setItem(1, PatternItem.encode(fitting));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(provider.network() != null, "networked"))
                .thenExecute(() -> {
                    NetworkState network = Objects.requireNonNull(provider.network());
                    helper.assertTrue(network != null, "networked");
                    BarrelBlockEntity barrel = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(4),
                            BarrelBlockEntity.class);
                    helper.assertValueEqual(CraftingDispatcher.dispatch(network, distinct, 1, needs(distinct, 1),
                            DispatchStrategy.FASTEST), 0, "81 different items refused");
                    helper.assertTrue(barrel.isEmpty(), "nothing went in");
                    helper.assertValueEqual(provider.logic().inFlight(), 0, "nothing in flight");
                    helper.assertValueEqual(CraftingDispatcher.dispatch(network, fitting, 1, needs(fitting, 1),
                            DispatchStrategy.FASTEST), 1, "81 inputs of 27 items pushed");
                    List<Item> items = items(27);
                    for (int i = 0; i < 27; i++) {
                        helper.assertValueEqual(barrel.countItem(items.get(i)), 3, "three of item " + i);
                    }
                }).thenSucceed();
    }

    /**
     * With the cap lowered to 20: the terminal refuses slot 20 and a 21-input draft, while an 81-input pattern encoded
     * before still loads into the draft and is still pushed by a provider.
     */
    private static void loweredCap(GameTestHelper helper) {
        helper.assertValueEqual(StorageServerConfig.CRAFTING_PATTERN_MAX_INPUTS.getAsInt(), LOWERED_CAP,
                "the environment's cap");
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "pattern_inputs_low");
        PatternTerminalBlockEntity terminal = terminal(helper, new BlockPos(1, 1, 5));
        TerminalMenu menu = TerminalMenu.server(1, player.getInventory(), terminal, update -> {
        });
        PatternPanel panel = PatternGameTests.panel(menu);
        click(menu, player, Action.MODE_PROCESSING, 0);
        List<Item> items = items(LOWERED_CAP + 1);
        helper.assertTrue(panel.ghost(player, LOWERED_CAP - 1, key(items.get(0))), "the last slot");
        helper.assertTrue(!panel.ghost(player, LOWERED_CAP, key(items.get(0))), "a slot above the cap");
        PatternEncoder encoder = terminal.encoder();
        for (int i = 0; i <= LOWERED_CAP; i++) {
            encoder.setKey(i, key(items.get(i)));
        }
        encoder.setKey(PatternDraft.INPUTS, IRON);
        player.getInventory().add(new ItemStack(PatternContent.BLANK_PATTERN.get()));
        click(menu, player, Action.ENCODE, 0);
        helper.assertTrue(panel.result() == PatternEncoder.Result.TOO_MANY_INPUTS, "21 inputs refused");
        helper.assertValueEqual(count(player, PatternContent.BLANK_PATTERN.get()), 1, "the blank kept");

        CraftingPattern before = wide(DEFAULT_CAP, 27);
        menu.setCarried(PatternItem.encode(before));
        click(menu, player, Action.LOAD, 0);
        menu.setCarried(ItemStack.EMPTY);
        helper.assertValueEqual(panel.draft().filledInputs(), DEFAULT_CAP, "an older pattern loads whole");

        helper.setBlock(NetworkGameTests.at(4), Blocks.BARREL);
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        helper.setBlock(NetworkGameTests.at(3), ProviderContent.PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.FACING, Direction.EAST));
        PatternProviderBlockEntity provider = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(3),
                PatternProviderBlockEntity.class);
        provider.logic().slots().setItem(0, PatternItem.encode(before));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(provider.network() != null, "networked"))
                .thenExecute(
                        () -> helper.assertValueEqual(
                                CraftingDispatcher.dispatch(Objects.requireNonNull(provider.network()), before, 1,
                                        needs(before, 1), DispatchStrategy.FASTEST),
                                1, "the older pattern still crafts"))
                .thenSucceed();
    }
}
