package dev.silencebound.maxtech.farms.research;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.research.PointsOption;
import dev.silencebound.maxtech.lib.api.research.ResearchEntry;
import dev.silencebound.maxtech.lib.api.research.ResearchOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/**
 * The shipped tree, which datagen writes as datapack registry entries (Farms PRD 6): a grid per tab whose columns are
 * the branches {@link #COLUMNS} and whose rows are the tiers {@link FarmsResearch#FIRST_ROW} to
 * {@link FarmsResearch#LAST_ROW}. A cell is {@code maxtech_farms:<tab>/<column>_<row>} and requires the cell above it
 * and its row's milestone, {@code maxtech_farms:<tab>/milestone_<row>} in the branch {@link #MILESTONES}; a milestone
 * requires the one before it. The first row has no options, so it is complete from the start. The Mobs, Minerals, Crops
 * and Animals tabs have entries.
 * <p>
 * Which unlock sits in which cell, and every cost (bench cells: inputs, time, MU, medium and the specimen), is a first
 * proposal (FM3 page, 2026-12-05; the Minerals tab from FM4 mockup 7A and owner 2026-12-07; the Crops tab mirrors
 * Minerals, owner 2026-12-09); the numbers are data, scaled by {@code research.costMultiplier}. Entry ids and unlock
 * ids are saved and must stay stable.
 */
public final class ResearchEntries {
    /** The Mobs tab. */
    public static final String MOBS = "mobs";
    /** The Minerals tab (FM4 item 10). */
    public static final String MINERALS = "minerals";
    /** The Crops tab (FM5 item 4). */
    public static final String CROPS = "crops";
    /** The Animals tab (FM6 item 4). */
    public static final String ANIMALS = "animals";
    /** The grid's columns; every tab has them but Animals. */
    public static final List<String> COLUMNS = List.of("speed", "output", "containment", "sampling");
    /** The Animals tab's columns: Products takes the place of Containment (FM6, owner 2026-12-10). */
    public static final List<String> ANIMAL_COLUMNS = List.of("speed", "output", "products", "sampling");
    /** The branch of the entries that open rows. */
    public static final String MILESTONES = "milestone";

    private ResearchEntries() {
    }

    /** The columns of {@code tab}, in grid order. */
    public static List<String> columns(String tab) {
        return tab.equals(ANIMALS) ? ANIMAL_COLUMNS : COLUMNS;
    }

    /** Every shipped entry by id, in grid order. */
    public static Map<ResourceLocation, ResearchEntry> all() {
        Map<ResourceLocation, ResearchEntry> entries = new LinkedHashMap<>();
        milestone(entries, MOBS, 2, new MilestoneOption(200, 4));
        milestone(entries, MOBS, 3, new MilestoneOption(2000, 12));

        cell(entries, MOBS, "speed", 1, "vat_speed_upgrade_1", null);
        cell(entries, MOBS, "speed", 2, "vat_speed_upgrade_3", new PointsOption(200), "speed_3", "speed_4");
        cell(entries, MOBS, "speed", 3, "vat_speed_upgrade_5", new PointsOption(1000), "speed_5");

        cell(entries, MOBS, "output", 1, "lab_hub", null);
        cell(entries, MOBS, "output", 2, "vat_batch_upgrade_1",
                experiment(1200, 20_000, 2000, need(0, 2), input("c:ingots/gold", 8), input("c:dusts/redstone", 16)),
                "batch_1", "batch_2", "rate_boost", "rate_auto", "player_kill", "catalyst_2");
        cell(entries, MOBS, "output", 3, "vat_batch_upgrade_3",
                experiment(2400, 100_000, 8000, need(0, 4), input("c:gems/diamond", 4), input("c:ender_pearls", 8)),
                "batch_3", "batch_4", "xp_store", "catalyst_3");

        cell(entries, MOBS, "containment", 1, "vat_cage", null);
        cell(entries, MOBS, "containment", 2, "vat_cage",
                experiment(1200, 20_000, 2000, need(2, 3), input("c:ingots/iron", 16), input("c:glass_blocks", 8)),
                "class_3", "climate_card");
        cell(entries, MOBS, "containment", 3, "vat_cage",
                experiment(2400, 100_000, 8000, need(3, 5), input("c:obsidians", 16), input("c:gems/diamond", 4)),
                "class_4", "class_5");

        cell(entries, MOBS, "sampling", 1, "sampler", null);
        cell(entries, MOBS, "sampling", 2, "sampler_range_upgrade_2", new PointsOption(150), "sampler_range_2",
                "scan_speed_1", "scan_speed_2", "gene_bridge");
        cell(entries, MOBS, "sampling", 3, "sampler_range_upgrade_3", new PointsOption(750), "sampler_range_3",
                "scan_speed_3");

        // Minerals: only four minerals ship (with the crystal seed) and End minerals need row III, so row III asks
        // for three.
        milestone(entries, MINERALS, 2, new MilestoneOption(400, 2));
        milestone(entries, MINERALS, 3, new MilestoneOption(4000, 3));

        cell(entries, MINERALS, "speed", 1, "vat_speed_upgrade_1", null);
        cell(entries, MINERALS, "speed", 2, "vat_speed_upgrade_3", new PointsOption(300), "mineral_speed_3",
                "mineral_speed_4");
        cell(entries, MINERALS, "speed", 3, "vat_speed_upgrade_5", new PointsOption(1200), "mineral_speed_5");

        cell(entries, MINERALS, "output", 1, "mineral_vat", null);
        cell(entries, MINERALS, "output", 2, "vat_batch_upgrade_1",
                experiment(1200, 20_000, 2000, need(0, 2), input("c:ingots/gold", 8), input("c:dusts/redstone", 16)),
                "mineral_batch_1", "mineral_batch_2", "mineral_rate_boost", "mineral_rate_auto", "catalyst_2");
        cell(entries, MINERALS, "output", 3, "vitrium_ingot",
                experiment(2400, 100_000, 8000, need(0, 4), input("c:gems/diamond", 4), input("c:gems/amethyst", 16)),
                "mineral_batch_3", "mineral_batch_4", "mineral_vitrium", "catalyst_3");

        cell(entries, MINERALS, "containment", 1, "basic_medium_bucket", null);
        cell(entries, MINERALS, "containment", 2, "enriched_medium_bucket",
                experiment(1200, 20_000, 2000, need(0, 3), input("c:ingots/iron", 16), input("c:gems/quartz", 16)),
                "mineral_enriched", "climate_card");
        cell(entries, MINERALS, "containment", 3, "advanced_medium_bucket",
                experiment(2400, 100_000, 8000, need(0, 5), input("c:obsidians", 16), input("c:ender_pearls", 8)),
                "mineral_advanced");

        cell(entries, MINERALS, "sampling", 1, "sampler_mineral_upgrade_1", null);
        cell(entries, MINERALS, "sampling", 2, "sampler_speed_upgrade_1", new PointsOption(400), "bed_scan_speed_1",
                "bed_scan_speed_2", "gene_bridge");
        cell(entries, MINERALS, "sampling", 3, "sampler_speed_upgrade_3", new PointsOption(900), "bed_scan_speed_3");

        // Crops: a rack has many plots, so cycles and points come far faster than from vats; the rows ask for more
        // cycles and the point cells cost more. Vanilla alone has over twenty crops and saplings.
        milestone(entries, CROPS, 2, new MilestoneOption(2000, 4));
        milestone(entries, CROPS, 3, new MilestoneOption(20_000, 10));

        cell(entries, CROPS, "speed", 1, "vat_speed_upgrade_1", null);
        cell(entries, CROPS, "speed", 2, "vat_speed_upgrade_3", new PointsOption(1500), "crop_speed_3", "crop_speed_4");
        cell(entries, CROPS, "speed", 3, "vat_speed_upgrade_5", new PointsOption(6000), "crop_speed_5");

        cell(entries, CROPS, "output", 1, "soil_rack_controller", null);
        cell(entries, CROPS, "output", 2, "vat_batch_upgrade_1",
                experiment(1200, 20_000, 2000, need(0, 2), input("c:ingots/gold", 8), input("c:crops", 32)),
                "crop_batch_1", "crop_batch_2", "crop_rate_boost", "crop_rate_auto", "catalyst_2");
        cell(entries, CROPS, "output", 3, "vat_batch_upgrade_3",
                experiment(2400, 100_000, 8000, need(0, 4), input("c:gems/diamond", 4), input("c:seeds", 64)),
                "crop_batch_3", "crop_batch_4", "catalyst_3");

        cell(entries, CROPS, "containment", 1, "basic_medium_bucket", null);
        cell(entries, CROPS, "containment", 2, "enriched_medium_bucket",
                experiment(1200, 20_000, 2000, need(0, 3), input("c:ingots/iron", 16), input("c:gems/quartz", 16)),
                "crop_enriched", "climate_card");
        cell(entries, CROPS, "containment", 3, "advanced_medium_bucket",
                experiment(2400, 100_000, 8000, need(0, 5), input("c:obsidians", 16), input("c:ender_pearls", 8)),
                "crop_advanced");

        cell(entries, CROPS, "sampling", 1, "sampler_botany_upgrade_1", null);
        cell(entries, CROPS, "sampling", 2, "sampler_speed_upgrade_1", new PointsOption(2000), "plant_scan_speed_1",
                "plant_scan_speed_2", "gene_bridge");
        cell(entries, CROPS, "sampling", 3, "sampler_speed_upgrade_3", new PointsOption(4500), "plant_scan_speed_3");

        // Animals: a stall is one animal at a time, so rows ask for between the vats' and the racks' numbers. The
        // enriched and advanced medium tiers unlock in Output (no Containment column); Products unlocks the tool
        // cards (shears are free, as is the egg).
        milestone(entries, ANIMALS, 2, new MilestoneOption(1000, 3));
        milestone(entries, ANIMALS, 3, new MilestoneOption(10_000, 8));

        cell(entries, ANIMALS, "speed", 1, "vat_speed_upgrade_1", null);
        cell(entries, ANIMALS, "speed", 2, "vat_speed_upgrade_3", new PointsOption(1000), "animal_speed_3",
                "animal_speed_4");
        cell(entries, ANIMALS, "speed", 3, "vat_speed_upgrade_5", new PointsOption(4000), "animal_speed_5");

        cell(entries, ANIMALS, "output", 1, "stall_row_controller", null);
        cell(entries, ANIMALS, "output", 2, "enriched_medium_bucket",
                experiment(1200, 20_000, 2000, need(0, 2), input("c:ingots/gold", 8), input("c:leathers", 16)),
                "animal_batch_1", "animal_batch_2", "animal_rate_boost", "animal_rate_auto", "animal_enriched",
                "catalyst_2");
        cell(entries, ANIMALS, "output", 3, "advanced_medium_bucket",
                experiment(2400, 100_000, 8000, need(0, 4), input("c:gems/diamond", 4), input("c:eggs", 32)),
                "animal_batch_3", "animal_batch_4", "animal_advanced", "catalyst_3");

        cell(entries, ANIMALS, "products", 1, "shears_card", null);
        cell(entries, ANIMALS, "products", 2, "bucket_card", new PointsOption(1000), "animal_card_bucket",
                "animal_card_bowl");
        cell(entries, ANIMALS, "products", 3, "bottle_card", new PointsOption(3000), "animal_card_bottle",
                "animal_card_brush");

        cell(entries, ANIMALS, "sampling", 1, "sampler_husbandry_upgrade_1", null);
        cell(entries, ANIMALS, "sampling", 2, "sampler_speed_upgrade_1", new PointsOption(1500), "animal_scan_speed_1",
                "animal_scan_speed_2", "gene_bridge", "climate_card");
        cell(entries, ANIMALS, "sampling", 3, "sampler_speed_upgrade_3", new PointsOption(3500), "animal_scan_speed_3");
        return entries;
    }

    /** The id of the cell in {@code column} and {@code row} of {@code tab}. */
    public static ResourceLocation cell(String tab, String column, int row) {
        return MaxtechFarms.id(tab + "/" + column + "_" + row);
    }

    private static void milestone(Map<ResourceLocation, ResearchEntry> entries, String tab, int row,
            MilestoneOption option) {
        List<ResourceLocation> requires = row > FarmsResearch.FIRST_ROW + 1
                ? List.of(FarmsGate.milestone(tab, row - 1))
                : List.of();
        entries.put(FarmsGate.milestone(tab, row), new ResearchEntry(tab, MILESTONES, row, row, Optional.empty(),
                requires, List.of(option), List.of(), true));
    }

    private static void cell(Map<ResourceLocation, ResearchEntry> entries, String tab, String column, int row,
            String icon, @Nullable ResearchOption option, String... unlocks) {
        List<ResourceLocation> requires = row > FarmsResearch.FIRST_ROW
                ? List.of(cell(tab, column, row - 1), FarmsGate.milestone(tab, row))
                : List.of();
        List<ResourceLocation> granted = new ArrayList<>();
        for (String unlock : unlocks) {
            granted.add(MaxtechFarms.id(unlock));
        }
        entries.put(cell(tab, column, row), new ResearchEntry(tab, column, row, row, Optional.of(MaxtechFarms.id(icon)),
                requires, option == null ? List.of() : List.of(option), granted, true));
    }

    private static ExperimentOption experiment(int ticks, long mu, long medium, ExperimentOption.SpecimenNeed specimen,
            ExperimentOption.Input... inputs) {
        return new ExperimentOption(List.of(inputs), ticks, mu, medium, Optional.of(specimen));
    }

    private static ExperimentOption.SpecimenNeed need(int dangerClass, int stability) {
        return new ExperimentOption.SpecimenNeed(dangerClass, stability);
    }

    private static ExperimentOption.Input input(String tag, int count) {
        return ExperimentOption.Input.ofTag(ResourceLocation.parse(tag), count);
    }
}
