package dev.silencebound.maxtech.farms.vat;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import java.util.List;
import java.util.function.BiConsumer;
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
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * The gel vat block. Registers no ticker. A click with a mob specimen puts one in an empty vat, sneaking with an empty
 * hand takes it out, and an empty hand otherwise opens the vat's screen ({@link VatMenu}). Drops itself with its slots
 * and filter, creative breaking and explosions included.
 */
public final class GelVatBlock extends Block implements EntityBlock {
    private static final MapCodec<GelVatBlock> CODEC = simpleCodec(GelVatBlock::new);
    private static final BiConsumer<ServerPlayer, GelVatBlockEntity> OPEN_SCREEN = VatMenu::open;
    private static volatile BiConsumer<ServerPlayer, GelVatBlockEntity> screenOpener = OPEN_SCREEN;

    public GelVatBlock(Properties properties) {
        super(properties);
    }

    /**
     * Replaces what a use that opens the vat's screen does, or restores it with null: GameTests record the opening
     * instead, since Lib refuses to send a menu's values to a mock player. Server thread.
     */
    @VisibleForTesting
    public static void openScreenWith(@Nullable BiConsumer<ServerPlayer, GelVatBlockEntity> opener) {
        screenOpener = opener == null ? OPEN_SCREEN : opener;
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
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof SpecimenItem)
                || !(level.getBlockEntity(pos) instanceof GelVatBlockEntity vat)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        if (!vat.specimen().isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!GelVatBlockEntity.accepts(stack)) {
            player.displayClientMessage(Component.translatable("message.maxtech_farms.gel_vat.refused"), true);
            return ItemInteractionResult.SUCCESS;
        }
        // The specimen moves into the vat, in creative too: it is a culture, not a material.
        vat.insert(stack);
        stack.shrink(1);
        return ItemInteractionResult.SUCCESS;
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
        if (player instanceof ServerPlayer server) {
            screenOpener.accept(server, vat);
        }
        return InteractionResult.SUCCESS;
    }

    /** The placing player owns the vat: research is checked for that player's team. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
            ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && placer instanceof Player player
                && level.getBlockEntity(pos) instanceof GelVatBlockEntity vat) {
            vat.setOwner(GelVatBlockEntity.ownedBy(player.getUUID()));
        }
    }

    /** The loot table's vat, carrying its slots and filter. */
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

    /** A creative player gets no drops, so a vat with contents drops itself here, like a shulker box. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild
                && level.getBlockEntity(pos) instanceof GelVatBlockEntity vat && !vat.isPristine()) {
            ItemEntity entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    vat.toItemStack(level.registryAccess()));
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
