package dev.silencebound.maxtech.storage.logic.nodes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.lib.api.logic.LogicPort;
import dev.silencebound.maxtech.lib.logic.NodeType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Storage's behaviours set outputs by index ({@code NodeContext.setNumber(int, long)}), the output's place in its
 * type's list. Moving an output in a declaration would make them write the wrong one, so the order is pinned here.
 */
class StorageNodesOutputOrderTest {
    @Test
    void outputsKeepTheOrderTheBehavioursIndex() {
        Map<NodeType, String> expected = new LinkedHashMap<>();
        expected.put(StorageNodes.COUNT_CROSSES, "crossed past count");
        expected.put(StorageNodes.SENSOR_CROSSES, "crossed past value");
        expected.put(StorageNodes.LINK_OVERLOADED, "overloaded over load");
        expected.put(StorageNodes.POWER_CHANGES, "changed powered");
        expected.put(StorageNodes.JOB_FINISHED, "finished");
        expected.put(StorageNodes.LABEL_DEVICES, "added removed devices");
        expected.put(StorageNodes.STORAGE_FULL, "filled any_full full_cells");
        expected.put(StorageNodes.ITEM_COUNT, "count");
        expected.put(StorageNodes.SENSOR_VALUE, "value");
        expected.put(StorageNodes.DEVICE_STATE, "on");
        expected.put(StorageNodes.FLUID_AMOUNT, "amount_mb");
        expected.put(StorageNodes.ENERGY, "stored capacity percent");
        expected.put(StorageNodes.FREE_SPACE, "free_bytes total_bytes percent");
        expected.put(StorageNodes.CRAFT_STATUS, "running waiting free_cpus auto_cpus");
        expected.put(StorageNodes.COUNT_BY_TAG, "count");
        expected.put(StorageNodes.ITEM_MOVES, "moved amount");
        expected.put(StorageNodes.CRAFT_FAILED, "failed missing missing_item");
        expected.put(StorageNodes.PLAYER_USES_TERMINAL, "opened");
        expected.put(StorageNodes.TASK_STATE, "done progress");
        expected.put(StorageNodes.STOCK_STATUS, "keep restart batch count below crafting on");
        expected.put(StorageNodes.STOCK_SHORT, "went_short recovered short");
        expected.put(StorageNodes.POOL_STATUS, "members idle busy any_idle");
        expected.put(StorageNodes.POOL_MEMBER_IDLE, "turned_idle count");
        expected.put(StorageNodes.SHED_LEVEL, "level shedding");
        expected.put(StorageNodes.SHEDDING_CHANGES, "changed level");
        for (Map.Entry<NodeType, String> entry : expected.entrySet()) {
            List<String> names = new ArrayList<>();
            for (LogicPort port : entry.getKey().api().orElseThrow().outputs()) {
                names.add(port.name());
            }
            assertEquals(entry.getValue(), String.join(" ", names), entry.getKey().id());
        }
    }
}
