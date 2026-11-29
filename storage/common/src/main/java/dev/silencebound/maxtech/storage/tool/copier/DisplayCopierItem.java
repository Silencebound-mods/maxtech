package dev.silencebound.maxtech.storage.tool.copier;

import dev.silencebound.maxtech.storage.display.DisplayCopy;
import dev.silencebound.maxtech.storage.display.DisplayItems;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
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

    // PLATFORM-LEAK: NeoForge's IItemExtension hook; it runs before the display's own use, which would open its screen.
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !(context.getLevel()
                .getBlockEntity(context.getClickedPos()) instanceof DisplayPanelBlockEntity panel)) {
            return InteractionResult.PASS;
        }
        if (!(context.getLevel() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive()) {
            player.sendOverlayMessage(Component.translatable(
                    DisplayCopy.copy(player, panel, stack) ? CopierContent.COPIED_KEY : CopierContent.DENIED_KEY));
        } else if (DisplayCopy.stored(stack) == null) {
            player.sendOverlayMessage(Component.translatable(CopierContent.EMPTY_KEY));
        } else {
            DisplayCopy.Result result = DisplayCopy.paste(player, level, panel, stack);
            player.sendOverlayMessage(result.denied() > 0
                    ? Component.translatable(CopierContent.PARTLY_KEY, result.changed(), result.denied())
                    : Component.translatable(CopierContent.PASTED_KEY, result.changed()));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
            Consumer<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, lines, flag);
        lines.accept(Component.translatable(CopierContent.DESCRIPTION_KEY).withStyle(ChatFormatting.GRAY));
        DisplayItems.appendTooltip(stack, lines);
    }
}
