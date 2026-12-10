package dev.silencebound.maxtech.farms.research;

import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchOption;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * What running counts for one tab of Farms' tree (Farms PRD 6, rows open by milestones): the tab's successful cycles, a
 * declared Lib counter {@code <tab>/cycles}, and the different kinds it cultured, the seen set {@code <tab>/cultured}.
 * A tab's {@link MilestoneOption} reads both, so Lib does not complete it by itself: {@link #check} completes each
 * available milestone entry of the tab whose targets both are reached, after a count and after any completion in the
 * tab (a granted row can make the next one reachable). The Mobs, Minerals, Crops and Animals tabs count. Server thread
 * only.
 */
public final class TabCounters {
    /** The Mobs tab, counted by gel vats. */
    public static final TabCounters MOBS = new TabCounters(ResearchEntries.MOBS);
    /** The Minerals tab, counted by mineral vats; a crystal seed counts as a mineral of its own. */
    public static final TabCounters MINERALS = new TabCounters(ResearchEntries.MINERALS);
    /** The Crops tab, counted by soil rack plots; each crop and each sapling counts as a plant of its own. */
    public static final TabCounters CROPS = new TabCounters(ResearchEntries.CROPS);

    /** The Animals tab, counted by stalls; each animal type counts as an animal of its own. */
    public static final TabCounters ANIMALS = new TabCounters(ResearchEntries.ANIMALS);

    private final String tab;
    private final String cycles;
    private final String cultured;
    private @Nullable ResearchTree resolvedFor;
    private ResearchTree.Entry[] milestones = new ResearchTree.Entry[0];
    private MilestoneOption[] options = new MilestoneOption[0];

    private TabCounters(String tab) {
        this.tab = tab;
        this.cycles = tab + "/cycles";
        this.cultured = tab + "/cultured";
    }

    /** The tab these counters belong to. */
    public String tab() {
        return tab;
    }

    /** The name of the tab's cycle counter; declared on {@link FarmsResearch#TREE}, so Lib keeps and saves it. */
    public String cyclesCounter() {
        return cycles;
    }

    /** The name of the seen set of the kinds the tab cultured. */
    public String culturedSet() {
        return cultured;
    }

    /**
     * Counts one successful cycle of kind {@code kind} for {@code team} and completes the milestones it reaches;
     * whether {@code kind} was new to the team (its first culture). Research must be on (callers check, so nothing is
     * seen while it is off).
     */
    public boolean cultured(ResearchState team, ResourceLocation kind) {
        boolean first = Research.see(team, cultured, kind);
        Research.count(team, cycles, 1);
        check(team);
        return first;
    }

    /**
     * Completes, through Lib, every milestone entry of the tab that is available to {@code team}, not complete and
     * whose targets the team's counts reach; in row order, so a count can open more than one row. Nothing while
     * research is off.
     */
    public void check(ResearchState team) {
        if (!team.tree().active()) {
            return;
        }
        resolve(team.data().index());
        ResearchTree.Entry[] entries = milestones;
        MilestoneOption[] reading = options;
        long done = team.counter(cycles);
        int kinds = -1;
        for (int i = 0; i < entries.length; i++) {
            ResearchTree.Entry entry = entries[i];
            if (Research.isComplete(team, entry) || !Research.isAvailable(team, entry)) {
                continue;
            }
            if (kinds < 0) {
                kinds = team.seen(cultured).size();
            }
            if (reading[i].met(done, kinds, team.tree().scale())) {
                Research.complete(team, entry.id(), reading[i]);
            }
        }
    }

    /** The tab's milestone entries of {@code index}, found once per loaded tree. */
    // The index is compared by identity: a reload builds a new one.
    @SuppressWarnings("ReferenceEquality")
    private void resolve(ResearchTree index) {
        if (resolvedFor == index) {
            return;
        }
        List<Row> found = new ArrayList<>();
        for (ResearchTree.Entry entry : index.entries()) {
            if (!entry.entry().tab().equals(tab)) {
                continue;
            }
            for (ResearchOption option : entry.entry().anyOf()) {
                if (option instanceof MilestoneOption milestone) {
                    found.add(new Row(entry, milestone));
                    break;
                }
            }
        }
        // Lower rows first, so one check opens a row and then the row after it.
        found.sort(Comparator.comparingInt(row -> row.entry().entry().tier()));
        ResearchTree.Entry[] entries = new ResearchTree.Entry[found.size()];
        MilestoneOption[] reading = new MilestoneOption[found.size()];
        for (int i = 0; i < entries.length; i++) {
            entries[i] = found.get(i).entry();
            reading[i] = found.get(i).option();
        }
        milestones = entries;
        options = reading;
        resolvedFor = index;
    }

    private record Row(ResearchTree.Entry entry, MilestoneOption option) {
    }

    /** Checks the milestones of the tab of {@code entry}, which {@code team} just completed. */
    static void completed(ResearchState team, ResearchTree.Entry entry) {
        String tab = entry.entry().tab();
        if (tab.equals(MOBS.tab)) {
            MOBS.check(team);
        } else if (tab.equals(MINERALS.tab)) {
            MINERALS.check(team);
        } else if (tab.equals(CROPS.tab)) {
            CROPS.check(team);
        } else if (tab.equals(ANIMALS.tab)) {
            ANIMALS.check(team);
        }
    }
}
