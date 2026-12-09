package dev.silencebound.maxtech.farms.specimen;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import org.jspecify.annotations.Nullable;

/**
 * Which planted blocks the botany upgrade samples, and as what. A crop is a {@link CropBlock}, {@link StemBlock},
 * {@link AttachedStemBlock}, {@link NetherWartBlock}, {@link SweetBerryBushBlock} or {@link CocoaBlock}, or a block in
 * {@code minecraft:crops}, {@code c:crops} or {@link #CROPS} (the plants with no crop class: cane, cactus, bamboo,
 * kelp, mushrooms); a sapling is a {@link SaplingBlock} or a block in {@code minecraft:saplings}. Any age counts.
 * Stateless; any thread that may read blocks and tags.
 */
public final class Plants {
    /** Plants sampled as crops besides the crop classes and the crop tags; pack makers add theirs here. */
    public static final TagKey<Block> CROPS = TagKey.create(Registries.BLOCK, MaxtechFarms.id("crops"));
    /** The common crops tag; no standard one exists on 1.21.1, but mods may fill it. */
    public static final TagKey<Block> COMMON_CROPS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("c", "crops"));
    /** Plants of the Nether: a soil rack grows them in enriched medium or better (FM5 open choice 6a). */
    public static final TagKey<Block> NETHER_PLANTS = TagKey.create(Registries.BLOCK, MaxtechFarms.id("nether_plants"));
    /** Plants of the End: a soil rack grows them in advanced medium. */
    public static final TagKey<Block> END_PLANTS = TagKey.create(Registries.BLOCK, MaxtechFarms.id("end_plants"));
    private static final String AGE = "age";

    private Plants() {
    }

    /** The kind a sample of {@code state} gives: {@code CROP}, {@code SAPLING}, or null for anything else. */
    public static @Nullable SpecimenKind kindOf(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CropBlock || block instanceof StemBlock || block instanceof AttachedStemBlock
                || block instanceof NetherWartBlock || block instanceof SweetBerryBushBlock
                || block instanceof CocoaBlock || state.is(BlockTags.CROPS) || state.is(COMMON_CROPS)
                || state.is(CROPS)) {
            return SpecimenKind.CROP;
        }
        if (block instanceof SaplingBlock || state.is(BlockTags.SAPLINGS)) {
            return SpecimenKind.SAPLING;
        }
        return null;
    }

    /**
     * The plant a sample of {@code state} at {@code pos} is named after: the block itself, or for a part with no item
     * of its own (a kelp or vine segment, an attached stem, a bamboo shoot) the block its pick item places, when that
     * is a plant of the same kind.
     */
    public static Block plantOf(LevelReader level, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        if (!block.asItem().equals(Items.AIR)) {
            return block;
        }
        ItemStack picked = block.getCloneItemStack(level, pos, state);
        Block placed = Block.byItem(picked.getItem());
        SpecimenKind kind = kindOf(state);
        if (placed.equals(block) || placed.defaultBlockState().isAir() || kind == null
                || kindOf(placed.defaultBlockState()) != kind) {
            return block;
        }
        return placed;
    }

    /**
     * The medium tier a soil rack grows {@code block} in, by where it grows: advanced for {@link #END_PLANTS}, enriched
     * for {@link #NETHER_PLANTS}, basic for every other plant (the Overworld's).
     */
    public static MediumTier mediumOf(Block block) {
        BlockState state = block.defaultBlockState();
        if (state.is(END_PLANTS)) {
            return MediumTier.ADVANCED;
        }
        return state.is(NETHER_PLANTS) ? MediumTier.ENRICHED : MediumTier.BASIC;
    }

    /** {@code block} fully grown: its {@code age} property at the highest value; the default state without one. */
    public static BlockState grown(Block block) {
        BlockState state = block.defaultBlockState();
        for (Property<?> property : state.getProperties()) {
            if (property instanceof IntegerProperty age && AGE.equals(property.getName())) {
                int max = Integer.MIN_VALUE;
                for (int value : age.getPossibleValues()) {
                    max = Math.max(max, value);
                }
                return state.setValue(age, max);
            }
        }
        return state;
    }
}
