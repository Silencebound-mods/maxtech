package dev.silencebound.maxtech.lib.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicPort;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.LogicSetting;
import dev.silencebound.maxtech.lib.api.logic.NodeSettingsView;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Every built-in node type is registered with Lib's logic api under its saved bare id, as Storage describes it. */
class NodeTypesApiTest {
    @Test
    void everyBuiltInTypeIsInLibsRegistry() {
        NodeTypes.init();
        int builtIn = 0;
        for (NodeType type : NodeTypes.all()) {
            if (type.scripted() || type.api().isPresent()) {
                // Script and behaviour types are described by their own registrations.
                continue;
            }
            builtIn++;
            LogicNodeType api = LogicRegistry.node(type.id()).orElseThrow(() -> new AssertionError(type.id()));
            assertEquals(type.id(), api.id());
            assertTrue(api.bare(), type.id());
            assertEquals("maxtech_storage", api.owner());
            assertTrue(api.behaviour().isEmpty(), "Storage's evaluator runs " + type.id());
            assertEquals(type.category().name(), api.category().name());
            assertEquals(type.nameKey(), api.nameKey());
            assertEquals(type.descriptionKey(), api.descriptionKey());
            assertEquals(type.sentenceKey(), api.sentenceKey());
            assertEquals(type.cost(), api.cost());
            assertEquals(type.memory(), api.memory());
            assertEquals(type.actionPoints(), api.actionPoints(), type.id());
            assertEquals(type.breaksLoops(), api.breaksLoops());
            assertEquals(type.common(), api.common());
            assertPorts(type.inputs(), api.inputs());
            assertPorts(type.declaredOutputs(), api.outputs());
            assertEquals(type.settings().size(), api.settings().size());
            for (int i = 0; i < type.settings().size(); i++) {
                SettingSpec spec = type.settings().get(i);
                LogicSetting setting = api.settings().get(i);
                assertEquals(
                        List.of(spec.name(), spec.kind().name(), spec.min(), spec.max(), spec.defaultValue(),
                                spec.choices(), spec.required(), spec.nameKey()),
                        List.of(setting.name(), setting.kind().name(), setting.min(), setting.max(),
                                setting.defaultValue(), setting.choices(), setting.required(), setting.nameKey()),
                        type.id() + " setting " + spec.name());
            }
        }
        assertFalse(builtIn == 0);
        List<String> storageIds = NodeTypes.all().stream().filter(type -> !type.scripted() && type.api().isEmpty())
                .map(NodeType::id).toList();
        // The core's behaviour types (Band, lists, Text format) have bare ids too, but run through their behaviours.
        List<String> bareIds = LogicRegistry.nodes().stream().filter(type -> type.bare() && type.behaviour().isEmpty())
                .map(LogicNodeType::id).toList();
        assertEquals(storageIds, bareIds, "the registry's bare ids are the core's own types, in palette order");
        for (NodeType type : List.of(CoreNodes.BAND, CoreNodes.TEXT_FORMAT, ListNodes.MAKE_LIST)) {
            LogicNodeType api = type.api().orElseThrow();
            assertTrue(api.bare() && api.owner().equals("maxtech_storage"), type.id());
        }
        assertEquals(builtIn, bareIds.size());
    }

    /** The ports a node shows with its settings: the api type picks the same ones as Storage's type. */
    @Test
    void portShapesMatchStoragesTypes() {
        List<NodeSettings<String>> samples = List.of(NodeSettings.empty(),
                NodeSettings.<String>empty().withNumber(Sequences.STEPS, 2),
                NodeSettings.<String>empty().withNumber(Sequences.STEPS, 99),
                NodeSettings.<String>empty().withText(NodeTypes.KIND, "yes_no"),
                NodeSettings.<String>empty().withText(NodeTypes.KIND, "label"),
                NodeSettings.<String>empty().withText(NodeTypes.KIND, "nonsense"));
        int shaped = 0;
        for (NodeType type : NodeTypes.all()) {
            LogicNodeType api = LogicRegistry.node(type.id()).orElseThrow();
            for (NodeSettings<String> settings : samples) {
                NodeSettingsView view = NodeTypes.settingsView(type, settings);
                assertPorts(type.inputs(settings), api.inputs(view));
                assertPorts(type.outputs(settings), api.outputs(view));
                if (type.outputs(settings).size() != type.declaredOutputs().size()) {
                    shaped++;
                }
            }
        }
        assertTrue(shaped > 0, "some types show fewer ports than they declare");
    }

    private static void assertPorts(List<Port> ports, List<LogicPort> api) {
        assertEquals(ports.size(), api.size());
        for (int i = 0; i < ports.size(); i++) {
            Port port = ports.get(i);
            LogicPort apiPort = api.get(i);
            assertEquals(List.of(port.name(), port.type().name(), port.required(), port.fallback(), port.nameKey()),
                    List.of(apiPort.name(), apiPort.type().name(), apiPort.required(), apiPort.fallback(),
                            apiPort.nameKey()));
        }
    }
}
