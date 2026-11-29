package dev.silencebound.maxtech.storage.tool.copier;

import dev.silencebound.maxtech.storage.display.DisplayCopy;
import dev.silencebound.maxtech.storage.display.DisplayItems;
import dev.silencebound.maxtech.storage.display.DisplayPick;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.network.NetworkAccess;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

/**
 * The display copier (display second round): sneak-use on a display copies its settings into the tool, plain use on a
 * display pastes them onto the whole wall it belongs to, all the screens of a wall cut by the size limit included. The
 * server checks full access to every panel it changes and says how many it left alone. Used elsewhere it does nothing.
 */
public final class DisplayCopierItem extends Item {
    public DisplayCopierItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    /** Sneak-use in the air starts or ends the pick mode (see the class comment). */
    @Override
    public net.minecraft.world.InteractionResultHolder<net.minecraft.world.item.ItemStack> use(Level level,
            Player player, InteractionHand hand) {
        return new net.minecraft.world.InteractionResultHolder<>(portUse(level, player), player.getItemInHand(hand));
    }

    private InteractionResult portUse(Level level, Player player) {
        if (!player.isSecondaryUseActive()) {
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel) {
            player.displayClientMessage(Component.translatable(DisplayPickState.toggle(player, level.getGameTime())
                    ? CopierContent.PICK_ON_KEY
                    : CopierContent.PICK_OFF_KEY), true);
        }
        return InteractionResult.SUCCESS;
    }

    // PLATFORM-LEAK: NeoForge's IItemExtension hook; it runs before the display's own use, which would open its screen.
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        Level world = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (!(world instanceof ServerLevel level)) {
            // The client cannot tell the pick mode; the server decides, and a display click is ours either way.
            return world.getBlockEntity(pos) instanceof DisplayPanelBlockEntity
                    ? InteractionResult.SUCCESS
                    : InteractionResult.PASS;
        }
        boolean picking = !player.isSecondaryUseActive() && DisplayPickState.active(player, level.getGameTime());
        if (picking) {
            return pick(level, player, pos);
        }
        if (!(level.getBlockEntity(pos) instanceof DisplayPanelBlockEntity panel)) {
            return InteractionResult.PASS;
        }
        if (player.isSecondaryUseActive()) {
            player.displayClientMessage(Component.translatable(
                    DisplayCopy.copy(player, panel, stack) ? CopierContent.COPIED_KEY : CopierContent.DENIED_KEY),
                    true);
        } else if (DisplayCopy.stored(stack) == null) {
            player.displayClientMessage(Component.translatable(CopierContent.EMPTY_KEY), true);
        } else {
            DisplayCopy.Result result = DisplayCopy.paste(player, level, panel, stack);
            player.displayClientMessage(result.denied() > 0
                    ? Component.translatable(CopierContent.PARTLY_KEY, result.changed(), result.denied())
                    : Component.translatable(CopierContent.PASTED_KEY, result.changed()), true);
        }
        return InteractionResult.SUCCESS;
    }

    /** One click in the pick mode: a display is chosen, any other block is what the chosen display then shows. */
    private static InteractionResult pick(ServerLevel level, Player player, BlockPos pos) {
        long time = level.getGameTime();
        if (level.getBlockEntity(pos) instanceof DisplayPanelBlockEntity panel) {
            if (!NetworkAccess.canConfigure(player, panel) || !DisplayPick.mayUse(level, player, pos)) {
                player.displayClientMessage(Component.translatable(CopierContent.DENIED_KEY), true);
            } else {
                DisplayPickState.select(player, pos, level.dimension(), time);
                player.displayClientMessage(Component.translatable(CopierContent.PICK_DISPLAY_KEY), true);
            }
            return InteractionResult.SUCCESS;
        }
        BlockPos chosen = DisplayPickState.selected(player, level.dimension());
        if (chosen == null || !(level.getBlockEntity(chosen) instanceof DisplayPanelBlockEntity display)) {
            player.displayClientMessage(Component.translatable(CopierContent.PICK_FIRST_KEY), true);
            return InteractionResult.SUCCESS;
        }
        // The display is checked again: it may have changed hands or been broken since it was chosen.
        if (!NetworkAccess.canConfigure(player, display) || !DisplayPick.mayUse(level, player, chosen)
                || !DisplayPick.mayUse(level, player, pos)) {
            player.displayClientMessage(Component.translatable(CopierContent.DENIED_KEY), true);
        } else if (!DisplayPick.inRange(display, pos)) {
            player.displayClientMessage(Component.translatable(CopierContent.PICK_FAR_KEY), true);
        } else {
            DisplaySettings settings = DisplayPick.resolve(level, display, pos);
            if (settings == null) {
                player.displayClientMessage(Component.translatable(CopierContent.PICK_NOTHING_KEY), true);
            } else {
                display.applyToWall(settings);
                DisplayPickState.end(player);
                player.displayClientMessage(Component.translatable(CopierContent.PICK_DONE_KEY,
                        Component.translatable(settings.source().translationKey())), true);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, java.util.List<Component> portLines,
            TooltipFlag flag) {
        Consumer<Component> lines = portLines::add;
        super.appendHoverText(stack, context, portLines, flag);
        lines.accept(Component.translatable(CopierContent.DESCRIPTION_KEY).withStyle(ChatFormatting.GRAY));
        DisplayItems.appendTooltip(stack, lines);
    }
}
