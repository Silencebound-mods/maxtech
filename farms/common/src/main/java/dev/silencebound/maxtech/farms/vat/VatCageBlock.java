package dev.silencebound.maxtech.farms.vat;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockConnections;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A block of a gel vat's cage (FM3 item 7a): clear, with bars on the cage's outer edges only (Lib's connected-texture
 * model and the six connection properties, which Lib keeps). Cage blocks joined to a {@link VatControllerBlock} form
 * its vat ({@link VatCage}); a cage of no vat shows every edge. Any of them takes a specimen (a click with one into an
 * empty vat), gives it back (sneaking with an empty hand) and opens the vat's screen (an empty hand otherwise). A plain
 * block: no block entity, drops itself and nothing else; the vat lives in its controller. Registers no ticker; Lib's
 * fills and connections run on block ticks it schedules.
 */
public final class VatCageBlock extends Block {
    /**
     * True while the block is part of a formed vat ({@link GelVat#isFormedBox}): its faces then draw no painted frame,
     * since the vat's 3D bars mark the edges (owner 2026-12-06). Loose cages and those of an unformed vat keep the
     * frame. Farms sets it on the server ({@link VatCage}); it saves with the chunk and syncs by itself.
     */
    public static final BooleanProperty BARE = BooleanProperty.create("bare");
    private static final MapCodec<VatCageBlock> CODEC = simpleCodec(VatCageBlock::new);

    public VatCageBlock(Properties properties) {
        super(properties);
        registerDefaultState(MultiblockConnections.withMask(stateDefinition.any(), 0).setValue(BARE, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MultiblockConnections.properties());
        builder.add(BARE);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        // Lib's connection updates change only this block's properties: no new member.
        if (level instanceof ServerLevel server && !oldState.is(this)) {
            VatCage.onPlace(server, pos);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (level instanceof ServerLevel server && !newState.is(this)) {
            VatCage.onRemove(server, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        VatCage.tick(level, pos);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        return VatCage.useItemOn(stack, level, pos, player);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        return VatCage.useWithoutItem(level, pos, player);
    }

    /** Cage blocks hide the faces they share, like glass, so a cage reads as one box. */
    @Override
    protected boolean skipRendering(BlockState state, BlockState adjacent, Direction side) {
        return adjacent.is(this) || super.skipRendering(state, adjacent, side);
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0F;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }
}
