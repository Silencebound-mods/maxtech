package dev.silencebound.maxtech.lib.client.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The tidy glide: nodes start drawn at their old places, reach the new ones, and stay put when motion is off. */
class GlideTest {
    private static final int MS = 140;

    @BeforeAll
    static void init() {
        NodeTypes.init();
    }

    private static LogicNode<String> node(int id, int x, int y) {
        return new LogicNode<>(id, NodeTypes.NOT, x, y, NodeSettings.empty());
    }

    private static Int2ObjectOpenHashMap<LogicNode<String>> now() {
        Int2ObjectOpenHashMap<LogicNode<String>> map = new Int2ObjectOpenHashMap<>();
        map.put(1, node(1, 100, 40));
        map.put(2, node(2, 8, 8));
        return map;
    }

    private static Int2ObjectOpenHashMap<int[]> before() {
        Int2ObjectOpenHashMap<int[]> map = new Int2ObjectOpenHashMap<>();
        map.put(1, new int[]{300, 200});
        map.put(2, new int[]{8, 8});
        return map;
    }

    @Test
    void nodesStartAtTheOldPlaceAndReachTheNewOne() {
        Glide glide = new Glide(MS);
        Int2ObjectOpenHashMap<LogicNode<String>> nodes = now();
        glide.start(before(), nodes, 1000, true);
        assertTrue(glide.active());
        assertEquals(300, glide.x(nodes.get(1), 1000));
        assertEquals(200, glide.y(nodes.get(1), 1000));
        int mid = glide.x(nodes.get(1), 1000 + MS / 2);
        assertTrue(mid > 100 && mid < 300, "in between at half time: " + mid);
        assertEquals(100, glide.x(nodes.get(1), 1000 + MS));
        assertEquals(40, glide.y(nodes.get(1), 1000 + MS));
        assertEquals(100, glide.x(nodes.get(1), 5000));
        assertEquals(8, glide.x(nodes.get(2), 1000), "a node that did not move is not offset");
        glide.finish(1000 + MS + 1);
        assertFalse(glide.active(), "the glide is dropped once it ran out");
    }

    @Test
    void withMotionOffNodesAreAtTheirNewPlacesAtOnce() {
        Glide glide = new Glide(MS);
        Int2ObjectOpenHashMap<LogicNode<String>> nodes = now();
        glide.start(before(), nodes, 1000, false);
        assertFalse(glide.active());
        assertEquals(100, glide.x(nodes.get(1), 1000));
        assertEquals(40, glide.y(nodes.get(1), 1000));
    }
}
