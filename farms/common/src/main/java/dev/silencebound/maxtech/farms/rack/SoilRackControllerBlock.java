package dev.silencebound.maxtech.farms.rack;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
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
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * The soil rack controller ({@link SoilRackControllerBlockEntity}): one per rack, the rack's one lab tube connection.
 * Registers no ticker. An upgrade card in hand goes into a free upgrade slot, sneaking with an empty hand takes the
 * last card out, and an empty hand opens the rack's screen (A4): on the plot behind the controller, else on the
 * overview. Drops itself with its cards, rate and zones, creative breaking included.
 */
public final class SoilRackControllerBlock extends Block implements EntityBlock {
    private static final MapCodec<SoilRackControllerBlock> CODEC = simpleCodec(SoilRackControllerBlock::new);

    /** The rack's lamp: off while not formed, else mint, amber or grey by its plots ({@link PlotLamp}). */
    public static final EnumProperty<PlotLamp> LAMP = EnumProperty.create("lamp", PlotLamp.class);

    public SoilRackControllerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LAMP, PlotLamp.OFF));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LAMP);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public SoilRackControllerBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SoilRackControllerBlockEntity(pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof VatUpgradeItem)
                || !(level.getBlockEntity(pos) instanceof SoilRackControllerBlockEntity controller)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        if (controller.insertCard(stack) && !player.getAbilities().instabuild) {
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
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof SoilRackControllerBlockEntity controller)) {
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive()) {
            ItemStack card = controller.takeCard();
            if (!card.isEmpty()) {
                player.setItemInHand(InteractionHand.MAIN_HAND, card);
                return InteractionResult.SUCCESS;
            }
        }
        SoilRacks.open(level, pos, hit.getDirection(), player);
        return InteractionResult.SUCCESS;
    }

    /** The placing player owns the rack: research is checked for that player's team. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
            ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof SoilRackControllerBlockEntity controller) {
            if (placer != null) {
                controller.placedFacing(placer.getDirection().getOpposite());
            }
            if (placer instanceof Player player) {
                controller.placedBy(GelVat.ownedBy(player.getUUID()));
            }
        }
    }

    /** The scheduled refresh of the hologram's panel ({@link SoilRackControllerBlockEntity#hologramChanged}). */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof SoilRackControllerBlockEntity controller) {
            controller.refreshHologram();
        }
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean movedByPiston) {
        super.onPlace(state, level, pos, old, movedByPiston);
        if (!old.is(this)) {
            // A second controller joined to a formed rack ends it; the new one looks at its rack when loaded.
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

    /** The loot table's controller, carrying its cards and rate. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof SoilRackControllerBlockEntity c) {
            for (ItemStack drop : drops) {
                if (drop.is(asItem())) {
                    c.writeContents(drop, params.getLevel().registryAccess());
                    break;
                }
            }
        }
        return drops;
    }

    /** A creative player gets no drops, so a controller with cards or settings drops itself here. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild
                && level.getBlockEntity(pos) instanceof SoilRackControllerBlockEntity c && !c.isPristine()) {
            ItemEntity entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    c.toItemStack(level.registryAccess()));
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
