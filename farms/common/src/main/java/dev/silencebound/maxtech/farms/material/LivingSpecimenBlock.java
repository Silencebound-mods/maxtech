package dev.silencebound.maxtech.farms.material;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A living mineral specimen (phosphor moss, ember fungus, void bloom): a plant-like block that stays only on its bed's
 * ore and breaks off when the ore goes. It never ticks and has no block entity; the sampler samples it (FM4 item 7).
 */
public final class LivingSpecimenBlock extends Block {
    public static final MapCodec<LivingSpecimenBlock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance
            .group(MineralBed.CODEC.fieldOf("bed").forGetter(LivingSpecimenBlock::bed), propertiesCodec())
            .apply(instance, LivingSpecimenBlock::new));

    private final MineralBed bed;
    private final VoxelShape shape;

    public LivingSpecimenBlock(MineralBed bed, Properties properties) {
        super(properties);
        this.bed = bed;
        this.shape = Block.box(2.0, 0.0, 2.0, 14.0, bed.specimenHeight(), 14.0);
    }

    /** The bed this specimen grows on. */
    public MineralBed bed() {
        return bed;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return bed.isOre(level.getBlockState(pos.below()));
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
            BlockPos pos, BlockPos neighborPos) {
        return direction == Direction.DOWN && !canSurvive(state, level, pos)
                ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }
}
