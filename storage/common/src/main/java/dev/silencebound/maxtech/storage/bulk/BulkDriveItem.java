package dev.silencebound.maxtech.storage.bulk;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.TooltipDetail;
import dev.silencebound.maxtech.lib.api.text.TooltipSection;
import dev.silencebound.maxtech.lib.api.text.TooltipStack;
import dev.silencebound.maxtech.lib.api.text.Tooltips;
import dev.silencebound.maxtech.storage.priority.PriorityControl;
import dev.silencebound.maxtech.storage.priority.StoragePriority;
import dev.silencebound.maxtech.storage.cell.StorageCellItem;
import dev.silencebound.maxtech.storage.research.ResearchTexts;
import dev.silencebound.maxtech.storage.research.ResearchUnlocks;
import dev.silencebound.maxtech.storage.save.KeptValue;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * The bulk drive's item. It carries the drive's contents and priority as components, and the tooltip names both
 * (CLAUDE.md: stored state shows on the item), with Shift as a one-cell preview. Placing it needs
 * {@link BulkContent#UNLOCK} for the placing player's team; without a player it is not checked, as for the subnet
 * controller.
 */
public final class BulkDriveItem extends BlockItem {
    public BulkDriveItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        Player player = context.getPlayer();
        if (player != null && !ResearchUnlocks.isUnlocked(player, BulkContent.UNLOCK)) {
            // A GameTest player has no connection to send the message to.
            if (player instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
                serverPlayer.displayClientMessage(Component.translatable(BulkTexts.NEEDS_RESEARCH,
                        Component.translatable(ResearchTexts.unlockKey(BulkContent.UNLOCK))), true);
            }
            return InteractionResult.FAIL;
        }
        return super.place(context);
    }

    /** The last preview built, for the contents it shows; a hovered tooltip is built every frame. */
    private static volatile @Nullable Preview last;

    // Identity on purpose: a stack's component value is the same object as long as the drive's contents are unchanged.
    @SuppressWarnings("ReferenceEquality")
    private static List<TooltipStack> preview(BulkContents contents) {
        Preview cached = last;
        if (cached != null && cached.contents() == contents) {
            return cached.cells();
        }
        List<TooltipStack> cells = List.of(TooltipStack.item(contents.key().toStack(1), contents.count()));
        last = new Preview(contents, cells);
        return cells;
    }

    private record Preview(BulkContents contents, List<TooltipStack> cells) {
    }

    @Override
    @SuppressWarnings("deprecation") // overriding is how items add tooltip lines; only calling it is deprecated
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> portLines, TooltipFlag flag) {
        Consumer<Component> lines = portLines::add;
        super.appendHoverText(stack, context, portLines, flag);
        KeptValue<BulkContents> contents = stack.get(BulkContent.CONTENTS.get());
        BulkContents readable = contents == null ? null : contents.value();
        if (readable != null) {
            TooltipBuilder tooltip = Tooltips.builder(AccentTheme.LIB).line(BulkTexts.contents(readable));
            List<TooltipStack> cells = preview(readable);
            tooltip.detail(TooltipDetail.SHIFT, held -> held.section(TooltipSection.CONTENTS).preview(cells, 1));
            tooltip.appendTo(lines);
        } else if (contents != null || BulkDriveBlockEntity.keptOnItem(stack)) {
            lines.accept(Component.translatable(StorageCellItem.KEPT_KEY, 1).withStyle(ChatFormatting.GOLD));
        }
        StoragePriority priority = PriorityControl.read(stack, BulkContent.PRIORITY.get());
        if (!priority.isDefault()) {
            lines.accept(BulkTexts.priority(priority.value()));
        }
    }
}
