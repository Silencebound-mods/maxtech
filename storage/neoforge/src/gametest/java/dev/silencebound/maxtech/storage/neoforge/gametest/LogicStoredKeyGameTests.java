package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.storage.logic.nodes.StorageNodes;
import com.mojang.serialization.Dynamic;
import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.lib.logic.GraphText;
import dev.silencebound.maxtech.lib.logic.LogicEvaluator;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.storage.logic.controller.LogicContent;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.lib.logic.template.LogicTemplate;
import dev.silencebound.maxtech.storage.logic.controller.LogicTemplateListener;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.port.PortBlock;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The logic controller on Lib's stored keys (ADR-0017, StoredKey part b2b2): graphs, cards, shared texts and templates
 * saved with stack keys load as their stored keys and count, listen and move as before; a key of a kind no mod
 * registers loads, counts 0, is never moved and saves back unchanged; the energy key is no stored resource, so it
 * counts 0 and no device moves it.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class LogicStoredKeyGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final List<String> NAMES = new ArrayList<>();
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final StoredKey<FluidKey> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));
    private static final BlockPos PORT = NetworkGameTests.at(4);
    private static final BlockPos CHEST = NetworkGameTests.at(5);
    private static final String MISSING_KIND = "maxtech_missing:essence";

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("kindkey_logic_old_graphs_count_and_listen", LogicStoredKeyGameTests::oldGraphsCount);
        register("kindkey_logic_old_card_text_template_load", LogicStoredKeyGameTests::oldSharedLoad);
        register("kindkey_logic_unknown_kind_kept", LogicStoredKeyGameTests::unknownKindKept);
        register("kindkey_logic_energy_never_counted_or_moved", LogicStoredKeyGameTests::energyNeverMoved);
        register("kindkey_logic_mover_exact_counts", LogicStoredKeyGameTests::moverExactCounts);
        register("kindkey_logic_remote_value_names_kept", LogicStoredKeyGameTests::remoteValueNamesKept);
    }

    private LogicStoredKeyGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("logic_kindkey"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 300);
        }
    }

    // ---- helpers

    /**
     * {@code tag} with every item and fluid stored key in it written as the stack key saved before stored keys
     * ({@code {"kind": "item", "id": ...}}); {@code converted[0]} counts them.
     */
    static Tag oldFormat(RegistryOps<Tag> ops, Tag tag, int[] converted) {
        if (tag instanceof CompoundTag compound) {
            String kind = compound.getString(StoredKey.TYPE_FIELD);
            if (kind.equals(ResourceTypes.ITEM.id().toString()) || kind.equals(ResourceTypes.FLUID.id().toString())) {
                StoredKey<?> stack = StoredKey.CODEC.parse(ops, compound).getOrThrow();
                if (!StorageKeys.movable(stack)) {
                    throw new GameTestAssertException("not an item or fluid key: " + compound);
                }
                converted[0]++;
                return StorageKeys.STACK_FORMAT.encodeStart(ops, stack).getOrThrow();
            }
            CompoundTag out = new CompoundTag();
            for (String name : compound.getAllKeys()) {
                Tag value = compound.get(name);
                if (value != null) {
                    out.put(name, oldFormat(ops, value, converted));
                }
            }
            return out;
        }
        if (tag instanceof ListTag list) {
            ListTag out = new ListTag();
            for (Tag each : list) {
                out.add(oldFormat(ops, each, converted));
            }
            return out;
        }
        return tag;
    }

    /** Whether {@code tag} holds {@code wanted} anywhere. */
    private static boolean contains(Tag tag, Tag wanted) {
        if (tag.equals(wanted)) {
            return true;
        }
        if (tag instanceof CompoundTag compound) {
            for (String name : compound.getAllKeys()) {
                Tag value = compound.get(name);
                if (value != null && contains(value, wanted)) {
                    return true;
                }
            }
        } else if (tag instanceof ListTag list) {
            for (Tag each : list) {
                if (contains(each, wanted)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The controller saves remote values under the watched key's text from before Lib 0.36.0 renamed kind keys to
     * stored keys; it must stay the same, or values saved before the rename no longer match.
     */
    private static void remoteValueNamesKept(GameTestHelper helper) {
        helper.assertValueEqual(LogicKey.savedText(LogicKey.of(COBBLE)),
                "Stack[key=KindKey[kind=ResourceKind[maxtech_lib:item], key=ItemKey[minecraft:cobblestone]]]", "item");
        helper.assertValueEqual(LogicKey.savedText(LogicKey.of(WATER)),
                "Stack[key=KindKey[kind=ResourceKind[maxtech_lib:fluid], key=FluidKey[minecraft:water]]]", "fluid");
        CompoundTag raw = unknownStoredKey();
        StoredKey<?> unknown = UnknownResource.key(ResourceLocation.parse(MISSING_KIND), raw);
        helper.assertValueEqual(LogicKey.savedText(LogicKey.of(unknown)),
                "Stack[key=KindKey[kind=ResourceKind[maxtech_lib:unknown], key=UnknownResource[kind=" + MISSING_KIND
                        + ", raw=" + raw + "]]]",
                "unknown resource");
        helper.succeed();
    }

    /** A saved key of {@link #MISSING_KIND}, as a removed mod's resource would be saved. */
    private static CompoundTag unknownStoredKey() {
        CompoundTag key = new CompoundTag();
        key.putString(StoredKey.TYPE_FIELD, MISSING_KIND);
        key.putString("essence", "maxtech_missing:fire");
        return key;
    }

    private static LogicGraph<LogicKey> count(LogicKey key, String label) {
        return new LogicControllerGameTests.Graph()
                .node(1, StorageNodes.ITEM_COUNT, s -> s.withItem("item", key).withText("label", label)).build();
    }

    private static long out(LogicControllerBlockEntity entity, int graph, int node, String output) {
        LogicEvaluator<LogicKey> evaluator = entity.worker().evaluator(graph)
                .orElseThrow(() -> new GameTestAssertException("graph " + graph + " is paused"));
        return evaluator.value(evaluator.graph().slot(node, output));
    }

    private static void ran(GameTestHelper helper, LogicControllerBlockEntity entity, int graphs) {
        for (int g = 0; g < graphs; g++) {
            LogicEvaluator<LogicKey> evaluator = entity.worker().evaluator(g)
                    .orElseThrow(() -> new GameTestAssertException("graph is paused"));
            helper.assertTrue(evaluator.runs() > 0, "a graph has not run yet");
        }
    }

    /** Saves the controller at {@code pos} in the old key format, places a new one and loads the old save into it. */
    private static LogicControllerBlockEntity reloadOld(GameTestHelper helper, LogicControllerBlockEntity entity,
            BlockPos pos, int expectedKeys) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        int[] converted = new int[1];
        CompoundTag old = (CompoundTag) oldFormat(ops, entity.saveWithoutMetadata(helper.getLevel().registryAccess()),
                converted);
        helper.assertTrue(converted[0] >= expectedKeys, "old-format keys written: " + converted[0]);
        helper.setBlock(pos, Blocks.AIR);
        helper.setBlock(pos, LogicContent.CONTROLLER.get());
        LogicControllerBlockEntity loaded = LogicControllerGameTests.entity(helper, pos);
        loaded.loadCustomOnly(old, helper.getLevel().registryAccess());
        return loaded;
    }

    private static PortBlockEntity port(GameTestHelper helper) {
        helper.setBlock(PORT, PortContent.PORT.get().defaultBlockState().setValue(PortBlock.FACING, Direction.EAST)
                .setValue(PortBlock.MODE, PortMode.EXPORT));
        return GameTestHelpers.getBlockEntity(helper, PORT, PortBlockEntity.class);
    }

    private static ChestBlockEntity chest(GameTestHelper helper) {
        helper.setBlock(CHEST, Blocks.CHEST);
        return GameTestHelpers.getBlockEntity(helper, CHEST, ChestBlockEntity.class);
    }

    private static int cobbleIn(ChestBlockEntity chest) {
        int total = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            if (chest.getItem(i).is(Items.COBBLESTONE)) {
                total += chest.getItem(i).getCount();
            }
        }
        return total;
    }

    // ---- tests

    /**
     * Graphs saved with stack keys (an item count, a labelled item count, a fluid amount, a count by tag and an
     * item-moves node for water) load into a new controller equal to the graphs made now, count the same and hear the
     * fluid's committed move through the move listener; saved again they hold stored keys.
     */
    private static void oldGraphsCount(GameTestHelper helper) {
        LogicControllerBlockEntity first = LogicControllerGameTests.setUp(helper, "lk_old");
        TestStorage.TestDevice box = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(2),
                TestStorage.TestDevice.class);
        box.setLabel(DeviceLabel.of("box", null));
        List<LogicGraph<LogicKey>> graphs = List.of(count(LogicKey.of(COBBLE), ""), count(LogicKey.of(COBBLE), "box"),
                new LogicControllerGameTests.Graph()
                        .node(1, StorageNodes.FLUID_AMOUNT, s -> s.withItem("fluid", LogicKey.of(WATER))).build(),
                new LogicControllerGameTests.Graph()
                        .node(1, StorageNodes.COUNT_BY_TAG, s -> s.withItem("tag", LogicKey.tag(ItemTags.LOGS)))
                        .build(),
                new LogicControllerGameTests.Graph()
                        .node(1, StorageNodes.ITEM_MOVES, s -> s.withItem("item", LogicKey.of(WATER)))
                        .node(2, NodeTypes.COUNTER, s -> s).wire(1, "moved", 2, "up").build());
        BlockPos pos = NetworkGameTests.at(3);
        LogicControllerBlockEntity[] loaded = new LogicControllerBlockEntity[1];
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, first)).thenExecute(() -> {
            for (int g = 0; g < graphs.size(); g++) {
                first.worker().setGraph(g, "G" + g, graphs.get(g));
            }
        }).thenWaitUntil(() -> ran(helper, first, graphs.size())).thenExecute(() -> {
            loaded[0] = reloadOld(helper, first, pos, 4);
            for (int g = 0; g < graphs.size(); g++) {
                helper.assertValueEqual(loaded[0].worker().graph(g), graphs.get(g), "graph " + g + " after the load");
            }
        }).thenWaitUntil(() -> ran(helper, loaded[0], graphs.size())).thenIdle(3).thenExecute(() -> {
            NetworkState network = LogicControllerGameTests.network(helper, loaded[0]);
            NetworkGameTests.insert(network, COBBLE, 7);
            NetworkGameTests.insert(network, WATER, 1_500);
            NetworkGameTests.insert(network, StorageKeys.of(ItemKey.of(Items.OAK_LOG)), 5);
        }).thenIdle(5).thenExecute(() -> {
            LogicControllerBlockEntity entity = loaded[0];
            helper.assertValueEqual(out(entity, 0, 1, "count"), 7L, "item count");
            helper.assertValueEqual(out(entity, 1, 1, "count"), 7L, "labelled item count");
            helper.assertValueEqual(out(entity, 2, 1, "amount_mb"), 1_500L, "fluid amount");
            helper.assertValueEqual(out(entity, 3, 1, "count"), 5L, "count by tag");
            helper.assertValueEqual(out(entity, 4, 2, "count"), 1L, "the water's move heard");
            helper.assertValueEqual(out(entity, 4, 1, "amount"), 1_500L, "the water's move amount");
            int[] again = new int[1];
            oldFormat(CellGameTests.ops(helper), entity.saveWithoutMetadata(helper.getLevel().registryAccess()), again);
            helper.assertTrue(again[0] >= 4, "saved again with stored keys: " + again[0]);
        }).thenSucceed();
    }

    /** A logic card's graph, a shared text and a template saved with stack keys load equal to the ones made now. */
    private static void oldSharedLoad(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph()
                .node(1, StorageNodes.ITEM_COUNT, s -> s.withItem("item", LogicKey.of(COBBLE)))
                .node(2, StorageNodes.FLUID_AMOUNT, s -> s.withItem("fluid", LogicKey.of(WATER))).build();
        int[] converted = new int[1];
        CompoundTag old = (CompoundTag) oldFormat(ops, LogicKey.GRAPH_CODEC.encodeStart(ops, graph).getOrThrow(),
                converted);
        helper.assertValueEqual(converted[0], 2, "old-format keys");

        GraphText.Read<LogicKey> card = GraphText.fromData(new Dynamic<>(ops, old), "Card", 64, LogicKey.GRAPH_CODEC);
        helper.assertValueEqual(card.error(), "", "the card's error");
        helper.assertValueEqual(card.graph(), Optional.of(graph), "the card's graph");

        String text = GraphText.writeData("Shared", old).orElseThrow();
        GraphText.Read<LogicKey> shared = GraphText.read(text, GraphText.HARD_MAX_LENGTH, 64, LogicKey.GRAPH_CODEC,
                ops);
        helper.assertValueEqual(shared.graph(), Optional.of(graph), "the shared text's graph");

        LogicTemplate<LogicKey> template = new LogicTemplate<>("Old", "", "storage", Optional.empty(), graph);
        Tag oldTemplate = oldFormat(ops, LogicTemplateListener.CODEC.encodeStart(ops, template).getOrThrow(),
                new int[1]);
        helper.assertValueEqual(LogicTemplateListener.CODEC.parse(ops, oldTemplate).getOrThrow(), template,
                "the template");
        helper.succeed();
    }

    /**
     * A graph counting a key of a kind no mod registers loads it as an unknown resource, reads 0 on a network full of
     * other things, is saved back with the key unchanged, and neither a port nor an interface moves or reads it.
     */
    private static void unknownKindKept(GameTestHelper helper) {
        LogicControllerBlockEntity first = LogicControllerGameTests.setUp(helper, "lk_unknown");
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        StoredKey<?> unknown = StoredKey.CODEC.parse(ops, unknownStoredKey()).getOrThrow();
        helper.assertTrue(unknown.isUnknown(), "an unknown resource");
        PortBlockEntity port = port(helper);
        chest(helper);
        InterfaceBlockEntity iface = iface(helper);
        BlockPos pos = NetworkGameTests.at(3);
        LogicControllerBlockEntity[] loaded = new LogicControllerBlockEntity[1];
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, first)).thenExecute(() -> {
            NetworkGameTests.insert(LogicControllerGameTests.network(helper, first), COBBLE, 64);
            first.worker().setGraph(0, "Unknown", count(LogicKey.of(unknown), ""));
        }).thenWaitUntil(() -> ran(helper, first, 1)).thenExecute(() -> {
            CompoundTag saved = first.saveWithoutMetadata(helper.getLevel().registryAccess());
            helper.assertTrue(contains(saved, unknownStoredKey()), "the key saved unchanged");
            helper.setBlock(pos, Blocks.AIR);
            helper.setBlock(pos, LogicContent.CONTROLLER.get());
            loaded[0] = LogicControllerGameTests.entity(helper, pos);
            loaded[0].loadCustomOnly(saved, helper.getLevel().registryAccess());
        }).thenWaitUntil(() -> ran(helper, loaded[0], 1)).thenIdle(3).thenExecute(() -> {
            helper.assertValueEqual(out(loaded[0], 0, 1, "count"), 0L, "the unknown kind's count");
            helper.assertTrue(
                    contains(loaded[0].saveWithoutMetadata(helper.getLevel().registryAccess()), unknownStoredKey()),
                    "saved back unchanged");
            long now = helper.getLevel().getGameTime();
            helper.assertValueEqual(port.logicMove(unknown, 10, true, now), 0L, "moved into the chest");
            helper.assertValueEqual(port.logicMove(unknown, 10, false, now), 0L, "moved out of the chest");
            helper.assertValueEqual(port.logicHeld(unknown), 0L, "held by the chest");
            iface.worker().config().setItem(0, new ItemStack(Items.COBBLESTONE, 16));
            helper.assertValueEqual(iface.logicMove(unknown, 10, true, now), 0L, "moved into the interface");
            helper.assertValueEqual(iface.logicMove(unknown, 10, false, now), 0L, "moved out of the interface");
            helper.assertValueEqual(LogicControllerGameTests.network(helper, loaded[0]).amount(COBBLE), 64L,
                    "cobblestone stored");
        }).thenSucceed();
    }

    /** An interface next to the network's controller, on the other side from the logic controller. */
    private static InterfaceBlockEntity iface(GameTestHelper helper) {
        BlockPos ifacePos = NetworkGameTests.at(0);
        helper.setBlock(ifacePos, InterfaceContent.INTERFACE.get());
        return GameTestHelpers.getBlockEntity(helper, ifacePos, InterfaceBlockEntity.class);
    }

    /**
     * The energy key counts 0 in an item count although the network stores energy, and neither a port nor an interface
     * moves it either way, while the same interface moves cobblestone into its stock: energy reaches logic only through
     * its energy nodes.
     */
    private static void energyNeverMoved(GameTestHelper helper) {
        LogicControllerBlockEntity entity = LogicControllerGameTests.setUp(helper, "lk_energy");
        StoredKey<?> energy = new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE);
        PortBlockEntity port = port(helper);
        chest(helper);
        InterfaceBlockEntity iface = iface(helper);
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity)).thenExecute(() -> {
            NetworkGameTests.insert(LogicControllerGameTests.network(helper, entity), COBBLE, 64);
            entity.worker().setGraph(0, "Energy", count(LogicKey.of(energy), ""));
        }).thenWaitUntil(() -> ran(helper, entity, 1)).thenIdle(3).thenExecute(() -> {
            NetworkState network = LogicControllerGameTests.network(helper, entity);
            long stored = network.storedEnergy();
            helper.assertTrue(stored > 0, "the network stores no energy");
            helper.assertValueEqual(out(entity, 0, 1, "count"), 0L, "the energy key's count");
            long now = helper.getLevel().getGameTime();
            helper.assertValueEqual(port.logicMove(energy, 100, true, now), 0L, "the port moved energy out");
            helper.assertValueEqual(port.logicMove(energy, 100, false, now), 0L, "the port moved energy in");
            helper.assertValueEqual(port.logicHeld(energy), 0L, "the port's held energy");
            iface.worker().config().setItem(0, new ItemStack(Items.COBBLESTONE, 16));
            helper.assertValueEqual(iface.logicMove(energy, 100, true, now), 0L, "the interface moved energy out");
            helper.assertValueEqual(iface.logicMove(energy, 100, false, now), 0L, "the interface moved energy in");
            helper.assertValueEqual(network.amount(energy), 0L, "energy as a stored resource");
            helper.assertValueEqual(network.storedEnergy(), stored, "the network's energy");
            // In the same tick, before the stock task fills the slot itself.
            helper.assertValueEqual(iface.logicMove(COBBLE, 10, true, now), 10L, "the interface moved cobblestone in");
            helper.assertValueEqual(network.amount(COBBLE), 54L, "cobblestone stored");
        }).thenSucceed();
    }

    /**
     * A port moves exactly what a stored key asks: 10 of 50 cobblestone into the chest, then 4 back, with what it holds
     * read by stored key; water, which the chest does not hold, moves nothing. Nothing is made or lost.
     */
    private static void moverExactCounts(GameTestHelper helper) {
        LogicControllerBlockEntity entity = LogicControllerGameTests.setUp(helper, "lk_mover");
        PortBlockEntity port = port(helper);
        ChestBlockEntity chest = chest(helper);
        StoredKey<?> cobble = COBBLE;
        StoredKey<?> water = WATER;
        helper.startSequence()
                .thenWaitUntil(
                        () -> helper.assertTrue(port.network() == LogicControllerGameTests.network(helper, entity),
                                "the port is not in the network"))
                .thenExecute(() -> {
                    NetworkState network = LogicControllerGameTests.network(helper, entity);
                    NetworkGameTests.insert(network, COBBLE, 50);
                    NetworkGameTests.insert(network, WATER, 1_000);
                }).thenIdle(25).thenExecute(() -> {
                    NetworkState network = LogicControllerGameTests.network(helper, entity);
                    long now = helper.getLevel().getGameTime();
                    helper.assertValueEqual(port.logicMove(cobble, 10, true, now), 10L, "moved into the chest");
                    helper.assertValueEqual(cobbleIn(chest), 10, "in the chest");
                    helper.assertValueEqual(network.amount(cobble), 40L, "stored");
                    helper.assertValueEqual(port.logicHeld(cobble), 10L, "held, read by stored key");
                    helper.assertValueEqual(port.logicMove(cobble, 4, false, now), 4L, "moved out of the chest");
                    helper.assertValueEqual(cobbleIn(chest), 6, "in the chest after");
                    helper.assertValueEqual(network.amount(cobble), 44L, "stored after");
                    helper.assertValueEqual(port.logicMove(water, 500, true, now), 0L, "water into a chest");
                    helper.assertValueEqual(network.amount(water), 1_000L, "water stored");
                }).thenSucceed();
    }
}
