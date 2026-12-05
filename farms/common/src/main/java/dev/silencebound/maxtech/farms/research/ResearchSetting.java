package dev.silencebound.maxtech.farms.research;

import dev.silencebound.maxtech.lib.api.research.ResearchMode;

/**
 * How Farms' research gates things ({@code research.mode}, Farms PRD 6): {@link #TREE} is the whole grid, each cell
 * completed on its own; {@link #MILESTONES} keeps only the rows, so every cell of a row is free once the row's
 * milestone is complete; {@link #OFF} opens everything. Lib's engine knows off and on only, so the two gating settings
 * both run it at its standard mode and {@link FarmsGate} decides which entry a check reads. Immutable; any thread.
 */
public enum ResearchSetting {
    TREE, MILESTONES, OFF;

    /** The mode Lib's engine runs Farms' tree at. */
    public ResearchMode libMode() {
        return this == OFF ? ResearchMode.OFF : ResearchMode.STANDARD;
    }

    /** Whether a check reads the row's milestone instead of the cell. */
    public boolean rowsOnly() {
        return this == MILESTONES;
    }
}
