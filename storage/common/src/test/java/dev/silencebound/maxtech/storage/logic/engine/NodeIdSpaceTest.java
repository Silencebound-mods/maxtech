package dev.silencebound.maxtech.storage.logic.engine;

import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.ScriptNodeSpec;
import dev.silencebound.maxtech.lib.logic.ScriptNodes;

import dev.silencebound.maxtech.storage.logic.nodes.StorageNodes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicPortType;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Built-in types, other mods' nodes and pack script nodes share one id space, Lib's {@link LogicRegistry}: a clash
 * between any of them fails at registration, and saved graphs resolve ids through it.
 */
class NodeIdSpaceTest {
    private static final String ADDON = "idspace:vat_done";

    @AfterEach
    void forget() {
        ScriptNodes.clearForTests();
        LogicRegistry.unregisterForTests(ADDON);
    }

    private static LogicNodeType addon(String id) {
        return LogicNodeType.builder("idspace", id).output("done", LogicPortType.EVENT).behaviour(context -> {
        }).build();
    }

    private static ScriptNodeSpec script(String id) {
        return ScriptNodeSpec.of(id).output("out", "number").evaluate(context -> {
        });
    }

    @Test
    void aScriptNodeCannotTakeAnAddonNodesId() {
        LogicRegistry.register(addon(ADDON));
        assertThrows(IllegalArgumentException.class, () -> ScriptNodes.register(script(ADDON)));
        assertTrue(ScriptNodes.byId(ADDON).isEmpty(), "the refused script type is not kept");
    }

    @Test
    void anAddonNodeCannotTakeAScriptNodesId() {
        NodeType registered = ScriptNodes.register(script(ADDON));
        assertThrows(IllegalArgumentException.class, () -> LogicRegistry.register(addon(ADDON)));
        assertSame(registered, NodeTypes.byId(ADDON).orElseThrow());
        assertEquals(LogicRegistry.node(ADDON).orElseThrow().nameKey(), registered.nameKey());
    }

    @Test
    void noModTakesABuiltInId() {
        NodeTypes.init();
        assertThrows(IllegalArgumentException.class, () -> LogicRegistry
                .register(LogicNodeType.builder("maxtech_storage", StorageNodes.ITEM_COUNT.id()).build()));
    }

    @Test
    void savedIdsResolveThroughTheRegistry() {
        NodeTypes.init();
        assertSame(StorageNodes.ITEM_COUNT, decode(StorageNodes.ITEM_COUNT.id()));
        LogicRegistry.register(addon(ADDON));
        NodeType addon = decode(ADDON);
        assertFalse(addon.missingScript(), "another mod's behaviour node loads as itself");
        assertTrue(addon.api().isPresent());
        assertSame(addon, NodeTypes.byId(ADDON).orElseThrow());
        assertFalse(NodeTypes.CODEC.parse(JsonOps.INSTANCE, new JsonPrimitive("no_such_node")).isSuccess());
    }

    private static NodeType decode(String id) {
        return NodeTypes.CODEC.parse(JsonOps.INSTANCE, new JsonPrimitive(id)).getOrThrow();
    }
}
