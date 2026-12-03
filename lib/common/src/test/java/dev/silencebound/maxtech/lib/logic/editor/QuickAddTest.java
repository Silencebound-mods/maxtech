package dev.silencebound.maxtech.lib.logic.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Port;
import dev.silencebound.maxtech.lib.logic.PortType;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Quick-add lists only nodes that can take the end of a wire (any port type, the list and text wires included), and
 * typing narrows the list by words of the title.
 */
class QuickAddTest {
    @BeforeAll
    static void init() {
        NodeTypes.init();
    }

    private static boolean hasPort(NodeType type, PortType port, boolean inputs) {
        for (Port candidate : inputs ? type.inputs(NodeSettings.empty()) : type.outputs(NodeSettings.empty())) {
            if (candidate.type() == port) {
                return true;
            }
        }
        return false;
    }

    @Test
    void fromAnOutputOnlyNodesWithAnInputOfThatTypeFit() {
        for (PortType type : PortType.values()) {
            List<NodeType> fits = Palette.compatible(type, true);
            for (NodeType node : fits) {
                assertTrue(hasPort(node, type, true), node.id() + " has no " + type + " input");
            }
            for (NodeType node : Palette.allTypes()) {
                if (hasPort(node, type, true)) {
                    assertTrue(fits.contains(node), node.id() + " takes " + type + " but was hidden");
                }
            }
        }
    }

    @Test
    void fromAnInputOnlyNodesThatGiveThatTypeFit() {
        for (PortType type : PortType.values()) {
            for (NodeType node : Palette.compatible(type, false)) {
                assertTrue(Palette.joinPort(node, type, false).isPresent(), node.id());
            }
        }
        assertFalse(Palette.compatible(PortType.LIST, false).isEmpty(), "something gives a list");
        assertFalse(Palette.compatible(PortType.TEXT, true).isEmpty(), "something takes a text");
    }

    @Test
    void aTypeHidesNodesThatCannotTakeIt() {
        List<NodeType> all = Palette.allTypes();
        for (PortType type : PortType.values()) {
            assertTrue(Palette.compatible(type, true).size() < all.size(), type + " filters something out");
        }
        assertFalse(Palette.compatible(PortType.YES_NO, true).contains(NodeTypes.CONSTANT),
                "a constant has no input to take a yes/no");
        assertTrue(Palette.compatible(PortType.YES_NO, false).contains(NodeTypes.CONSTANT),
                "a constant can give a yes/no");
    }

    @Test
    void searchMatchesEveryWordAnywhereAndPutsPrefixesFirst() {
        List<NodeType> types = List.of(NodeTypes.AND, NodeTypes.NOT, NodeTypes.CONSTANT);
        java.util.function.Function<NodeType, String> title = type -> type == NodeTypes.AND
                ? "Both of two"
                : type == NodeTypes.NOT ? "Not two" : "Constant";
        assertEquals(types, Palette.search(types, "", title));
        assertEquals(List.of(NodeTypes.AND, NodeTypes.NOT), Palette.search(types, "TWO", title));
        assertEquals(List.of(NodeTypes.NOT), Palette.search(types, "not", title));
        assertEquals(List.of(NodeTypes.AND), Palette.search(types, "of  two", title));
        assertEquals(List.of(), Palette.search(types, "zzz", title));
        assertEquals(List.of(NodeTypes.NOT, NodeTypes.CONSTANT), Palette.search(types, "n", title),
                "titles that start with the word come first");
    }
}
