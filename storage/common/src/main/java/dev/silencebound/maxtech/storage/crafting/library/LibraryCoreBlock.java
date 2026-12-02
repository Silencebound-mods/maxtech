package dev.silencebound.maxtech.storage.crafting.library;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockConnections;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.storage.crafting.share.LibraryCoreMenu;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkAccess;
import dev.silencebound.maxtech.storage.network.StorageDeviceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The Recipe Library's core: a storage device whose block entity holds the library ({@link LibraryCoreBlockEntity}). It
 * calls Lib's multiblock hooks, keeps its connections in its block state for the connected-texture model, and a click
 * opens its screen (what the library holds, sharing recipes; {@code LibraryCoreMenu}). It drops itself with its library
 * id, creative breaking included while its book holds recipes. No ticker; Lib's block ticks are one-off.
 */
public final class LibraryCoreBlock extends StorageDeviceBlock {
    public static final MapCodec<LibraryCoreBlock> CODEC = simpleCodec(LibraryCoreBlock::new);

    public LibraryCoreBlock(Properties properties) {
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
        return new LibraryCoreBlockEntity(pos, state);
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

    /**
     * Opens the core's screen (its book's size, its memory and the Share row) for a player who may view the network;
     * anyone else gets the library's line above the hotbar.
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof LibraryCoreBlockEntity core) {
            if (player instanceof ServerPlayer server && NetworkAccess.level(player, core).atLeast(AccessLevel.VIEW)) {
                LibraryCoreMenu.open(server, core, getName());
            } else {
                player.displayClientMessage(core.statusLine(), true);
            }
        }
        return InteractionResult.SUCCESS;
    }

    /** A creative player gets no drops, so a core whose book holds recipes drops itself here, like a shulker box. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild
                && level.getBlockEntity(pos) instanceof LibraryCoreBlockEntity core && !core.book().isEmpty()) {
            ItemStack drop = new ItemStack(this);
            drop.applyComponents(core.collectComponents());
            ItemEntity entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, drop);
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
