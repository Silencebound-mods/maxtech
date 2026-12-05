package dev.silencebound.maxtech.farms.vat;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockConnections;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;

/**
 * A block of a gel vat's cage (FM3 item 7a): clear, with bars on the cage's outer edges only (Lib's connected-texture
 * model and the six connection properties, which Lib keeps). Touching cage blocks form one vat ({@link VatCage}); any
 * of them takes a specimen (a click with one into an empty vat), gives it back (sneaking with an empty hand) and opens
 * the vat's screen (an empty hand otherwise). Registers no ticker; Lib's fills run on block ticks it schedules. Drops
 * itself; the vat's specimen and cards drop when its last block breaks ({@link GelVat#dropContents}), and that block's
 * item keeps the vat's settings.
 */
public final class VatCageBlock extends Block implements EntityBlock {
    private static final MapCodec<VatCageBlock> CODEC = simpleCodec(VatCageBlock::new);
    private static final BiConsumer<ServerPlayer, GelVat> OPEN_SCREEN = VatMenu::open;
    private static volatile BiConsumer<ServerPlayer, GelVat> screenOpener = OPEN_SCREEN;

    public VatCageBlock(Properties properties) {
        super(properties);
        registerDefaultState(MultiblockConnections.withMask(stateDefinition.any(), 0));
    }

    /**
     * Replaces what a use that opens the vat's screen does, or restores it with null: GameTests record the opening
     * instead, since Lib refuses to send a menu's values to a mock player. Server thread.
     */
    @VisibleForTesting
    public static void openScreenWith(@Nullable BiConsumer<ServerPlayer, GelVat> opener) {
        screenOpener = opener == null ? OPEN_SCREEN : opener;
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
    public VatCageBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new VatCageBlockEntity(pos, state);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        // Lib's connection updates change only this block's properties: no new member.
        if (level instanceof ServerLevel server && !oldState.is(this)) {
            VatCage.onPlace(server, pos);
        }
    }

    /** A broken block leaves its vat before its block entity goes, so a broken core hands the vat on. */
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
        if (!(stack.getItem() instanceof SpecimenItem)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        GelVat vat = VatCage.vatAt(level, pos).orElse(null);
        if (vat == null || !vat.specimen().isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!GelVat.accepts(stack)) {
            player.displayClientMessage(Component.translatable("message.maxtech_farms.gel_vat.refused"), true);
            return ItemInteractionResult.SUCCESS;
        }
        // The specimen moves into the vat, in creative too: it is a culture, not a material.
        vat.insert(stack);
        stack.shrink(1);
        // Says at once when the cage is not the size the specimen needs.
        vat.need().ifPresent(need -> player.displayClientMessage(need.text(), true));
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        GelVat vat = VatCage.vatAt(level, pos).orElse(null);
        if (vat == null) {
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

    /**
     * The placing player owns a vat nobody owns yet: research is checked for that player's team. Placing a block into
     * someone else's vat changes nothing. A player's placement runs {@code onPlace} only after this (NeoForge's block
     * snapshots), so the block keeps the placer until its vat forms.
     */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
            ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        if (level.getBlockEntity(pos) instanceof VatCageBlockEntity cage) {
            VatCage.placedWith(server, pos, cage);
        }
        if (!(placer instanceof Player player)) {
            return;
        }
        GelVat vat = VatCage.vatAt(level, pos).orElse(null);
        if (vat != null) {
            if (!vat.ownerRecord().isOwned()) {
                vat.setOwner(GelVat.ownedBy(player.getUUID()));
            }
        } else if (level.getBlockEntity(pos) instanceof VatCageBlockEntity cage) {
            cage.placedBy(player.getUUID());
        }
    }

    /** The block of a vat's last block keeps the vat's filter and rate ({@link VatSettings}). */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof VatCageBlockEntity cage) {
            VatSettings settings = cage.droppedSettings().orElse(null);
            if (settings != null) {
                for (ItemStack drop : drops) {
                    if (drop.is(asItem())) {
                        drop.set(FarmsContent.VAT_SETTINGS.get(), settings);
                        break;
                    }
                }
            }
        }
        return drops;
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
