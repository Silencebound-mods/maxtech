package dev.silencebound.maxtech.farms.stall;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.farms.rack.PlotLamp;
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
 * The stall row controller ({@link StallRowControllerBlockEntity}): one per row, the row's one lab tube connection.
 * Registers no ticker; a scheduled tick runs only after the row's fluid overflow or tanks changed. Until the row's
 * screen (FM6 item 3c): an upgrade card, a tool card or empty containers in hand go into their slots, sneaking with an
 * empty hand takes the last item out (empties, then tool cards, then upgrade cards), and an empty hand shows the row's
 * status in the action bar. Drops itself with its contents and settings, creative breaking included.
 */
public final class StallRowControllerBlock extends Block implements EntityBlock {
    private static final MapCodec<StallRowControllerBlock> CODEC = simpleCodec(StallRowControllerBlock::new);

    /** The row's lamp: off while not formed, else mint, amber or grey by its stalls ({@link PlotLamp}). */
    public static final EnumProperty<PlotLamp> LAMP = EnumProperty.create("lamp", PlotLamp.class);

    public StallRowControllerBlock(Properties properties) {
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
    public StallRowControllerBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StallRowControllerBlockEntity(pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        boolean card = stack.getItem() instanceof VatUpgradeItem || stack.getItem() instanceof ToolCardItem;
        if (!(card || stack.is(StallContent.CONTAINERS))
                || !(level.getBlockEntity(pos) instanceof StallRowControllerBlockEntity controller)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        if (stack.getItem() instanceof VatUpgradeItem) {
            if (controller.insertCard(stack) && !player.getAbilities().instabuild) {
                stack.shrink(1);
            }
        } else if (stack.getItem() instanceof ToolCardItem) {
            if (controller.insertToolCard(stack) && !player.getAbilities().instabuild) {
                stack.shrink(1);
            }
        } else {
            int moved = controller.insertEmpties(stack);
            if (!player.getAbilities().instabuild) {
                stack.shrink(moved);
            }
        }
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof StallRowControllerBlockEntity controller)) {
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive()) {
            ItemStack taken = controller.takeLastItem();
            if (!taken.isEmpty()) {
                player.setItemInHand(InteractionHand.MAIN_HAND, taken);
                return InteractionResult.SUCCESS;
            }
        }
        player.displayClientMessage(controller.statusLine(), true);
        return InteractionResult.SUCCESS;
    }

    /** The placing player owns the row: research is checked for that player's team. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
            ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && placer instanceof Player player
                && level.getBlockEntity(pos) instanceof StallRowControllerBlockEntity controller) {
            controller.placedBy(GelVat.ownedBy(player.getUUID()));
        }
        if (!level.isClientSide() && placer != null
                && level.getBlockEntity(pos) instanceof StallRowControllerBlockEntity controller) {
            controller.placedFacing(placer.getDirection().getOpposite());
        }
    }

    /** The scheduled refresh after the row's fluid overflow or tanks changed, or what its hologram shows did. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof StallRowControllerBlockEntity controller) {
            controller.scheduledTick();
        }
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean movedByPiston) {
        super.onPlace(state, level, pos, old, movedByPiston);
        if (!old.is(this)) {
            StallRows.blockChanged(level, pos);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean movedByPiston) {
        super.onRemove(state, level, pos, next, movedByPiston);
        if (!next.is(this)) {
            StallRows.blockChanged(level, pos);
        }
    }

    /** The loot table's controller, carrying its contents and settings. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof StallRowControllerBlockEntity c) {
            for (ItemStack drop : drops) {
                if (drop.is(asItem())) {
                    c.writeContents(drop, params.getLevel().registryAccess());
                    break;
                }
            }
        }
        return drops;
    }

    /** A creative player gets no drops, so a controller with contents or settings drops itself here. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild
                && level.getBlockEntity(pos) instanceof StallRowControllerBlockEntity c && !c.isPristine()) {
            ItemEntity entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    c.toItemStack(level.registryAccess()));
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
