package dev.silencebound.maxtech.storage.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicPort;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.LogicSetting;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Every built-in node type is registered with Lib's logic api under its saved bare id, as Storage describes it. */
class NodeTypesApiTest {
    @Test
    void everyBuiltInTypeIsInLibsRegistry() {
        NodeTypes.init();
        int builtIn = 0;
        for (NodeType type : NodeTypes.all()) {
            if (type.scripted()) {
                continue;
            }
            builtIn++;
            LogicNodeType api = LogicRegistry.node(type.id()).orElseThrow(() -> new AssertionError(type.id()));
            assertEquals(type.id(), api.id());
            assertTrue(api.bare(), type.id());
            assertEquals(MaxtechStorage.MOD_ID, api.owner());
            assertTrue(api.behaviour().isEmpty(), "Storage's evaluator runs " + type.id());
            assertEquals(type.category().name(), api.category().name());
            assertEquals(type.nameKey(), api.nameKey());
            assertEquals(type.descriptionKey(), api.descriptionKey());
            assertEquals(type.sentenceKey(), api.sentenceKey());
            assertEquals(type.cost(), api.cost());
            assertEquals(type.memory(), api.memory());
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
        assertTrue(LogicRegistry.nodes().size() >= builtIn);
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
