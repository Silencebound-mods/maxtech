package dev.silencebound.maxtech.lib.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Groups are saved with the rule: a graph with groups round-trips, and a graph saved before groups existed loads
 * unchanged and saves back to the same data (no {@code groups} key).
 */
class NodeGroupTest {
    private static final Codec<LogicGraph<String>> CODEC = LogicGraph.codec(Codec.STRING);

    @BeforeAll
    static void init() {
        NodeTypes.init();
    }

    private static LogicGraph<String> base() {
        return new TestGraph().node(1, NodeTypes.NOT).node(2, NodeTypes.NOT).node(3, NodeTypes.AND)
                .wire(1, "result", 2, NodeTypes.VALUE).build();
    }

    @Test
    void groupsRoundTrip() {
        LogicGraph<String> base = base();
        LogicGraph<String> grouped = new LogicGraph<>(base.nodes(), base.wires(),
                List.of(new NodeGroup(1, "Input", 2, false, List.of(1, 2)),
                        new NodeGroup(4, "Collapsed", 0, true, List.of(3))));
        JsonElement json = CODEC.encodeStart(JsonOps.INSTANCE, grouped).getOrThrow();
        assertTrue(json.getAsJsonObject().has("groups"));
        assertEquals(grouped, CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
    }

    @Test
    void aGraphWithoutGroupsSavesExactlyAsBefore() {
        String saved = "{\"version\":1,\"nodes\":[{\"x\":10,\"id\":1,\"type\":\"not\"},"
                + "{\"x\":20,\"id\":2,\"type\":\"not\"}],\"wires\":[{\"from\":1,\"out\":\"result\","
                + "\"to\":2,\"in\":\"value\"}]}";
        JsonElement json = JsonParser.parseString(saved);
        LogicGraph<String> loaded = CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(List.of(), loaded.groups());
        JsonObject again = CODEC.encodeStart(JsonOps.INSTANCE, loaded).getOrThrow().getAsJsonObject();
        assertFalse(again.has("groups"), "no groups key for a graph without groups");
        assertEquals(json, again, "the same data back");
    }

    @Test
    void membersThatAreGoneAreDroppedOnLoad() {
        LogicGraph<String> base = base();
        LogicGraph<String> grouped = new LogicGraph<>(base.nodes(), base.wires(),
                List.of(new NodeGroup(1, "A", 0, false, List.of(1, 99)),
                        new NodeGroup(2, "Empty", 0, false, List.of(98)),
                        new NodeGroup(3, "Dup", 0, false, List.of(1, 3))));
        LogicGraph<String> loaded = CODEC
                .parse(JsonOps.INSTANCE, CODEC.encodeStart(JsonOps.INSTANCE, grouped).getOrThrow()).getOrThrow();
        assertEquals(
                List.of(new NodeGroup(1, "A", 0, false, List.of(1)), new NodeGroup(3, "Dup", 0, false, List.of(3))),
                loaded.groups(), "99 is no node, group 2 is empty, node 1 stays in the first group");
    }

    private static JsonElement withGroups(String groups) {
        return JsonParser.parseString("{\"version\":1,\"nodes\":[],\"wires\":[],\"groups\":" + groups + "}");
    }

    @Test
    void moreGroupsThanTheCapAreRefused() {
        for (int count : new int[]{NodeGroup.HARD_MAX, NodeGroup.HARD_MAX + 1}) {
            StringBuilder text = new StringBuilder("[");
            for (int i = 0; i < count; i++) {
                text.append(i == 0 ? "" : ",").append("{\"id\":" + i + ",\"nodes\":[]}");
            }
            boolean refused = CODEC.parse(JsonOps.INSTANCE, withGroups(text.append(']').toString())).isError();
            assertEquals(count > NodeGroup.HARD_MAX, refused, count + " groups");
        }
    }

    @Test
    void aColourOutsideTheSlotsIsRefused() {
        assertTrue(CODEC.parse(JsonOps.INSTANCE, withGroups("[{\"id\":1,\"colour\":256,\"nodes\":[]}]")).isError());
        assertTrue(CODEC.parse(JsonOps.INSTANCE, withGroups("[{\"id\":1,\"colour\":-1,\"nodes\":[]}]")).isError());
        assertTrue(CODEC.parse(JsonOps.INSTANCE, withGroups("[{\"id\":1,\"colour\":255,\"nodes\":[]}]")).isSuccess());
    }

    @Test
    void moreMembersThanNodesAreRefused() {
        for (int count : new int[]{LogicGraph.HARD_MAX_NODES, LogicGraph.HARD_MAX_NODES + 1}) {
            StringBuilder text = new StringBuilder("[{\"id\":1,\"nodes\":[");
            for (int i = 0; i < count; i++) {
                text.append(i == 0 ? "" : ",").append(i);
            }
            boolean refused = CODEC.parse(JsonOps.INSTANCE, withGroups(text.append("]}]").toString())).isError();
            assertEquals(count > LogicGraph.HARD_MAX_NODES, refused, count + " members");
        }
    }

    @Test
    void aRepeatedGroupIdKeepsTheFirstAndDropsTheLater() {
        LogicGraph<String> base = base();
        LogicGraph<String> grouped = new LogicGraph<>(base.nodes(), base.wires(),
                List.of(new NodeGroup(5, "First", 1, false, List.of(1)),
                        new NodeGroup(5, "Second", 2, true, List.of(2, 3)),
                        new NodeGroup(6, "Other", 0, false, List.of(3))));
        LogicGraph<String> loaded = CODEC
                .parse(JsonOps.INSTANCE, CODEC.encodeStart(JsonOps.INSTANCE, grouped).getOrThrow()).getOrThrow();
        assertEquals(
                List.of(new NodeGroup(5, "First", 1, false, List.of(1)),
                        new NodeGroup(6, "Other", 0, false, List.of(3))),
                loaded.groups(), "the later group 5 goes with its members; node 3 is free for group 6");
    }

    @Test
    void aLongTitleIsRefusedByTheCodecAndCutByTheRecord() {
        JsonElement json = JsonParser.parseString("{\"version\":1,\"nodes\":[],\"wires\":[],\"groups\":[{\"id\":1,"
                + "\"title\":\"" + "x".repeat(NodeGroup.MAX_TITLE + 1) + "\",\"nodes\":[]}]}");
        assertTrue(CODEC.parse(JsonOps.INSTANCE, json).isError());
        assertEquals(NodeGroup.MAX_TITLE, new NodeGroup(1, "x".repeat(40), 0, false, List.of(1)).title().length());
    }
}
