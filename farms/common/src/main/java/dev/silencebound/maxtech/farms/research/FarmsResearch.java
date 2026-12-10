package dev.silencebound.maxtech.farms.research;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchTrees;
import dev.silencebound.maxtech.lib.api.research.TreeSpec;

/**
 * Farms' research tree on Lib's engine (Farms PRD 6, ADR 0021): the datapack registry {@code maxtech_farms:research},
 * progress per team, the option types {@code experiment} and {@code milestone} besides Lib's {@code points}, and the
 * config's mode and cost multiplier. Running vats earn points and count their tab's cycles (gel vats Mobs, mineral vats
 * Minerals, soil rack plots Crops), declared counters ({@link CultureCredit}, {@link TabCounters}); no skip tokens come
 * from points (Lib's default of none per token). The setting is kept here and read again only when the config changes,
 * so a gate check on a vat's pass reads one field.
 */
public final class FarmsResearch {
    /** The first row of every tab, open from the start; also the lowest tier an entry may have. */
    public static final int FIRST_ROW = 1;
    /** The last row of every tab; also the highest tier an entry may have. */
    public static final int LAST_ROW = 3;

    /** Farms' tree; registered by {@link #init}. */
    public static final TreeSpec TREE = TreeSpec.builder(MaxtechFarms.id("research")).option(ExperimentOption.TYPE)
            .option(MilestoneOption.TYPE).counter(TabCounters.MOBS.cyclesCounter())
            .counter(TabCounters.MINERALS.cyclesCounter()).counter(TabCounters.CROPS.cyclesCounter())
            .counter(TabCounters.ANIMALS.cyclesCounter()).mode(() -> setting().libMode())
            .scale(FarmsServerConfig::researchCostMultiplier).tiers(FIRST_ROW, LAST_ROW).build();

    private static volatile ResearchSetting setting = ResearchSetting.TREE;

    private FarmsResearch() {
    }

    /** Registers the tree and follows the config; once, during mod construction, after the config is registered. */
    public static void init() {
        ResearchTrees.register(TREE);
        Research.addListener(TREE, TabCounters::completed);
        setting = FarmsServerConfig.researchMode();
        FarmsServerConfig.onChange(FarmsResearch::configChanged);
    }

    /** The config's {@code research.mode} as last loaded. Any thread. */
    public static ResearchSetting setting() {
        return setting;
    }

    /**
     * The config was loaded or edited: the setting is read again and Lib is told, which wakes every waiting vat when
     * research is now off and sends players new unlock snapshots. Labs are woken by the config's other listener, so a
     * change between tree and milestones reaches waiting vats too. Any thread.
     */
    private static void configChanged() {
        setting = FarmsServerConfig.researchMode();
        ResearchTrees.modeChanged(TREE);
    }
}
