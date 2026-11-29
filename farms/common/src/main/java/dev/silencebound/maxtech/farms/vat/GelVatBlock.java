package dev.silencebound.maxtech.farms.vat;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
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

/**
 * The gel vat block. Registers no ticker. A click with a mob specimen puts one in an empty vat, sneaking with an empty
 * hand takes it out, and an empty hand otherwise shows what the vat does on the action bar. Drops itself with its
 * specimen, creative breaking and explosions included.
 */
public final class GelVatBlock extends Block implements EntityBlock {
    private static final MapCodec<GelVatBlock> CODEC = simpleCodec(GelVatBlock::new);

    public GelVatBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public GelVatBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new GelVatBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof SpecimenItem)
                || !(level.getBlockEntity(pos) instanceof GelVatBlockEntity vat)) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!vat.specimen().isEmpty()) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (!GelVatBlockEntity.accepts(stack)) {
            player.sendOverlayMessage(Component.translatable("message.maxtech_farms.gel_vat.refused"));
            return InteractionResult.SUCCESS;
        }
        // The specimen moves into the vat, in creative too: it is a culture, not a material.
        vat.insert(stack);
        stack.shrink(1);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof GelVatBlockEntity vat)) {
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive() && !vat.specimen().isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, vat.take());
            return InteractionResult.SUCCESS;
        }
        player.sendOverlayMessage(status(vat));
        return InteractionResult.SUCCESS;
    }

    /** What the vat does, for the action bar: empty, no running lab, paused by a full output, or culturing. */
    static Component status(GelVatBlockEntity vat) {
        ItemStack specimen = vat.specimen();
        if (specimen.isEmpty()) {
            return Component.translatable("message.maxtech_farms.gel_vat.empty");
        }
        LabNetwork lab = vat.lab().orElse(null);
        if (lab == null || lab.hub().isEmpty()) {
            return Component.translatable("message.maxtech_farms.gel_vat.no_lab");
        }
        Component mob = specimen.getHoverName();
        return lab.rolls().isPaused()
                ? Component.translatable("message.maxtech_farms.gel_vat.paused", mob)
                : Component.translatable("message.maxtech_farms.gel_vat.running", mob);
    }

    /** The loot table's vat, carrying its specimen. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof GelVatBlockEntity vat) {
            for (ItemStack drop : drops) {
                if (drop.is(asItem())) {
                    vat.writeContents(drop, params.getLevel().registryAccess());
                }
            }
        }
        return drops;
    }

    /** A creative player gets no drops, so a vat with a specimen drops itself here, like a shulker box. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.preventsBlockDrops()
                && level.getBlockEntity(pos) instanceof GelVatBlockEntity vat && !vat.isPristine()) {
            ItemEntity entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    vat.toItemStack(level.registryAccess()));
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
