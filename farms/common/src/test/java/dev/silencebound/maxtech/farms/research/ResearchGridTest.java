package dev.silencebound.maxtech.farms.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.research.PointsOption;
import dev.silencebound.maxtech.lib.api.research.ResearchEntry;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Which entry goes in which place of the research screen's grid, which tabs show, and each cell's state. */
class ResearchGridTest {
    private static final ResearchTree TREE = ResearchTree.build(FarmsResearch.TREE, ResearchEntries.all());

    private static int index(ResearchTree tree, String path) {
        return tree.entry(MaxtechFarms.id(path)).orElseThrow().index();
    }

    @Test
    void cellsSitInTheirRowAndColumn() {
        List<ResearchGrid.Tab> tabs = ResearchGrid.tabs(TREE);
        assertEquals(List.of("mobs", "minerals", "crops", "animals"),
                List.of(tabs.get(0).name(), tabs.get(1).name(), tabs.get(2).name(), tabs.get(3).name()),
                "Mobs, Minerals, Crops and Animals have cells");
        ResearchGrid.Tab animals = tabs.get(3);
        assertEquals("products", animals.columnName(2));
        assertEquals(index(TREE, "animals/products_2"), animals.cell(1, 2));
        assertEquals(index(TREE, "animals/sampling_3"), animals.cell(2, 3));
        ResearchGrid.Tab mobs = tabs.get(0);
        assertEquals("mobs", mobs.name());
        for (int row = 0; row < ResearchGrid.ROWS; row++) {
            for (int column = 0; column < ResearchGrid.COLUMNS; column++) {
                String path = "mobs/" + ResearchEntries.COLUMNS.get(column) + "_" + (row + 1);
                assertEquals(index(TREE, path), mobs.cell(row, column), path);
            }
        }
        assertEquals(-1, mobs.milestone(0), "the first row is open from the start");
        assertEquals(index(TREE, "mobs/milestone_2"), mobs.milestone(1));
        assertEquals(index(TREE, "mobs/milestone_3"), mobs.milestone(2));
        assertEquals(-1, mobs.cell(3, 0), "outside the grid");
        assertEquals(-1, mobs.cell(0, 4), "outside the grid");
    }

    @Test
    void tabsWithoutCellsAreHiddenAndPackTabsFollowTheAreas() {
        Map<ResourceLocation, ResearchEntry> entries = new LinkedHashMap<>(ResearchEntries.all());
        // A tab whose only entry sits in no column (like the GameTest pack's) stays hidden.
        entries.put(MaxtechFarms.id("test/odd"), entry("test", "test", 1, List.of()));
        entries.put(MaxtechFarms.id("bees/speed_1"), entry("bees", "speed", 1, List.of()));
        entries.put(MaxtechFarms.id("farmyard/output_2"), entry("farmyard", "output", 2, List.of()));
        ResearchTree tree = ResearchTree.build(FarmsResearch.TREE, entries);
        List<String> names = new ArrayList<>();
        for (ResearchGrid.Tab tab : ResearchGrid.tabs(tree)) {
            names.add(tab.name());
        }
        assertEquals(List.of("mobs", "minerals", "crops", "animals", "bees", "farmyard"), names);
    }

    @Test
    void cellStateFromTheView() {
        ResearchGrid.Tab mobs = ResearchGrid.tabs(TREE).get(0);
        int speed2 = index(TREE, "mobs/speed_2");
        int output2 = index(TREE, "mobs/output_2");
        int milestone2 = index(TREE, "mobs/milestone_2");
        ResearchView rowClosed = view(Set.of(index(TREE, "mobs/speed_1")), Set.of(milestone2), false);
        assertEquals(ResearchGrid.CellState.DONE, state(mobs, 0, 0, rowClosed, ResearchSetting.TREE));
        assertEquals(ResearchGrid.CellState.LOCKED, state(mobs, 1, 0, rowClosed, ResearchSetting.TREE));
        assertFalse(ResearchGrid.rowOpen(mobs, 1, rowClosed, ResearchSetting.TREE));
        assertTrue(ResearchGrid.rowOpen(mobs, 0, rowClosed, ResearchSetting.TREE));

        ResearchView rowOpen = view(Set.of(milestone2), Set.of(speed2, output2), false);
        assertTrue(ResearchGrid.rowOpen(mobs, 1, rowOpen, ResearchSetting.TREE));
        assertEquals(ResearchGrid.CellState.AVAILABLE, state(mobs, 1, 0, rowOpen, ResearchSetting.TREE));
        assertEquals(ResearchGrid.CellState.BENCH, state(mobs, 1, 1, rowOpen, ResearchSetting.TREE));
        assertEquals(ResearchGrid.CellState.DONE, state(mobs, 1, 0, rowOpen, ResearchSetting.MILESTONES),
                "milestones only: a cell of an open row is free");
        assertEquals(ResearchGrid.CellState.LOCKED, state(mobs, 2, 0, rowOpen, ResearchSetting.MILESTONES),
                "milestones only: a closed row stays locked");
        assertEquals(ResearchGrid.CellState.DONE, state(mobs, 2, 0, rowOpen, ResearchSetting.OFF));
        assertEquals(ResearchGrid.CellState.DONE,
                state(mobs, 2, 0, view(Set.of(), Set.of(), true), ResearchSetting.TREE),
                "a view of research off opens everything");
    }

    @Test
    void benchAndPointsCellsAndExtraRequirements() {
        assertTrue(ResearchGrid.isBench(TREE.entry(MaxtechFarms.id("mobs/output_2")).orElseThrow()));
        assertFalse(ResearchGrid.isBench(TREE.entry(MaxtechFarms.id("mobs/speed_2")).orElseThrow()));
        assertEquals(0, ResearchGrid.pointsOption(TREE.entry(MaxtechFarms.id("mobs/speed_2")).orElseThrow()));
        assertEquals(-1, ResearchGrid.pointsOption(TREE.entry(MaxtechFarms.id("mobs/output_2")).orElseThrow()));
        ResearchGrid.Tab mobs = ResearchGrid.tabs(TREE).get(0);
        assertEquals(List.of(), ResearchGrid.extraRequirements(TREE, mobs, 1, 0), "only the cell above and the row");

        Map<ResourceLocation, ResearchEntry> entries = new LinkedHashMap<>(ResearchEntries.all());
        ResourceLocation extra = MaxtechFarms.id("mobs/containment_2");
        entries.put(MaxtechFarms.id("mobs/speed_3"), entry("mobs", "speed", 3,
                List.of(MaxtechFarms.id("mobs/speed_2"), MaxtechFarms.id("mobs/milestone_3"), extra)));
        ResearchTree tree = ResearchTree.build(FarmsResearch.TREE, entries);
        assertEquals(List.of(extra), ResearchGrid.extraRequirements(tree, ResearchGrid.tabs(tree).get(0), 2, 0));
    }

    private static ResearchGrid.CellState state(ResearchGrid.Tab tab, int row, int column, ResearchView view,
            ResearchSetting setting) {
        return ResearchGrid.state(TREE, tab, row, column, view, setting);
    }

    /** A view where {@code complete} are complete, {@code available} available and the rest locked. */
    private static ResearchView view(Set<Integer> complete, Set<Integer> available, boolean off) {
        List<ResearchView.Entry> entries = new ArrayList<>();
        for (ResearchTree.Entry entry : TREE.entries()) {
            ResearchView.State state = complete.contains(entry.index())
                    ? ResearchView.State.COMPLETE
                    : available.contains(entry.index()) ? ResearchView.State.AVAILABLE : ResearchView.State.LOCKED;
            entries.add(new ResearchView.Entry(entry.id(), state, List.of()));
        }
        return new ResearchView(0, FarmsResearch.TREE.id(), 0, 0, 0, 0, off, entries);
    }

    private static ResearchEntry entry(String tab, String branch, int tier, List<ResourceLocation> requires) {
        return new ResearchEntry(tab, branch, tier, tier, Optional.empty(), requires, List.of(new PointsOption(10)),
                List.of(), true);
    }
}
