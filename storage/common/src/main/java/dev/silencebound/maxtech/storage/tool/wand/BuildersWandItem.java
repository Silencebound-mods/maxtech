package dev.silencebound.maxtech.storage.tool.wand;

import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.tool.uplink.PocketUplinkItem;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * The network builder's wand (owner 2026-12-01): builds with blocks from its bound network ({@link WandActions}).
 * Sneak-use on a storage controller binds it, sneak-use on another block picks that block, sneak-use in the air steps
 * the mode ({@link WandMode}). In a two-corner mode the first use on a block sets the first corner and the second use
 * acts; the corners are the positions in front of the clicked faces, for replace the clicked blocks. In extend mode a
 * use adds a layer to the clicked surface. Use in the air drops a set first corner, or else undoes the last action.
 */
public final class BuildersWandItem extends Item {
    public BuildersWandItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    /** {@code stack}'s mode; line when never set. */
    public static WandMode mode(ItemStack stack) {
        return stack.getOrDefault(WandContent.MODE.get(), WandMode.LINE);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack wand = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer) {
            if (player.isSecondaryUseActive()) {
                WandMode mode = mode(wand).next();
                wand.set(WandContent.MODE.get(), mode);
                wand.remove(WandContent.CORNER.get());
                PocketUplinkItem.tell(serverPlayer, Component.translatable(WandContent.MODE_SET_KEY,
                        Component.translatable(WandContent.modeKey(mode))));
            } else if (wand.has(WandContent.CORNER.get())) {
                wand.remove(WandContent.CORNER.get());
                PocketUplinkItem.tell(serverPlayer, Component.translatable(WandContent.CORNER_CLEARED_KEY));
            } else {
                PocketUplinkItem.tell(serverPlayer, message(WandActions.undo(serverPlayer, wand), wand, true));
            }
        }
        return InteractionResultHolder.sidedSuccess(wand, level.isClientSide());
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        Level level = context.getLevel();
        BlockPos clicked = context.getClickedPos();
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel server)) {
            return InteractionResult.SUCCESS;
        }
        ItemStack wand = context.getItemInHand();
        if (player.isSecondaryUseActive()) {
            if (level.getBlockEntity(clicked) instanceof ControllerBlockEntity) {
                PocketUplinkItem.bind(context);
            } else {
                pick(serverPlayer, wand, level.getBlockState(clicked).getBlock());
            }
            return InteractionResult.SUCCESS;
        }
        WandMode mode = mode(wand);
        if (mode == WandMode.EXTEND) {
            PocketUplinkItem.tell(serverPlayer,
                    message(WandActions.extend(serverPlayer, wand, clicked, context.getClickedFace()), wand, false));
            return InteractionResult.SUCCESS;
        }
        BlockPos target = corner(mode, level, clicked, context.getClickedFace());
        GlobalPos first = wand.get(WandContent.CORNER.get());
        if (first == null || !first.dimension().equals(server.dimension())) {
            wand.set(WandContent.CORNER.get(), GlobalPos.of(server.dimension(), target));
            PocketUplinkItem.tell(serverPlayer,
                    Component.translatable(WandContent.CORNER_SET_KEY, target.getX(), target.getY(), target.getZ()));
            return InteractionResult.SUCCESS;
        }
        WandActions.Result result = mode == WandMode.REPLACE
                ? WandActions.replace(serverPlayer, wand, first.pos(), target, context.getClickedFace())
                : WandActions.build(serverPlayer, wand, mode, first.pos(), target, context.getClickedFace());
        if (result.outcome() != WandActions.Outcome.TOO_LARGE && result.outcome() != WandActions.Outcome.NO_NETWORK
                && result.outcome() != WandActions.Outcome.NO_BLOCK) {
            wand.remove(WandContent.CORNER.get());
        }
        PocketUplinkItem.tell(serverPlayer, message(result, wand, false));
        return InteractionResult.SUCCESS;
    }

    /**
     * The corner a click on {@code face} of {@code clicked} sets in {@code mode}: the clicked block for replace and for
     * a replaceable block (grass, snow), else the position in front of the face. Shared with the client's preview.
     */
    public static BlockPos corner(WandMode mode, Level level, BlockPos clicked, Direction face) {
        return mode == WandMode.REPLACE || level.getBlockState(clicked).canBeReplaced()
                ? clicked
                : clicked.relative(face);
    }

    private static void pick(ServerPlayer player, ItemStack wand, Block block) {
        Component name = block.getName();
        if (!WandActions.buildable(block)) {
            PocketUplinkItem.tell(player, Component.translatable(WandContent.BLOCK_REFUSED_KEY, name));
            return;
        }
        wand.set(WandContent.BLOCK.get(), block);
        PocketUplinkItem.tell(player, Component.translatable(WandContent.BLOCK_SET_KEY, name));
    }

    /** The action bar line for {@code result}. */
    static Component message(WandActions.Result result, ItemStack wand, boolean undo) {
        if (undo && (result.outcome() == WandActions.Outcome.DONE || result.outcome() == WandActions.Outcome.SKIPPED)) {
            return Component.translatable(WandContent.UNDONE_KEY, result.done(), result.restored(), result.skipped());
        }
        Component done = Component.translatable(
                mode(wand) == WandMode.REPLACE ? WandContent.REPLACED_KEY : WandContent.PLACED_KEY, result.done());
        return switch (result.outcome()) {
            case DONE -> done;
            case SKIPPED -> Component.translatable(WandContent.SKIPPED_KEY, done, result.skipped());
            case SHORT -> Component.translatable(WandContent.SHORT_KEY, done);
            case FULL -> Component.translatable(WandContent.FULL_KEY, done);
            case TOO_LARGE -> Component.translatable(WandContent.TOO_LARGE_KEY, result.size(), WandActions.maxBlocks());
            case NO_NETWORK -> Component.translatable(WandContent.NO_NETWORK_KEY);
            case NO_BLOCK -> Component.translatable(WandContent.NO_BLOCK_KEY);
            case NOTHING -> Component.translatable(WandContent.NOTHING_TO_UNDO_KEY);
            case OTHER_LEVEL -> Component.translatable(WandContent.OTHER_LEVEL_KEY);
        };
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> portLines, TooltipFlag flag) {
        Consumer<Component> lines = portLines::add;
        super.appendHoverText(stack, context, portLines, flag);
        lines.accept(Component.translatable(WandContent.DESCRIPTION_KEY).withStyle(ChatFormatting.GRAY));
        PocketUplinkItem.appendLink(stack, lines);
        lines.accept(
                Component.translatable(WandContent.MODE_KEY, Component.translatable(WandContent.modeKey(mode(stack))))
                        .withStyle(ChatFormatting.GRAY));
        Block block = stack.get(WandContent.BLOCK.get());
        lines.accept((block == null
                ? Component.translatable(WandContent.NO_BLOCK_TOOLTIP_KEY)
                : Component.translatable(WandContent.BLOCK_KEY, block.getName())).withStyle(ChatFormatting.GRAY));
        GlobalPos corner = stack.get(WandContent.CORNER.get());
        if (corner != null) {
            lines.accept(Component
                    .translatable(WandContent.CORNER_KEY, corner.pos().getX(), corner.pos().getY(), corner.pos().getZ())
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}
