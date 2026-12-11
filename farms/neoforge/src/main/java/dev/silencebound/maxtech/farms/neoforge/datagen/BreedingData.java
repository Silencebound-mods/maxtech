package dev.silencebound.maxtech.farms.neoforge.datagen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.breeding.BreedingContent;
import dev.silencebound.maxtech.farms.breeding.BridgeStatus;
import dev.silencebound.maxtech.farms.breeding.GeneBridgeMenu;
import java.util.function.BiConsumer;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.client.model.generators.BlockModelBuilder;
import net.neoforged.neoforge.client.model.generators.BlockStateProvider;
import net.neoforged.neoforge.client.model.generators.ModelBuilder;
import net.neoforged.neoforge.client.model.generators.loaders.CompositeModelBuilder;

/** The Gene Bridge's data (FM7 items 3a and 3b): its model and texts; its loot and tags sit with the mixer's. */
final class BreedingData {
    private BreedingData() {
    }

    /**
     * The look (mockup A): the vat's base and cap, solid plates on the two sides that face the parents, open windows
     * with glass on the front and back, mint trim at the windows' edges and a two-strand helix in the middle. The helix
     * is an animated texture on two crossed planes (no renderer); its rows are those of the block's height, so a taller
     * bridge continues it in phase.
     */
    static void blockModels(BlockStateProvider states) {
        Block bridge = BreedingContent.GENE_BRIDGE.get();
        BlockModelBuilder casing = states.models().nested().renderType("minecraft:solid")
                .texture("casing", states.modLoc("block/gene_bridge"))
                .texture("trim", states.modLoc("block/gene_bridge_trim"));
        box(casing, 0, 0, 0, 16, 3, 16, "#casing", Direction.values());
        box(casing, 0, 13, 0, 16, 16, 16, "#casing", Direction.values());
        box(casing, 0, 3, 0, 2, 13, 16, "#casing", Direction.values());
        box(casing, 14, 3, 0, 16, 13, 16, "#casing", Direction.values());
        for (float z : new float[]{2, 12.5F}) {
            box(casing, 2, 3, z, 14, 4, z + 1.5F, "#trim", Direction.values());
            box(casing, 2, 12, z, 14, 13, z + 1.5F, "#trim", Direction.values());
        }
        BlockModelBuilder glass = states.models().nested().renderType("minecraft:translucent").texture("glass",
                states.modLoc("block/lab_glass"));
        box(glass, 2, 4, 3.5F, 14, 12, 3.5F, "#glass", Direction.NORTH, Direction.SOUTH);
        box(glass, 2, 4, 12.5F, 14, 12, 12.5F, "#glass", Direction.NORTH, Direction.SOUTH);
        BlockModelBuilder helix = states.models().nested().renderType("minecraft:cutout").texture("helix",
                states.modLoc("block/gene_bridge_helix"));
        plane(helix, 0, 3, 8, 16, 13, 8, Direction.NORTH, Direction.SOUTH);
        plane(helix, 8, 3, 0, 8, 13, 16, Direction.EAST, Direction.WEST);
        BlockModelBuilder model = states.models().getBuilder("gene_bridge")
                .parent(states.models().getExistingFile(states.mcLoc("block/block")))
                .texture("particle", states.modLoc("block/gene_bridge")).customLoader(CompositeModelBuilder::begin)
                .child("casing", casing).child("glass", glass).child("helix", helix).end();
        states.simpleBlockWithItem(bridge, model);
    }

    private static void box(BlockModelBuilder model, float x0, float y0, float z0, float x1, float y1, float z1,
            String texture, Direction... faces) {
        ModelBuilder<BlockModelBuilder>.ElementBuilder element = model.element().from(x0, y0, z0).to(x1, y1, z1);
        for (Direction face : faces) {
            element.face(face).texture(texture).end();
        }
        element.end();
    }

    /** A flat quad of the helix texture, its rows those of the block's height. */
    private static void plane(BlockModelBuilder model, float x0, float y0, float z0, float x1, float y1, float z1,
            Direction... faces) {
        ModelBuilder<BlockModelBuilder>.ElementBuilder element = model.element().from(x0, y0, z0).to(x1, y1, z1);
        for (Direction face : faces) {
            element.face(face).texture("#helix").uvs(0, 16 - y1, 16, 16 - y0).end();
        }
        element.end();
    }

    static void translations(BiConsumer<String, String> add) {
        add.accept("block.maxtech_farms.gene_bridge", "Gene Bridge");
        add.accept(GeneBridgeMenu.TITLE_KEY, "Gene Bridge");
        String gui = "gui.maxtech_farms.gene_bridge.";
        add.accept(gui + "parent_a", "Parent A");
        add.accept(gui + "parent_b", "Parent B");
        add.accept(gui + "no_specimen", "No specimen");
        add.accept(gui + "generation", "Gen %s");
        add.accept(gui + "generation_paused", "Gen %s \u00b7 paused");
        add.accept(gui + "growth", "Growth");
        add.accept(gui + "gain", "Gain");
        add.accept(gui + "strength", "Strength");
        add.accept(gui + "preview", "Offspring preview");
        add.accept(gui + "offspring", "Gen %s");
        add.accept(gui + "cap", "Lab cap: gen %s");
        add.accept(gui + "traits", "Traits (max %s)");
        add.accept(gui + "no_traits", "No traits");
        add.accept(gui + "source.both", "both");
        add.accept(gui + "source.one", "one");
        add.accept(gui + "source.new", "new");
        add.accept(gui + "up_chance", "+1 chance %s %% each");
        add.accept(gui + "progress", "Progress");
        add.accept(gui + "gel", "Gel");
        add.accept(gui + "gel_name", "Nucleotide Gel");
        add.accept(gui + "gel_amount", "%s / %s mB \u00b7 %s mB per offspring");
        add.accept(gui + "canister", "Canister");
        add.accept(gui + "status_time", "%s \u00b7 %s s left");
        for (BridgeStatus status : BridgeStatus.values()) {
            add.accept(status.translationKey(), switch (status) {
                case NO_PARENTS -> "Needs a parent on two opposite sides";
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
