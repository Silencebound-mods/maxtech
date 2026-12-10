package dev.silencebound.maxtech.farms.research;

import dev.silencebound.maxtech.lib.api.research.PointsOption;
import dev.silencebound.maxtech.lib.api.research.ResearchOption;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * The research screen's grid (Farms PRD 6, FM3 grid A) laid out from a loaded tree: one tab per area that has cells,
 * rows {@link FarmsResearch#FIRST_ROW} to {@link FarmsResearch#LAST_ROW}, the columns {@link ResearchEntries#columns},
 * and per row the milestone entry that opens it. An entry is a cell when its branch is a column and its tier a row; the
 * first such entry in tree order takes the place. Pure logic, so the screen and tests share it; any thread.
 */
public final class ResearchGrid {
    /** The areas in tab order; a tab shows only once it has a cell. */
    public static final List<String> AREAS = List.of(ResearchEntries.MOBS, ResearchEntries.MINERALS,
            ResearchEntries.CROPS, ResearchEntries.ANIMALS);
    /** Rows per tab. */
    public static final int ROWS = FarmsResearch.LAST_ROW - FarmsResearch.FIRST_ROW + 1;
    /** Columns per tab. */
    public static final int COLUMNS = ResearchEntries.COLUMNS.size();

    /** How a cell shows for a team. */
    public enum CellState {
        /** A requirement is missing, or its row is closed. */
        LOCKED,
        /** Can be bought with points now. */
        AVAILABLE,
        /** Complete; also every cell with research off and every cell of an open row with milestones only. */
        DONE,
        /** Can be run at the experiment bench now. */
        BENCH
    }

    private ResearchGrid() {
    }

    /** One area's grid: each place's entry index in the tree, or -1 for an empty place. */
    public static final class Tab {
        private final String name;
        private final int[] cells;
        private final int[] milestones;

        Tab(String name, int[] cells, int[] milestones) {
            this.name = name;
            this.cells = cells;
            this.milestones = milestones;
        }

        /** The tab's name, the entries' {@code tab}. */
        public String name() {
            return name;
        }

        /** The name of the column {@code column}: its branch, which the lang keys use. */
        public String columnName(int column) {
            return ResearchEntries.columns(name).get(column);
        }

        /** The tree index of the cell in {@code row} (0 for the first) and {@code column}, or -1. */
        public int cell(int row, int column) {
            return row < 0 || row >= ROWS || column < 0 || column >= COLUMNS ? -1 : cells[row * COLUMNS + column];
        }

        /**
         * The tree index of the milestone that opens {@code row} (0 for the first), or -1 for a row open from the
         * start.
         */
        public int milestone(int row) {
            return row < 0 || row >= ROWS ? -1 : milestones[row];
        }
    }

    /**
     * The tabs of {@code tree}: the {@link #AREAS} in order, then any other tab a data pack adds; only tabs with cells.
     */
    public static List<Tab> tabs(ResearchTree tree) {
        List<String> names = new ArrayList<>(AREAS);
        for (String tab : tree.tabs()) {
            if (!names.contains(tab)) {
                names.add(tab);
            }
        }
        List<Tab> tabs = new ArrayList<>();
        for (String name : names) {
            Tab tab = tab(tree, name);
            if (tab != null) {
                tabs.add(tab);
            }
        }
        return tabs;
    }

    private static @Nullable Tab tab(ResearchTree tree, String name) {
        int[] cells = new int[ROWS * COLUMNS];
        int[] milestones = new int[ROWS];
        Arrays.fill(cells, -1);
        Arrays.fill(milestones, -1);
        boolean any = false;
        List<String> columns = ResearchEntries.columns(name);
        List<ResearchTree.Entry> entries = tree.entries();
        for (int i = 0; i < entries.size(); i++) {
            ResearchTree.Entry entry = entries.get(i);
            if (!entry.entry().tab().equals(name)) {
                continue;
            }
            int row = entry.entry().tier() - FarmsResearch.FIRST_ROW;
            if (row < 0 || row >= ROWS) {
                continue;
            }
            if (entry.entry().branch().equals(ResearchEntries.MILESTONES)) {
                if (milestones[row] < 0 && milestone(entry) != null) {
                    milestones[row] = i;
                }
                continue;
            }
            int column = columns.indexOf(entry.entry().branch());
            if (column >= 0 && cells[row * COLUMNS + column] < 0) {
                cells[row * COLUMNS + column] = i;
                any = true;
            }
        }
        return any ? new Tab(name, cells, milestones) : null;
    }

    /** The milestone option of {@code entry}, or null. */
    public static @Nullable MilestoneOption milestone(ResearchTree.Entry entry) {
        for (ResearchOption option : entry.entry().anyOf()) {
            if (option instanceof MilestoneOption milestone) {
                return milestone;
            }
        }
        return null;
    }

    /** Whether {@code entry} is a bench cell: one of its options is an experiment. */
    public static boolean isBench(ResearchTree.Entry entry) {
        for (ResearchOption option : entry.entry().anyOf()) {
            if (option instanceof ExperimentOption) {
                return true;
            }
        }
        return false;
    }

    /** The index in {@code entry}'s options of its first points option, or -1. */
    public static int pointsOption(ResearchTree.Entry entry) {
        List<ResearchOption> options = entry.entry().anyOf();
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i) instanceof PointsOption) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Whether {@code row} of {@code tab} is open in {@code view}: no milestone, research off, or its milestone done.
     */
    public static boolean rowOpen(Tab tab, int row, ResearchView view, ResearchSetting setting) {
        if (view.off() || setting == ResearchSetting.OFF) {
            return true;
        }
        int milestone = tab.milestone(row);
        return milestone < 0 || stateOf(view, milestone) == ResearchView.State.COMPLETE;
    }

    /** The state of the cell in {@code row} and {@code column} of {@code tab}, for the team {@code view} shows. */
    public static CellState state(ResearchTree tree, Tab tab, int row, int column, ResearchView view,
            ResearchSetting setting) {
        int index = tab.cell(row, column);
        if (index < 0 || index >= tree.entries().size()) {
            return CellState.LOCKED;
        }
        if (view.off() || setting == ResearchSetting.OFF) {
            return CellState.DONE;
        }
        ResearchView.State state = stateOf(view, index);
        if (state == ResearchView.State.COMPLETE) {
            return CellState.DONE;
        }
        if (setting.rowsOnly()) {
            return rowOpen(tab, row, view, setting) ? CellState.DONE : CellState.LOCKED;
        }
        if (state == ResearchView.State.AVAILABLE) {
            return isBench(tree.entries().get(index)) ? CellState.BENCH : CellState.AVAILABLE;
        }
        return CellState.LOCKED;
    }

    /**
     * The requirements of the cell in {@code row} and {@code column} beyond the cell above it and its row's milestone
     * (a data pack's extra conditions), which the screen marks on the cell.
     */
    public static List<ResourceLocation> extraRequirements(ResearchTree tree, Tab tab, int row, int column) {
        int index = tab.cell(row, column);
        if (index < 0 || index >= tree.entries().size()) {
            return List.of();
        }
        ResourceLocation above = id(tree, tab.cell(row - 1, column));
        ResourceLocation milestone = id(tree, tab.milestone(row));
        List<ResourceLocation> extra = new ArrayList<>();
        for (ResourceLocation required : tree.entries().get(index).entry().requires()) {
            if (!required.equals(above) && !required.equals(milestone)) {
                extra.add(required);
            }
        }
        return extra;
    }

    private static @Nullable ResourceLocation id(ResearchTree tree, int index) {
        return index < 0 || index >= tree.entries().size() ? null : tree.entries().get(index).id();
    }

    private static ResearchView.State stateOf(ResearchView view, int index) {
        return index < view.entries().size() ? view.entries().get(index).state() : ResearchView.State.LOCKED;
    }
}
