package dev.silencebound.maxtech.farms.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.research.ResearchRecommendations.Kind;
import dev.silencebound.maxtech.farms.research.ResearchRecommendations.Recommendation;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchView;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The simple view's order: affordable points cells, then bench cells, then the rest; three at most. */
class ResearchRecommendationsTest {
    private static final ResearchTree TREE = ResearchTree.build(FarmsResearch.TREE, ResearchEntries.all());
    private static final ResearchGrid.Tab MOBS = ResearchGrid.tabs(TREE).get(0);

    private static int index(String path) {
        return TREE.entry(MaxtechFarms.id(path)).orElseThrow().index();
    }

    /** Row 2 is open: its speed (200) and sampling (150) points cells and its output and containment bench cells. */
    private static Set<Integer> rowTwo() {
        return Set.of(index("mobs/speed_2"), index("mobs/output_2"), index("mobs/containment_2"),
                index("mobs/sampling_2"));
    }

    private static List<String> paths(List<Recommendation> recs) {
        List<String> paths = new ArrayList<>();
        for (Recommendation rec : recs) {
            paths.add(TREE.entries().get(rec.index()).id().getPath());
        }
        return paths;
    }

    @Test
    void affordablePointsCellsComeFirstCheapestFirst() {
        List<Recommendation> recs = recommend(view(1000, rowTwo(), Set.of()));
        assertEquals(List.of("mobs/sampling_2", "mobs/speed_2", "mobs/output_2"), paths(recs));
        assertEquals(Kind.BUY, recs.get(0).kind());
        assertEquals(150, recs.get(0).cost());
        assertEquals(Kind.BENCH, recs.get(2).kind());
    }

    @Test
    void benchCellsFollowAndTieByGridPosition() {
        // 160 points: only sampling (150) is affordable; speed (200) is not, so it comes after both bench cells.
        List<Recommendation> recs = recommend(view(160, rowTwo(), Set.of()));
        assertEquals(List.of("mobs/sampling_2", "mobs/output_2", "mobs/containment_2"), paths(recs));
        assertEquals(3, recs.size(), "at most three");
    }

    @Test
    void unaffordableCellsComeLastCheapestFirst() {
        Set<Integer> onlyPoints = Set.of(index("mobs/speed_2"), index("mobs/sampling_2"));
        assertEquals(List.of("mobs/sampling_2", "mobs/speed_2"), paths(recommend(view(0, onlyPoints, Set.of()))));
        Set<Integer> mixed = rowTwo();
        assertEquals(List.of("mobs/output_2", "mobs/containment_2", "mobs/sampling_2"),
                paths(recommend(view(0, mixed, Set.of()))), "bench cells before unaffordable points cells");
    }

    @Test
    void lockedAndDoneCellsAreLeftOut() {
        Set<Integer> done = Set.of(index("mobs/speed_2"), index("mobs/output_2"));
        List<Recommendation> recs = recommend(view(1000, rowTwo(), done));
        assertEquals(List.of("mobs/sampling_2", "mobs/containment_2"), paths(recs));
        assertTrue(recommend(view(1000, Set.of(), Set.of())).isEmpty(), "nothing available: nothing recommended");
    }

    @Test
    void milestonesOnlyAndOffRecommendNothing() {
        ResearchView view = view(1000, rowTwo(), Set.of());
        assertTrue(ResearchRecommendations.recommend(TREE, List.of(MOBS), view, ResearchSetting.MILESTONES).isEmpty());
        assertTrue(ResearchRecommendations.recommend(TREE, List.of(MOBS), view, ResearchSetting.OFF).isEmpty());
    }

    private static List<Recommendation> recommend(ResearchView view) {
        return ResearchRecommendations.recommend(TREE, List.of(MOBS), view, ResearchSetting.TREE);
    }

    /** A view with {@code points}, {@code available} and {@code complete} entries; the points cells carry costs. */
    private static ResearchView view(long points, Set<Integer> available, Set<Integer> complete) {
        List<ResearchView.Entry> entries = new ArrayList<>();
        for (ResearchTree.Entry entry : TREE.entries()) {
            ResearchView.State state = complete.contains(entry.index())
                    ? ResearchView.State.COMPLETE
                    : available.contains(entry.index()) ? ResearchView.State.AVAILABLE : ResearchView.State.LOCKED;
            int option = ResearchGrid.pointsOption(entry);
            List<ResearchView.Option> options = option < 0
                    ? List.of()
                    : List.of(new ResearchView.Option(true, 0, cost(entry.id().getPath())));
            entries.add(new ResearchView.Entry(entry.id(), state, options));
        }
        return new ResearchView(0, FarmsResearch.TREE.id(), points, 0, 0, 0, false, entries);
    }

    private static long cost(String path) {
        return switch (path) {
            case "mobs/speed_2" -> 200;
            case "mobs/sampling_2" -> 150;
            case "mobs/speed_3" -> 1000;
            default -> 750;
        };
    }
}
