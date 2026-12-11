package dev.silencebound.maxtech.farms.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.research.PointsOption;
import dev.silencebound.maxtech.lib.api.research.ResearchEntry;
import dev.silencebound.maxtech.lib.api.research.ResearchMode;
import dev.silencebound.maxtech.lib.api.research.ResearchOption;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The shipped tree's shape (Farms PRD 6) and the mapping of Farms' research setting onto Lib's modes. */
class ResearchEntriesTest {
    private static final Map<ResourceLocation, ResearchEntry> ENTRIES = ResearchEntries.all();

    private static ResearchEntry entry(String path) {
        return java.util.Objects.requireNonNull(ENTRIES.get(MaxtechFarms.id(path)), path);
    }

    @Test
    void settingMapsOntoLibModes() {
        assertEquals(ResearchMode.OFF, ResearchSetting.OFF.libMode());
        assertEquals(ResearchMode.STANDARD, ResearchSetting.TREE.libMode());
        assertEquals(ResearchMode.STANDARD, ResearchSetting.MILESTONES.libMode(), "Lib gates; Farms picks the entry");
        assertTrue(ResearchSetting.MILESTONES.rowsOnly());
        assertFalse(ResearchSetting.TREE.rowsOnly());
        assertFalse(ResearchSetting.OFF.rowsOnly());
    }

    @Test
    void gridIsCompleteAndEachCellNeedsTheCellAbove() {
        // Per tab (Mobs, Minerals, Crops, Animals) four columns by three rows, and the milestones of rows II and III.
        List<String> tabs = List.of(ResearchEntries.MOBS, ResearchEntries.MINERALS, ResearchEntries.CROPS,
                ResearchEntries.ANIMALS);
        assertEquals(tabs.size() * (4 * 3 + 2), ENTRIES.size());
        for (String tab : tabs) {
            for (String column : ResearchEntries.columns(tab)) {
                for (int row = FarmsResearch.FIRST_ROW; row <= FarmsResearch.LAST_ROW; row++) {
                    ResourceLocation id = MaxtechFarms.id(tab + "/" + column + "_" + row);
                    ResearchEntry cell = entry(tab + "/" + column + "_" + row);
                    assertEquals(tab, cell.tab());
                    assertEquals(column, cell.branch());
                    assertEquals(row, cell.tier());
                    if (row == FarmsResearch.FIRST_ROW) {
                        assertEquals(List.of(), cell.requires(), id + " is open from the start");
                        assertEquals(List.of(), cell.anyOf(), id + " is open from the start");
                        assertEquals(List.of(), cell.unlocks(), id + " gates nothing");
                    } else {
                        assertEquals(
                                List.of(MaxtechFarms.id(tab + "/" + column + "_" + (row - 1)),
                                        MaxtechFarms.id(tab + "/milestone_" + row)),
                                cell.requires(), id + " requirements");
                        assertEquals(1, cell.anyOf().size(), id + " has one option");
                    }
                }
            }
            assertEquals(List.of(), entry(tab + "/milestone_2").requires());
            assertEquals(List.of(MaxtechFarms.id(tab + "/milestone_2")), entry(tab + "/milestone_3").requires());
        }
    }

    @Test
    void everyUnlockHasAGate() {
        for (Map.Entry<ResourceLocation, ResearchEntry> entry : ENTRIES.entrySet()) {
            for (ResourceLocation unlock : entry.getValue().unlocks()) {
                assertTrue(FarmsGates.ofUnlock(unlock) != null, entry.getKey() + " grants " + unlock);
            }
        }
    }

    @Test
    void benchCellsAreExperimentsAndTheOthersPoints() {
        Set<String> bench = Set.of("output", "containment");
        Set<String> animalPoints = Set.of("speed", "products", "sampling");
        for (Map.Entry<ResourceLocation, ResearchEntry> entry : ENTRIES.entrySet()) {
            ResearchEntry cell = entry.getValue();
            if (cell.anyOf().isEmpty()) {
                continue;
            }
            ResearchOption option = cell.anyOf().get(0);
            if (cell.branch().equals(ResearchEntries.MILESTONES)) {
                assertTrue(option instanceof MilestoneOption, entry.getKey() + " is a milestone");
            } else if (cell.tab().equals(ResearchEntries.ANIMALS) && animalPoints.contains(cell.branch())) {
                assertTrue(option instanceof PointsOption, entry.getKey() + " is bought with points");
            } else if (bench.contains(cell.branch())) {
                assertTrue(option instanceof ExperimentOption, entry.getKey() + " is a bench cell");
            } else {
                assertTrue(option instanceof PointsOption, entry.getKey() + " is bought with points");
            }
        }
    }

    private static final Set<String> SHARED = Set.of("gene_bridge", "catalyst_2", "catalyst_3", "climate_card");

    @Test
    void everyUnlockSitsInOneCell() {
        Set<ResourceLocation> seen = new HashSet<>();
        for (ResearchEntry entry : ENTRIES.values()) {
            for (ResourceLocation unlock : entry.unlocks()) {
                // The FM7 unlocks are shared by the four tabs: any tab's cell opens them (owner 2026-12-11).
                assertTrue(seen.add(unlock) || SHARED.contains(unlock.getPath()), unlock + " is granted once");
            }
        }
        for (String tab : List.of("mobs", "minerals", "crops", "animals")) {
            String climate = tab.equals("animals") ? "sampling_2" : "containment_2";
            assertTrue(entry(tab + "/sampling_2").unlocks().contains(MaxtechFarms.id("gene_bridge")), tab + " bridge");
            assertTrue(entry(tab + "/output_2").unlocks().contains(MaxtechFarms.id("catalyst_2")),
                    tab + " catalyst II");
            assertTrue(entry(tab + "/output_3").unlocks().contains(MaxtechFarms.id("catalyst_3")),
                    tab + " catalyst III");
            assertTrue(entry(tab + "/" + climate).unlocks().contains(MaxtechFarms.id("climate_card")),
                    tab + " climate");
        }
        for (String unlock : List.of("class_3", "class_4", "class_5", "batch_1", "batch_2", "batch_3", "batch_4",
                "speed_3", "speed_4", "speed_5", "player_kill", "crop_speed_3", "crop_speed_5", "crop_batch_1",
                "crop_batch_4", "crop_rate_boost", "crop_rate_auto", "crop_enriched", "crop_advanced",
                "plant_scan_speed_1", "plant_scan_speed_3", "animal_speed_3", "animal_speed_5", "animal_batch_1",
                "animal_batch_4", "animal_rate_boost", "animal_rate_auto", "animal_enriched", "animal_advanced",
                "animal_card_bucket", "animal_card_bowl", "animal_card_bottle", "animal_card_brush",
                "animal_scan_speed_1", "animal_scan_speed_3")) {
            assertTrue(seen.contains(MaxtechFarms.id(unlock)), unlock + " is granted by a cell");
        }
    }

    @Test
    void animalToolCardsAreTieredAndShearsStayFree() {
        assertEquals(List.of(MaxtechFarms.id("animal_card_bucket"), MaxtechFarms.id("animal_card_bowl")),
                entry("animals/products_2").unlocks());
        assertEquals(List.of(MaxtechFarms.id("animal_card_bottle"), MaxtechFarms.id("animal_card_brush")),
                entry("animals/products_3").unlocks());
        assertTrue(!ResearchEntries.all().values().stream()
                .anyMatch(e -> e.unlocks().contains(MaxtechFarms.id("animal_card_shears"))), "shears are open");
        assertEquals(List.of("speed", "output", "products", "sampling"), ResearchEntries.columns("animals"));
    }

    @Test
    void entriesRoundTripThroughJson() {
        for (Map.Entry<ResourceLocation, ResearchEntry> entry : ENTRIES.entrySet()) {
            JsonElement json = FarmsResearch.TREE.entryCodec().encodeStart(JsonOps.INSTANCE, entry.getValue())
                    .getOrThrow();
            assertEquals(entry.getValue(), FarmsResearch.TREE.entryCodec().parse(JsonOps.INSTANCE, json).getOrThrow(),
                    entry.getKey().toString());
        }
    }
}
