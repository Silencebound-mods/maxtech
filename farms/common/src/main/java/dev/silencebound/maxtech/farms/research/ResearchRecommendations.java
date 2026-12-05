package dev.silencebound.maxtech.farms.research;

import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The research screen's simple mode (FM3 item 5): up to {@link #MAX} cells to do next, available ones only and the
 * cheapest first. Points cells the team can afford come first (cheapest first), then bench cells, then the points cells
 * it can't afford yet (cheapest first); ties go by tab, then row, then column. Locked and done cells never show, so a
 * pack on milestones only (every cell of an open row is done) or with research off has nothing to recommend. Pure
 * logic; any thread.
 */
public final class ResearchRecommendations {
    /** The most cells the simple view lists. */
    public static final int MAX = 3;

    private ResearchRecommendations() {
    }

    /** What the button of a recommended cell does. */
    public enum Kind {
        /** Buy it with points. */
        BUY,
        /** Open it in the Experiment tab. */
        BENCH
    }

    /**
     * One recommended cell: its place in the tab list ({@code tab}, {@code row}, {@code column}), its tree index, what
     * to do and its points cost (-1 for a bench cell).
     */
    public record Recommendation(int tab, int row, int column, int index, Kind kind, long cost) {
    }

    /** The recommended cells of {@code tabs} for the team {@code view} shows, best first, at most {@link #MAX}. */
    public static List<Recommendation> recommend(ResearchTree tree, List<ResearchGrid.Tab> tabs, ResearchView view,
            ResearchSetting setting) {
        List<Recommendation> found = new ArrayList<>();
        for (int t = 0; t < tabs.size(); t++) {
            ResearchGrid.Tab tab = tabs.get(t);
            for (int row = 0; row < ResearchGrid.ROWS; row++) {
                for (int column = 0; column < ResearchGrid.COLUMNS; column++) {
                    ResearchGrid.CellState state = ResearchGrid.state(tree, tab, row, column, view, setting);
                    int index = tab.cell(row, column);
                    if (state == ResearchGrid.CellState.BENCH) {
                        found.add(new Recommendation(t, row, column, index, Kind.BENCH, -1));
                    } else if (state == ResearchGrid.CellState.AVAILABLE) {
                        long cost = cost(view, tree.entries().get(index), index);
                        if (cost >= 0) {
                            found.add(new Recommendation(t, row, column, index, Kind.BUY, cost));
                        }
                    }
                }
            }
        }
        // The sort is stable and found is in tab, row, column order, so equal keys keep the grid order.
        found.sort(Comparator.<Recommendation>comparingInt(r -> group(r, view)).thenComparingLong(r -> r.cost()));
        return found.size() > MAX ? List.copyOf(found.subList(0, MAX)) : List.copyOf(found);
    }

    private static int group(Recommendation recommendation, ResearchView view) {
        if (recommendation.kind() == Kind.BENCH) {
            return 1;
        }
        return view.points() >= recommendation.cost() ? 0 : 2;
    }

    /** The cell's points cost as Lib scales it, from the view; -1 without a points option or an entry in the view. */
    public static long cost(ResearchView view, ResearchTree.Entry entry, int index) {
        int option = ResearchGrid.pointsOption(entry);
        if (option < 0 || index >= view.entries().size()) {
            return -1;
        }
        List<ResearchView.Option> options = view.entries().get(index).options();
        return option < options.size() ? options.get(option).target() : -1;
    }
}
