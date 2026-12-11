package dev.silencebound.maxtech.farms.mineral;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.vat.GelVat;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * The mineral vat block ({@link MineralVatBlockEntity}). Registers no ticker. A mineral specimen in hand goes in; an
 * empty hand opens the screen ({@link MineralVatMenu}), or takes the specimen out while sneaking. Drops itself with the
 * specimen, the cards, the filter and the rate, creative breaking included.
 */
public final class MineralVatBlock extends Block implements EntityBlock {
    /** Lang key of the action bar line for a specimen that is not a mineral. */
    public static final String REFUSED_KEY = "message.maxtech_farms.mineral_vat.refused";
    private static final MapCodec<MineralVatBlock> CODEC = simpleCodec(MineralVatBlock::new);

    public MineralVatBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public MineralVatBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MineralVatBlockEntity(pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof SpecimenItem)
                || !(level.getBlockEntity(pos) instanceof MineralVatBlockEntity vat)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        if (!vat.specimen().isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!MineralVatBlockEntity.accepts(stack)) {
            player.displayClientMessage(Component.translatable(REFUSED_KEY), true);
            return ItemInteractionResult.SUCCESS;
        }
        // The specimen moves into the vat, in creative too: it is a culture, not a material.
        if (vat.insert(stack)) {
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
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof MineralVatBlockEntity vat)) {
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive() && !vat.specimen().isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, vat.take());
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer server) {
            MineralVatMenu.open(server, vat);
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * The placing player owns the vat: research is checked for that player's team. The side that faces the placer
     * becomes the vat's front, which its hologram panel's side counts from.
     */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
            ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof MineralVatBlockEntity vat)) {
            return;
        }
        if (placer != null) {
            vat.placedFacing(placer.getDirection().getOpposite());
        }
        if (placer instanceof Player player) {
            vat.placedBy(GelVat.ownedBy(player.getUUID()));
        }
    }

    /**
     * The clusters beside a placed vat build again at their next look, in this tick already; the vat's own
     * {@code onLoad}, on the next block entity pass, tells them again.
     */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide() && !oldState.is(this)) {
            MineralCluster.blockChanged(level, pos, null);
        }
    }

    /** The vat's redstone control reads the signal at the vat. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos from,
            boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbor, from, movedByPiston);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof MineralVatBlockEntity vat) {
            vat.redstone().neighbourChanged(level, pos);
        }
    }

    /** The loot table's vat, carrying what it holds. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof MineralVatBlockEntity vat) {
            for (ItemStack drop : drops) {
                if (drop.is(asItem())) {
                    vat.writeContents(drop, params.getLevel().registryAccess());
                    break;
                }
            }
        }
        return drops;
    }

    /** A creative player gets no drops, so a vat that holds something drops itself here, like a shulker box. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild
                && level.getBlockEntity(pos) instanceof MineralVatBlockEntity vat && !vat.isPristine()) {
            ItemEntity entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    vat.toItemStack(level.registryAccess()));
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
