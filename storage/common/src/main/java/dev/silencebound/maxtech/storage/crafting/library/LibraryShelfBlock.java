package dev.silencebound.maxtech.storage.crafting.library;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockConnections;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A library shelf: a member of the Recipe Library multiblock holding {@link LibraryShelfBlockEntity#SLOTS} recipe
 * memories. Using it with recipe memory puts one in the first free slot; using it empty-handed opens its slots
 * ({@link LibraryShelfMenu}); sneak-using it empty-handed takes out the memory in the highest filled slot, unless the
 * library's book would then be over its capacity. It drops itself with its memory, creative breaking included, and
 * breaking it never takes recipes from the book: a book left over its capacity keeps them and takes no new ones until
 * memory is added again. No ticker; Lib's block ticks are one-off.
 */
public final class LibraryShelfBlock extends Block implements EntityBlock {
    public static final MapCodec<LibraryShelfBlock> CODEC = simpleCodec(LibraryShelfBlock::new);

    public LibraryShelfBlock(Properties properties) {
        super(properties);
        registerDefaultState(MultiblockConnections.withMask(stateDefinition.any(), 0));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MultiblockConnections.properties());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LibraryShelfBlockEntity(pos, state);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!oldState.is(this)) {
            Multiblocks.onPlace(RecipeLibraries.TYPE, level, pos);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        Multiblocks.onRemove(RecipeLibraries.TYPE, level, pos);
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Multiblocks.tick(RecipeLibraries.TYPE, level, pos);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (RecipeMemoryItem.tierOf(stack) == 0
                || !(level.getBlockEntity(pos) instanceof LibraryShelfBlockEntity shelf)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        return shelf.insert(stack)
                ? ItemInteractionResult.SUCCESS
                : ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()
                || !(level.getBlockEntity(pos) instanceof LibraryShelfBlockEntity shelf)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!player.isSecondaryUseActive()) {
            if (player instanceof ServerPlayer server) {
                LibraryShelfMenu.open(server, shelf, getName());
            }
            return InteractionResult.SUCCESS;
        }
        int slot = shelf.lastFilled();
        if (slot < 0) {
            return InteractionResult.PASS;
        }
        ItemStack taken = shelf.take(slot, player);
        if (taken.isEmpty()) {
            return InteractionResult.FAIL;
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, taken);
        return InteractionResult.SUCCESS;
    }

    /** The loot table's drops, with the memory on the shelf's own item. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof LibraryShelfBlockEntity shelf) {
            for (ItemStack drop : drops) {
                if (drop.is(asItem())) {
                    drop.applyComponents(shelf.collectComponents());
                }
            }
        }
        return drops;
    }

    /** A creative player gets no drops, so a shelf holding memory drops itself here, like a shulker box. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild
                && level.getBlockEntity(pos) instanceof LibraryShelfBlockEntity shelf && !shelf.isEmpty()) {
            ItemStack drop = new ItemStack(this);
            drop.applyComponents(shelf.collectComponents());
            ItemEntity entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, drop);
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
