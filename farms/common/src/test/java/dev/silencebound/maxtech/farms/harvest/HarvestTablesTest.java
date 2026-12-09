package dev.silencebound.maxtech.farms.harvest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The harvest tables' format: drops with counts and chances, the greater file id winning, bad files left out. */
class HarvestTablesTest {
    private static final ResourceLocation CANE = ResourceLocation.parse("minecraft:sugar_cane");

    @Test
    void readsATable() {
        HarvestTable table = HarvestTables.parse(JsonParser.parseString("{\"plant\": \"minecraft:sugar_cane\","
                + " \"drops\": [{\"item\": \"minecraft:sugar_cane\", \"min\": 2, \"max\": 3},"
                + " {\"item\": \"minecraft:sugar\", \"chance\": 0.25}]}")).getOrThrow();
        assertEquals(CANE, table.plant());
        assertEquals(new HarvestDrop(CANE, 2, 3, SuccessCurve.CERTAIN), table.drops().get(0));
        assertEquals(new HarvestDrop(ResourceLocation.parse("minecraft:sugar"), 1, 1, SuccessCurve.CERTAIN / 4),
                table.drops().get(1));
    }

    @Test
    void refusesBadTables() {
        assertTrue(HarvestTables.parse(JsonParser.parseString("{\"plant\": \"minecraft:sugar_cane\", \"drops\": []}"))
                .error().isPresent(), "no drops");
        assertTrue(HarvestTables
                .parse(JsonParser.parseString("{\"plant\": \"minecraft:sugar_cane\","
                        + " \"drops\": [{\"item\": \"minecraft:sugar_cane\", \"min\": 3, \"max\": 2}]}"))
                .error().isPresent(), "max below min");
    }

    @Test
    void greaterIdWinsAndBadFilesAreSkipped() {
        Map<ResourceLocation, JsonElement> files = Map.of(ResourceLocation.parse("a:cane"), cane(1),
                ResourceLocation.parse("b:cane"), cane(5), ResourceLocation.parse("c:broken"),
                JsonParser.parseString("{\"plant\": 3}"));
        Map<ResourceLocation, HarvestTable> tables = HarvestTables.parseAll(files);
        assertEquals(1, tables.size());
        assertEquals(5, java.util.Objects.requireNonNull(tables.get(CANE)).drops().get(0).min());
    }

    private static JsonElement cane(int count) {
        return JsonParser.parseString("{\"plant\": \"minecraft:sugar_cane\", \"drops\": [{\"item\":"
                + " \"minecraft:sugar_cane\", \"min\": " + count + ", \"max\": " + count + "}]}");
    }
}
