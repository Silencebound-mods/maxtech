package dev.silencebound.maxtech.storage.shim.model;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jspecify.annotations.Nullable;

/** 26.1's {@code BlockAndTintGetter.EMPTY}: air everywhere, no light engine, white tints. */
public final class PortLevels {
    /** An empty level whose every position has no model data. */
    public static final BlockAndTintGetter EMPTY = holding(ModelData.EMPTY);

    private PortLevels() {
    }

    /** An empty level whose every position has {@code data} as its model data. */
    public static BlockAndTintGetter holding(ModelData data) {
        return new BlockAndTintGetter() {
            @Override
            public float getShade(Direction direction, boolean shade) {
                return 1.0F;
            }

            @Override
            public LevelLightEngine getLightEngine() {
                throw new UnsupportedOperationException("The empty level has no light engine");
            }

            @Override
            public int getBlockTint(BlockPos pos, ColorResolver resolver) {
                return -1;
            }

            @Override
            public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
                return null;
            }

            @Override
            public BlockState getBlockState(BlockPos pos) {
                return EmptyBlockGetter.INSTANCE.getBlockState(pos);
            }

            @Override
            public FluidState getFluidState(BlockPos pos) {
                return EmptyBlockGetter.INSTANCE.getFluidState(pos);
            }

            @Override
            public int getHeight() {
                return EmptyBlockGetter.INSTANCE.getHeight();
            }

            @Override
            public int getMinBuildHeight() {
                return EmptyBlockGetter.INSTANCE.getMinBuildHeight();
            }

            @Override
            public ModelData getModelData(BlockPos pos) {
                return data;
            }
        };
    }
}
