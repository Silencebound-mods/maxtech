package dev.silencebound.maxtech.lib.client.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.api.logic.LogicCategory;
import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicPort;
import dev.silencebound.maxtech.lib.api.logic.LogicPortType;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.PortShape;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.editor.NodeLayout;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Another mod's node draws in the editor with what it registered with the logic api: its category's colour, its ports
 * in their types' colours, and as many ports as its port shape shows for its settings.
 */
class NodeLookTest {
    private static final String ADDON = "looktest:vat_done";

    @BeforeAll
    static void register() {
        NodeTypes.init();
        LogicRegistry.register(
                LogicNodeType.builder("looktest", ADDON).category(LogicCategory.TIME).input("go", LogicPortType.EVENT)
                        .input("level", LogicPortType.NUMBER).input("extra", LogicPortType.LABEL)
                        .output("done", LogicPortType.YES_NO).numberSetting("inputs", 1, 3, 2)
                        .ports(PortShape.leading("inputs", n -> n, n -> 1)).behaviour(context -> {
                        }).build());
    }

    @AfterAll
    static void forget() {
        LogicRegistry.unregisterForTests(ADDON);
    }

    private static LogicNode<String> node(NodeSettings<String> settings) {
        // A saved addon node loads as the rule core's stand-in until its host runs it; the editor still draws it.
        NodeType type = NodeTypes.CODEC.parse(JsonOps.INSTANCE, new JsonPrimitive(ADDON)).getOrThrow();
        return new LogicNode<>(1, type, 0, 0, settings);
    }

    @Test
    void addonNodeGetsItsCategoryColour() {
        LogicNode<String> node = node(NodeSettings.empty());
        assertEquals(LogicCategory.TIME, NodeLook.category(node.type()));
        assertNotEquals(NodeArt.categoryColour(LogicCategory.CHECK),
                NodeArt.categoryColour(NodeLook.category(node.type())));
    }

    @Test
    void addonNodeShowsItsPortsByItsShape() {
        LogicNode<String> node = node(NodeSettings.empty());
        List<LogicPort> inputs = NodeLook.inputs(node);
        assertEquals(List.of("go", "level"), inputs.stream().map(LogicPort::name).toList());
        assertEquals(NodeArt.portColour(LogicPortType.NUMBER), NodeArt.portColour(inputs.get(1).type()));
        assertEquals(List.of(LogicPortType.YES_NO), NodeLook.outputs(node).stream().map(LogicPort::type).toList());
        assertEquals(NodeLayout.height(2, 1, false), NodeArt.height(node));

        LogicNode<String> three = node(NodeSettings.<String>empty().withNumber("inputs", 3));
        assertEquals(3, NodeLook.inputs(three).size());
        assertEquals(NodeLayout.height(3, 1, false), NodeArt.height(three));
        assertEquals(1, NodeLook.index(NodeLook.inputs(three), "level"));
    }

    @Test
    void builtInNodesKeepTheirPorts() {
        NodeType sequence = NodeTypes.SEQUENCE;
        NodeSettings<String> settings = NodeSettings.empty();
        assertEquals(sequence.inputs(settings).size(), NodeLook.inputs(sequence, settings).size());
        assertEquals(sequence.outputs(settings).size(), NodeLook.outputs(sequence, settings).size());
        assertEquals(LogicCategory.valueOf(sequence.category().name()), NodeLook.category(sequence));
    }
}
