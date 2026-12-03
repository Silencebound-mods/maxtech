package dev.silencebound.maxtech.lib.api.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** What {@link LogicNodeType.Builder} builds and refuses, and its default lang keys. */
class LogicNodeTypeTest {
    private static final NodeBehaviour NOTHING = context -> {
    };

    private static LogicNodeType.Builder addon(String id) {
        return LogicNodeType.builder("mymod", id).behaviour(NOTHING);
    }

    @Test
    void buildsWhatWasDescribed() {
        LogicNodeType type = addon("mymod:clamp").category(LogicCategory.READ).input("value", LogicPortType.NUMBER)
                .requiredInput("when", LogicPortType.EVENT).output("result", LogicPortType.NUMBER)
                .numberSetting("value", -5, 5, 1).flagSetting("strict", true).cost(3).memory(2).common(true).build();
        assertEquals("mymod", type.owner());
        assertEquals("mymod:clamp", type.id());
        assertFalse(type.bare());
        assertEquals(LogicCategory.READ, type.category());
        assertEquals(List.of("value", "when"), type.inputs().stream().map(LogicPort::name).toList());
        assertTrue(type.inputs().get(1).required());
        assertEquals(1, type.outputs().size());
        assertEquals(LogicSettingKind.FLAG, type.setting("strict").orElseThrow().kind());
        assertTrue(type.setting("none").isEmpty());
        assertEquals(3, type.cost());
        assertEquals(2, type.memory());
        assertTrue(type.common());
        assertFalse(type.breaksLoops());
        assertSame(NOTHING, type.behaviour().orElseThrow());
    }

    @Test
    void langKeysComeFromTheNamespaceOrTheOwner() {
        LogicNodeType addon = addon("mymod:clamp").input("value", LogicPortType.NUMBER).flagSetting("strict", false)
                .build();
        assertEquals("gui.mymod.logic.node.clamp", addon.nameKey());
        assertEquals("gui.mymod.logic.node.clamp.desc", addon.descriptionKey());
        assertEquals("gui.mymod.logic.node.clamp.sentence", addon.sentenceKey());
        assertEquals("gui.mymod.logic.port.value", addon.inputs().getFirst().nameKey());
        assertEquals("gui.mymod.logic.setting.strict", addon.settings().getFirst().nameKey());
        LogicNodeType core = LogicNodeType.builder("maxtech_storage", "item_count").build();
        assertEquals("gui.maxtech_storage.logic.node.item_count", core.nameKey());
        assertTrue(core.bare());
        assertTrue(core.behaviour().isEmpty());
        LogicNodeType prefixed = LogicNodeType.builder("maxtech_storage", "and").langPrefix("gui.x.rules.")
                .output("out", LogicPortType.YES_NO).build();
        assertEquals("gui.x.rules.node.and", prefixed.nameKey());
        assertEquals("gui.x.rules.port.out", prefixed.outputs().getFirst().nameKey());
    }

    @Test
    void refusesBadIds() {
        for (String id : List.of("", "Upper", "a b", "mymod:", ":path", "a:b:c",
                "x".repeat(LogicNodeType.MAX_ID + 1))) {
            assertThrows(IllegalArgumentException.class, () -> LogicNodeType.builder("mymod", id), id);
        }
        assertThrows(IllegalArgumentException.class, () -> LogicNodeType.builder("My Mod", "mymod:x"));
    }

    @Test
    void anAddonNodeNeedsABehaviour() {
        assertThrows(IllegalArgumentException.class, () -> LogicNodeType.builder("mymod", "mymod:x").build());
    }

    @Test
    void refusesClashingPortsAndSettings() {
        assertThrows(IllegalArgumentException.class,
                () -> addon("mymod:x").input("a", LogicPortType.NUMBER).input("a", LogicPortType.YES_NO).build());
        assertThrows(IllegalArgumentException.class,
                () -> addon("mymod:x").flagSetting("a", true).numberSetting("a", 0, 1, 0).build());
        // A built-in node may offer one output per type under one name (a constant's value), but not twice the same.
        LogicNodeType.builder("maxtech_storage", "constant").output("value", LogicPortType.NUMBER)
                .output("value", LogicPortType.YES_NO).build();
        assertThrows(IllegalArgumentException.class, () -> LogicNodeType.builder("maxtech_storage", "constant")
                .output("value", LogicPortType.NUMBER).output("value", LogicPortType.NUMBER).build());
    }

    @Test
    void behaviourNodesStayInTheirLimits() {
        assertThrows(IllegalArgumentException.class, () -> addon("mymod:x").input("item", LogicPortType.ITEM).build());
        assertThrows(IllegalArgumentException.class, () -> addon("mymod:x").cost(0).build());
        assertThrows(IllegalArgumentException.class,
                () -> addon("mymod:x").cost(LogicNodeType.MAX_BEHAVIOUR_COST + 1).build());
        assertThrows(IllegalArgumentException.class,
                () -> addon("mymod:x").memory(LogicNodeType.MAX_BEHAVIOUR_MEMORY + 1).build());
        LogicNodeType.Builder many = addon("mymod:x");
        for (int i = 0; i <= LogicNodeType.MAX_BEHAVIOUR_PORTS; i++) {
            many.input("in_" + i, LogicPortType.NUMBER);
        }
        assertThrows(IllegalArgumentException.class, many::build);
        assertThrows(IllegalArgumentException.class,
                () -> LogicNodeType.builder("maxtech_storage", "x").memory(-1).build());
    }

    @Test
    void settingsCheckTheirBounds() {
        assertThrows(IllegalArgumentException.class, () -> LogicSetting.number("n", 5, 1, 3, "k"));
        assertThrows(IllegalArgumentException.class, () -> LogicSetting.number("n", 0, 10, 11, "k"));
        assertThrows(IllegalArgumentException.class, () -> LogicSetting.choice("c", List.of(), "k"));
        assertThrows(IllegalArgumentException.class, () -> LogicSetting.choice("c", List.of("a", "a"), "k"));
        assertThrows(IllegalArgumentException.class,
                () -> new LogicSetting("t", LogicSettingKind.TEXT, 0, 0, 0, List.of("a"), false, "k"));
        assertThrows(IllegalArgumentException.class,
                () -> new LogicSetting("f", LogicSettingKind.FLAG, 0, 2, 0, List.of(), false, "k"));
        assertThrows(IllegalArgumentException.class, () -> LogicSetting.text("Bad Name", false, "k"));
        assertThrows(IllegalArgumentException.class, () -> LogicSetting.text("t", false, ""));
        assertThrows(IllegalArgumentException.class,
                () -> new LogicPort("x".repeat(LogicPort.MAX_NAME + 1), LogicPortType.EVENT, false, 0, "k"));
        assertEquals(1, LogicSetting.choice("c", List.of("a", "b"), "k").max());
    }
}
