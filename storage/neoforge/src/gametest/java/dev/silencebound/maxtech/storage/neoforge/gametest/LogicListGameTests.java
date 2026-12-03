package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.logic.LogicList;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.logic.CompileResult;
import dev.silencebound.maxtech.lib.logic.CompiledGraph;
import dev.silencebound.maxtech.lib.logic.ListNodes;
import dev.silencebound.maxtech.lib.logic.LogicCompiler;
import dev.silencebound.maxtech.lib.logic.LogicContext;
import dev.silencebound.maxtech.lib.logic.LogicEvaluator;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Watch;
import dev.silencebound.maxtech.lib.logic.Wire;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;

/**
 * The list nodes with Storage's keys and the game's real item tags: Filter a list keeps (or drops) the entries whose
 * item is in a tag, which needs tags bound, so it is checked in game rather than in a unit test.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class LogicListGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final String FILTER = "logic_list_filter_by_item_tag";

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        StorageTests.function(FILTER, StorageTestEnvironment.clearing(LogicListGameTests::filter));
    }

    private LogicListGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("logic_list"),
                StorageTestEnvironment.plain());
        StorageTests.test(event, environment, FILTER, STRUCTURE, 100);
    }

    /** A host with nothing to read or do. */
    private static final class Host implements LogicContext<LogicKey> {
        @Override
        public long read(Watch<LogicKey> watch) {
            return 0;
        }

        @Override
        public void redstone(String label, int strength) {
        }

        @Override
        public void pulse(String label, int strength, boolean on) {
        }

        @Override
        public void setVariable(String name, long value, boolean yesNo) {
        }

        @Override
        public void runRule(String rule) {
        }
    }

    private static void filter(GameTestHelper helper) {
        LogicKey ingots = LogicKey.tag(Tags.Items.INGOTS);
        NodeSettings<LogicKey> made = NodeSettings.<LogicKey>empty().withNumber("entries", 3)
                .withItem("item_1", LogicKey.of(ItemKey.of(Items.IRON_INGOT))).withNumber("amount_1", 5)
                .withItem("item_2", LogicKey.of(ItemKey.of(Items.COBBLESTONE))).withNumber("amount_2", 9)
                .withItem("item_3", LogicKey.of(ItemKey.of(Items.GOLD_INGOT))).withNumber("amount_3", 7);
        LogicGraph<LogicKey> graph = new LogicGraph<>(
                List.of(new LogicNode<>(1, ListNodes.MAKE_LIST, 0, 0, made),
                        new LogicNode<>(2, ListNodes.LIST_FILTER, 0, 0,
                                NodeSettings.<LogicKey>empty().withItem(NodeTypes.TAG, ingots)),
                        new LogicNode<>(3, ListNodes.LIST_FILTER, 0, 0,
                                NodeSettings.<LogicKey>empty().withItem(NodeTypes.TAG, ingots).withText("keep",
                                        "drop_tag"))),
                List.of(new Wire(1, "list", 2, "list"), new Wire(1, "list", 3, "list")));
        CompileResult<LogicKey> result = LogicCompiler.compile(graph, 64);
        CompiledGraph<LogicKey> compiled = result.graph()
                .orElseThrow(() -> new GameTestAssertException("does not compile: " + result.errors()));
        LogicEvaluator<LogicKey> evaluator = new LogicEvaluator<>(compiled);
        evaluator.run(new Host(), 0);
        helper.assertValueEqual("iron_ingot=5, gold_ingot=7", entries(evaluator.list(compiled.slot(2, "list"))),
                "the ingots kept");
        helper.assertValueEqual("cobblestone=9", entries(evaluator.list(compiled.slot(3, "list"))),
                "the ingots dropped");
        helper.succeed();
    }

    private static String entries(LogicList list) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            out.append(i == 0 ? "" : ", ").append(list.key(i).id().getPath()).append('=').append(list.amount(i));
        }
        return out.toString();
    }
}
