package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.logic.LogicGraph;
import dev.silencebound.maxtech.storage.logic.LogicNode;
import dev.silencebound.maxtech.storage.logic.NodeTypes;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.RegistryOps;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * A logic graph saved before Storage's node types went through Lib's logic api still loads: the fixture
 * {@code fixtures/logic_graph_bare_ids.snbt} names its nodes by their bare ids, each id decodes to the type
 * {@link NodeTypes} holds, which Lib's registry has under the same bare id (registered during mod construction, before
 * the freeze), and the graph saves back unchanged.
 * <p>
 * The fixture is what the code before the api (main at 3999f7d) saved: a throwaway GameTest there built a graph of 12
 * node kinds (item, tag, text, choice, number and flag settings, a sequence, a parameter) with
 * {@code LogicGraph}/{@code LogicNode}, encoded it with {@code LogicKey.GRAPH_CODEC} through {@code RegistryOps} over
 * {@code NbtOps}, and wrote {@code Tag.toString()} to this file.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class LogicSavedGraphGameTests {
    private static final String BARE_IDS = "logic_saved_graph_bare_ids";
    private static final String FIXTURE = "/fixtures/logic_graph_bare_ids.snbt";

    static {
        StorageTestEnvironment.init();
        StorageTests.function(BARE_IDS, LogicSavedGraphGameTests::bareIds);
    }

    private LogicSavedGraphGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        StorageTests.test(event,
                event.registerEnvironment(MaxtechStorage.id("logic_saved_graph"), StorageTestEnvironment.plain()),
                BARE_IDS, MaxtechStorage.id("empty_7x2x3"), 20);
    }

    private static void bareIds(GameTestHelper helper) {
        CompoundTag saved = fixture();
        RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
        LogicGraph<LogicKey> graph = LogicKey.GRAPH_CODEC.parse(ops, saved)
                .getOrThrow(message -> new GameTestAssertException("the saved graph does not load: " + message));
        helper.assertValueEqual(graph.nodes().size(), 12, "nodes");
        helper.assertValueEqual(graph.wires().size(), 10, "wires");
        helper.assertTrue(LogicRegistry.isFrozen(), "Lib's logic registry is frozen once the game runs");
        for (LogicNode<LogicKey> node : graph.nodes()) {
            String id = node.type().id();
            helper.assertTrue(NodeTypes.byId(id).orElse(null) == node.type(), "the built-in type " + id);
            LogicNodeType api = LogicRegistry.node(id)
                    .orElseThrow(() -> new GameTestAssertException(id + " is not in Lib's logic registry"));
            helper.assertTrue(api.bare(), id + " keeps its bare id");
            helper.assertValueEqual(api.owner(), MaxtechStorage.MOD_ID, id + "'s owner");
        }
        Tag again = LogicKey.GRAPH_CODEC.encodeStart(ops, graph)
                .getOrThrow(message -> new GameTestAssertException("the graph does not save: " + message));
        helper.assertValueEqual(again, saved, "the graph as saved again");
        helper.succeed();
    }

    private static CompoundTag fixture() {
        try (InputStream in = LogicSavedGraphGameTests.class.getResourceAsStream(FIXTURE)) {
            if (in == null) {
                throw new GameTestAssertException("missing fixture " + FIXTURE);
            }
            return TagParser.parseTag(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException | CommandSyntaxException e) {
            throw new GameTestAssertException("unreadable fixture " + FIXTURE + ": " + e.getMessage());
        }
    }
}
