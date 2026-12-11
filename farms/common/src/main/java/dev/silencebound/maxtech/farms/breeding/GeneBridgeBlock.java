package dev.silencebound.maxtech.farms.breeding;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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
// PLATFORM-LEAK: NeoForge's fluid transfer helper fills the gel tank from buckets and canisters.
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidUtil;

/**
 * The Gene Bridge block ({@link GeneBridgeBlockEntity}); a plain placeholder until its look and screen (FM7 item 3b).
 * Registers no ticker. A click with a gel bucket or canister fills the tank; sneaking puts a canister into the canister
 * slot instead; an empty hand takes the offspring out, else the canister, else shows the status. Drops itself with
 * everything it holds, creative breaking included.
 */
public final class GeneBridgeBlock extends Block implements EntityBlock {
    private static final MapCodec<GeneBridgeBlock> CODEC = simpleCodec(GeneBridgeBlock::new);

    public GeneBridgeBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public GeneBridgeBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new GeneBridgeBlockEntity(pos, state);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
            ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && placer instanceof Player player
                && level.getBlockEntity(pos) instanceof GeneBridgeBlockEntity bridge) {
            bridge.placedBy(GelVat.ownedBy(player.getUUID()));
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos from,
            boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbor, from, movedByPiston);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof GeneBridgeBlockEntity bridge) {
            bridge.neighbourChanged();
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof GeneBridgeBlockEntity bridge)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        ItemSlots slots = bridge.slots();
        if (player.isSecondaryUseActive() && slots.accepts(GeneBridgeBlockEntity.CANISTER, stack)) {
            int inserted = slots.insert(GeneBridgeBlockEntity.CANISTER, stack, false);
            if (inserted > 0 && !player.hasInfiniteMaterials()) {
                stack.shrink(inserted);
            }
            return inserted > 0
                    ? ItemInteractionResult.SUCCESS
                    : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (FluidUtil.interactWithFluidHandler(player, hand, pos, bridge.fluidHandler(), null)) {
            return ItemInteractionResult.SUCCESS;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof GeneBridgeBlockEntity bridge) {
            ItemSlots slots = bridge.slots();
            int slot = !slots.stack(GeneBridgeBlockEntity.OUTPUT).isEmpty()
                    ? GeneBridgeBlockEntity.OUTPUT
                    : GeneBridgeBlockEntity.CANISTER;
            ItemStack taken = slots.stack(slot).copy();
            if (!taken.isEmpty() && slots.extract(slot, taken.getCount(), false) == taken.getCount()) {
                if (!player.getInventory().add(taken)) {
                    player.drop(taken, false);
                }
            } else {
                player.displayClientMessage(Component
                        .translatable(GeneBridgeBlockEntity.GEL_LINE_KEY, bridge.gel().amount(),
                                bridge.gel().capacity())
                        .append(" ").append(Component.translatable(bridge.status().translationKey())), true);
            }
        }
        return InteractionResult.SUCCESS;
    }

    /** The loot table's bridge, carrying what it holds. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof GeneBridgeBlockEntity bridge) {
            for (ItemStack drop : drops) {
                if (drop.is(asItem())) {
                    bridge.writeContents(drop, params.getLevel().registryAccess());
                }
            }
        }
        return drops;
    }

    /** A creative player gets no drops, so a bridge that holds something drops itself here, like a shulker box. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild
                && level.getBlockEntity(pos) instanceof GeneBridgeBlockEntity bridge && !bridge.isPristine()) {
            ItemEntity entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    bridge.toItemStack(level.registryAccess()));
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
