package dev.silencebound.maxtech.farms.mixer;

import net.minecraft.world.ItemInteractionResult;
import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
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
// PLATFORM-LEAK: NeoForge's fluid transfer helper fills and empties buckets and canisters against the tanks.
import dev.silencebound.maxtech.lib.shim.transfer.fluid.FluidUtil;

/**
 * The mixer block. Registers no ticker. A click with a fluid container fills the water tank from a water bucket or
 * fills the container with medium (a bucket or a canister); an item the input slot takes (bone meal) goes in; an empty
 * hand opens the screen ({@link MixerMenu}). Drops itself with everything it holds, creative breaking included.
 */
public final class MixerBlock extends Block implements EntityBlock {
    private static final MapCodec<MixerBlock> CODEC = simpleCodec(MixerBlock::new);

    public MixerBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public MixerBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MixerBlockEntity(pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof MixerBlockEntity mixer)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        if (FluidUtil.interactWithFluidHandler(player, hand, pos, mixer.fluidHandler(), null)) {
            return ItemInteractionResult.SUCCESS;
        }
        ItemSlots slots = mixer.slots();
        if (!slots.accepts(MixerBlockEntity.INPUT, stack)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        int inserted = slots.insert(MixerBlockEntity.INPUT, stack, false);
        if (inserted > 0 && !player.hasInfiniteMaterials()) {
            stack.shrink(inserted);
        }
        return inserted > 0 ? ItemInteractionResult.SUCCESS : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && player instanceof ServerPlayer server
                && level.getBlockEntity(pos) instanceof MixerBlockEntity mixer) {
            MixerMenu.MENU.open(server, mixer);
        }
        return InteractionResult.SUCCESS;
    }

    /** The loot table's mixer, carrying what it holds. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof MixerBlockEntity mixer) {
            for (ItemStack drop : drops) {
                if (drop.is(asItem())) {
                    mixer.writeContents(drop, params.getLevel().registryAccess());
                }
            }
        }
        return drops;
    }

    /** A creative player gets no drops, so a mixer that holds something drops itself here, like a shulker box. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild
                && level.getBlockEntity(pos) instanceof MixerBlockEntity mixer && !mixer.isPristine()) {
            ItemEntity entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    mixer.toItemStack(level.registryAccess()));
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
