package dev.silencebound.maxtech.farms.rack;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The soil tray ({@link SoilTrayBlockEntity}): one plot of a soil rack. Registers no ticker. A crop or sapling specimen
 * in hand goes in as the plot's own, sneaking with an empty hand takes it out, and an empty hand opens the rack's
 * screen on this plot (A4), or shows the plot's status in the action bar while it is in no formed rack. Drops itself
 * with its specimen, creative breaking included.
 */
public final class SoilTrayBlock extends Block implements EntityBlock {
    /** Lang key of the action bar line for a specimen that is not a crop or sapling. */
    public static final String REFUSED_KEY = "message.maxtech_farms.soil_tray.refused";
    private static final MapCodec<SoilTrayBlock> CODEC = simpleCodec(SoilTrayBlock::new);
    private static final VoxelShape TRAY = Block.box(0, 0, 0, 16, 6, 16);

    public SoilTrayBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public SoilTrayBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SoilTrayBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return TRAY;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof SpecimenItem)
                || !(level.getBlockEntity(pos) instanceof SoilTrayBlockEntity tray)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        if (!tray.specimen().isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!SoilTrayBlockEntity.accepts(stack)) {
            player.displayClientMessage(Component.translatable(REFUSED_KEY), true);
            return ItemInteractionResult.SUCCESS;
        }
        // The specimen moves into the plot, in creative too: it is a culture, not a material.
        if (tray.insert(stack)) {
            stack.shrink(1);
        }
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof SoilTrayBlockEntity tray)) {
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive() && !tray.specimen().isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, tray.take());
            return InteractionResult.SUCCESS;
        }
        SoilRacks.open(level, pos, hit.getDirection(), player);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean movedByPiston) {
        super.onPlace(state, level, pos, old, movedByPiston);
        if (!old.is(this)) {
            SoilRacks.blockChanged(level, pos);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean movedByPiston) {
        super.onRemove(state, level, pos, next, movedByPiston);
        if (!next.is(this)) {
            SoilRacks.blockChanged(level, pos);
        }
    }

    /** The loot table's tray, carrying its specimen. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof SoilTrayBlockEntity tray) {
            for (ItemStack drop : drops) {
                if (drop.is(asItem())) {
                    tray.writeContents(drop, params.getLevel().registryAccess());
                    break;
                }
            }
        }
        return drops;
    }

    /** A creative player gets no drops, so a tray that holds a specimen drops itself here, like a shulker box. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild
                && level.getBlockEntity(pos) instanceof SoilTrayBlockEntity tray && !tray.isPristine()) {
            ItemEntity entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    tray.toItemStack(level.registryAccess()));
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
