package dev.silencebound.maxtech.farms.material;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One mineral bed per dimension (PRD 11, FM4 item 2): the bed ore, crystal clusters on the cave surfaces around it,
 * which drop crystal seeds, and a living specimen growing on top of the ore. Phosphorite in the Overworld, cinderite in
 * the Nether, void salt in the End. Everything is placed while chunks generate and never ticks afterwards.
 */
public enum MineralBed implements StringRepresentable {
    PHOSPHORITE(FarmsOre.PHOSPHORITE, "phosphorite", "phosphor_moss", 3), CINDERITE(FarmsOre.CINDERITE, "cinderite",
            "ember_fungus", 9), VOID_SALT(FarmsOre.VOID_SALT, "void_crystal", "void_bloom", 12);

    public static final Codec<MineralBed> CODEC = StringRepresentable.fromEnum(MineralBed::values);

    private final FarmsOre ore;
    private final String crystal;
    private final String specimen;
    private final int specimenHeight;

    MineralBed(FarmsOre ore, String crystal, String specimen, int specimenHeight) {
        this.ore = ore;
        this.crystal = crystal;
        this.specimen = specimen;
        this.specimenHeight = specimenHeight;
    }

    /** The bed's ore, whose config section also holds the bed's chances. */
    public FarmsOre ore() {
        return ore;
    }

    /** The name in the clusters' ids ({@code phosphorite_cluster}, {@code small_void_crystal_bud}). */
    public String crystal() {
        return crystal;
    }

    /** The living specimen block's id path ({@code phosphor_moss}). */
    public String specimen() {
        return specimen;
    }

    /** Height of the living specimen's outline in pixels. */
    public int specimenHeight() {
        return specimenHeight;
    }

    /** The bed's main ore block (stone phosphorite in the Overworld). */
    public Block oreBlock() {
        return switch (this) {
            case PHOSPHORITE -> MaterialContent.PHOSPHORITE_ORE.get();
            case CINDERITE -> MaterialContent.CINDERITE_ORE.get();
            case VOID_SALT -> MaterialContent.VOID_SALT_ORE.get();
        };
    }

    /** The dimension the bed generates in, as a lang key part: {@code overworld}, {@code nether}, {@code end}. */
    public String dimension() {
        return switch (this) {
            case PHOSPHORITE -> "overworld";
            case CINDERITE -> "nether";
            case VOID_SALT -> "end";
        };
    }

    /** Whether {@code state} is one of this bed's ore blocks (both phosphorite ores for the Overworld). */
    public boolean isOre(BlockState state) {
        return switch (this) {
            case PHOSPHORITE -> state.is(MaterialContent.PHOSPHORITE_ORE.get())
                    || state.is(MaterialContent.DEEPSLATE_PHOSPHORITE_ORE.get());
            case CINDERITE -> state.is(MaterialContent.CINDERITE_ORE.get());
            case VOID_SALT -> state.is(MaterialContent.VOID_SALT_ORE.get());
        };
    }

    @Override
    public String getSerializedName() {
        return ore.id();
    }
}
