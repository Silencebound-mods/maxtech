package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.breeding.BridgeStatus;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeBlockEntity;
import java.util.function.BiConsumer;

/** The Gene Bridge's data (FM7 item 3a): its texts; its placeholder model, loot and tags sit with the mixer's. */
final class BreedingData {
    private BreedingData() {
    }

    static void translations(BiConsumer<String, String> add) {
        add.accept("block.maxtech_farms.gene_bridge", "Gene Bridge");
        add.accept(GeneBridgeBlockEntity.GEL_LINE_KEY, "Gel %s / %s mB:");
        for (BridgeStatus status : BridgeStatus.values()) {
            add.accept(status.translationKey(), switch (status) {
                case NO_PARENTS -> "Needs a parent on two opposite sides";
                case NEEDS_PLOTS -> "Needs a plot on both sides";
                case EMPTY_PARENT -> "A parent holds no specimen";
                case DIFFERENT_TARGETS -> "Parents differ: both must be the same specimen";
                case PARENT_BUSY -> "Another bridge breeds from a parent";
                case OUTPUT_FULL -> "Take the offspring out";
                case NO_LAB -> "Not connected to a lab hub";
                case NO_GEL -> "Needs nucleotide gel";
                case NO_POWER -> "Not enough MU in the hub";
                case RUNNING -> "Breeding";
            });
        }
        String config = MaxtechFarms.MOD_ID + ".configuration.breeding";
        add.accept(config, "Breeding");
        add.accept(config + ".tankCapacity", "Gel tank (mB)");
        add.accept(config + ".tankCapacity.tooltip", "Nucleotide gel the Gene Bridge's tank holds, in mB.");
        add.accept(config + ".gelPerOffspring", "Gel per offspring (mB)");
        add.accept(config + ".gelPerOffspring.tooltip",
                "Nucleotide gel one offspring uses, in mB; at most the tank capacity.");
        add.accept(config + ".ticksPerOffspring", "Time per offspring (ticks)");
        add.accept(config + ".ticksPerOffspring.tooltip",
                "Ticks the Gene Bridge takes for one offspring (20 ticks are a second).");
        add.accept(config + ".muPerTick", "MU per tick");
        add.accept(config + ".muPerTick.tooltip", "MU the Gene Bridge draws from the lab hub each tick of a run.");
        add.accept(config + ".valueUpPercent", "Value +1 chance (%)");
        add.accept(config + ".valueUpPercent.tooltip",
                "Chance in percent that an offspring's Growth, Gain or Strength is one above the parents' average"
                        + " (rounded down), each value on its own.");
        add.accept(config + ".traitBothPercent", "Trait of both parents (%)");
        add.accept(config + ".traitBothPercent.tooltip",
                "Chance in percent that an offspring inherits a trait both parents carry.");
        add.accept(config + ".traitOnePercent", "Trait of one parent (%)");
        add.accept(config + ".traitOnePercent.tooltip",
                "Chance in percent that an offspring inherits a trait one parent carries.");
        add.accept(config + ".traitNewPercent", "New trait (%)");
        add.accept(config + ".traitNewPercent.tooltip",
                "Chance in percent that an offspring gets a trait neither parent carries.");
        for (int row = 1; row <= 3; row++) {
            add.accept(config + ".generationCapTier" + row, "Generation cap, row " + row);
            add.accept(config + ".generationCapTier" + row + ".tooltip", "Highest offspring generation while row " + row
                    + " is the highest open row of the specimen's research tab.");
        }
    }
}
