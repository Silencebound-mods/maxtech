package dev.silencebound.maxtech.farms.vat;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * The gel vat's controller (owner 2026-12-06): a flush screen with the specimen's mob and a status light, the vat's
 * core ({@link VatCage}). It must sit at the lower centre block of one side of the vat's box, its screen facing out of
 * that side ({@link #FACING}, towards the player who places it); that is the side the vat faces and its mob looks at.
 * One per vat: a box without one is no vat, and two in one box stop both. Holds the vat's filter and rate and drops
 * with them ({@link VatSettings}); the specimen and cards drop where it breaks. Takes specimens and opens the screen
 * like a cage block. Registers no ticker.
 */
public final class VatControllerBlock extends Block implements EntityBlock {
    /** The way the screen faces: out of the side of the box the controller sits in. */
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** Lang key of the item's tooltip line saying where the controller goes. */
    public static final String PLACE_HINT_KEY = "block.maxtech_farms.vat_controller.hint";
    /** Lang key of the item's tooltip line for an item that keeps a vat's filter and rate. */
    public static final String SETTINGS_HINT_KEY = "block.maxtech_farms.vat_controller.settings";
    private static final MapCodec<VatControllerBlock> CODEC = simpleCodec(VatControllerBlock::new);

    public VatControllerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    /** The screen faces the player who places it, like a furnace's front. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public VatControllerBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new VatControllerBlockEntity(pos, state);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level instanceof ServerLevel server) {
            if (!oldState.is(this)) {
                VatCage.controllerPlaced(server, pos);
            } else if (oldState.getValue(FACING) != state.getValue(FACING)) {
                VatCage.controllerTurned(server, pos);
            }
        }
    }

    /** The vat's redstone control reads the signal at the controller (owner 2026-12-08). */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos from,
            boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbor, from, movedByPiston);
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof VatControllerBlockEntity controller) {
            GelVat vat = controller.coreVat().orElse(null);
            if (vat != null && vat.isAlive()) {
                vat.redstone().neighbourChanged(level, pos);
            }
        }
    }

    /** The vat drops its specimen and cards here before Lib hears of the break, while it is still this block's. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (level instanceof ServerLevel server && !newState.is(this)) {
            if (level.getBlockEntity(pos) instanceof VatControllerBlockEntity controller) {
                controller.broken(server);
            }
            VatCage.controllerRemoved(server, pos);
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
        return VatCage.useItemOn(stack, level, pos, player);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        return VatCage.useWithoutItem(level, pos, player);
    }

    /**
     * The placing player owns the new vat: research is checked for that player's team. A player's placement runs
     * {@code onPlace} only after this (NeoForge's block snapshots), so the block keeps the placer until its vat exists.
     */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
            ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!(level instanceof ServerLevel)
                || !(level.getBlockEntity(pos) instanceof VatControllerBlockEntity entity)) {
            return;
        }
        if (placer instanceof Player player) {
            entity.placedBy(player.getUUID());
        }
        GelVat vat = entity.coreVat().orElse(null);
        if (vat != null) {
            entity.claim(vat);
        }
    }

    /** The controller's item keeps its vat's filter and rate ({@link VatSettings}). */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof VatControllerBlockEntity entity) {
            VatSettings settings = entity.droppedSettings().orElse(null);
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

    /** Where the controller goes, and whether the item keeps a vat's settings. */
    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
            TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable(PLACE_HINT_KEY).withStyle(ChatFormatting.GRAY));
        if (stack.has(FarmsContent.VAT_SETTINGS.get())) {
            tooltip.add(Component.translatable(SETTINGS_HINT_KEY).withStyle(ChatFormatting.GRAY));
        }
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
