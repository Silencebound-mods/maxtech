package dev.silencebound.maxtech.farms.breeding;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.research.ResearchEntries;
import dev.silencebound.maxtech.farms.research.ResearchSetting;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.lib.api.research.Gate;
import dev.silencebound.maxtech.lib.api.research.ResearchTrees;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import net.minecraft.server.level.ServerLevel;

/**
 * The generation cap of an offspring by lab tier (owner 2026-12-11, open choice 5a): the highest open row of the kind's
 * research tab for the bridge owner's team, row I {@code breeding.generationCapTier1}, II {@code ...Tier2}, III
 * {@code ...Tier3}. A row is open when its milestone entry is complete, when no entry opens it, or with research off
 * (then row III). An unowned bridge has only row I while research is on. Server thread only.
 */
public final class BreedingCap {
    private static final String[] TABS = {ResearchEntries.MOBS, ResearchEntries.MINERALS, ResearchEntries.CROPS,
            ResearchEntries.ANIMALS};

    private BreedingCap() {
    }

    /** The cap for a specimen of {@code kind} bred by a bridge {@code owner} owns. */
    public static int of(ServerLevel level, OwnerRecord owner, SpecimenKind kind) {
        if (FarmsResearch.setting() == ResearchSetting.OFF) {
            return FarmsServerConfig.breedingGenerationCap(FarmsResearch.LAST_ROW);
        }
        Gate[] rows = Rows.GATES[tabIndex(kind)];
        for (int row = FarmsResearch.LAST_ROW; row > FarmsResearch.FIRST_ROW; row--) {
            if (rows[row - FarmsResearch.FIRST_ROW - 1].test(level, owner)) {
                return FarmsServerConfig.breedingGenerationCap(row);
            }
        }
        return FarmsServerConfig.breedingGenerationCap(FarmsResearch.FIRST_ROW);
    }

    /** The index in {@link #TABS} of the tab whose rows cap {@code kind}. */
    private static int tabIndex(SpecimenKind kind) {
        return switch (kind) {
            case MOB -> 0;
            case MINERAL -> 1;
            case CROP, SAPLING -> 2;
            case ANIMAL -> 3;
        };
    }

    /** The milestone gates of rows II and III per tab of {@link #TABS}, got once on first use. */
    private static final class Rows {
        static final Gate[][] GATES = build();

        private static Gate[][] build() {
            Gate[][] gates = new Gate[TABS.length][FarmsResearch.LAST_ROW - FarmsResearch.FIRST_ROW];
            for (int tab = 0; tab < TABS.length; tab++) {
                for (int i = 0; i < gates[tab].length; i++) {
                    gates[tab][i] = ResearchTrees.gate(FarmsResearch.TREE,
                            FarmsGate.milestone(TABS[tab], FarmsResearch.FIRST_ROW + 1 + i));
                }
            }
            return gates;
        }
    }
}
