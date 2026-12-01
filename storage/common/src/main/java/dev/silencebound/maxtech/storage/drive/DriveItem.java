package dev.silencebound.maxtech.storage.drive;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.TooltipIcon;
import dev.silencebound.maxtech.lib.api.text.Tooltips;
import dev.silencebound.maxtech.lib.shim.misc.TypedEntityData;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.storage.priority.StoragePriority;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * The drive's item. A drive broken while holding cells keeps them in vanilla's block entity data (their contents stay
 * in the save data) and its priority, and the tooltip names both (CLAUDE.md: stored state shows on the item). Reads the
 * saved tag only, so it works on the client.
 */
public final class DriveItem extends BlockItem {
    public static final String CELLS_KEY = "tooltip.maxtech_storage.drive.cells";

    public DriveItem(Block block, Properties properties) {
        super(block, properties);
    }

    /** Cells in a drive item's block entity data; 0 without data. */
    public static int cells(ItemStack stack) {
        CustomData data = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        if (data == null) {
            return 0;
        }
        ListTag stacks = Nbt.getListOrEmpty(Nbt.getCompoundOrEmpty(TypedEntityData.copyTagWithoutId(data), "cells"),
                "stacks");
        int count = 0;
        for (Tag entry : stacks) {
            if (entry instanceof CompoundTag compound && compound.contains("id")) {
                count++;
            }
        }
        return count;
    }

    @Override
    @SuppressWarnings("deprecation") // overriding is how items add tooltip lines; only calling it is deprecated
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> portLines, TooltipFlag flag) {
        Consumer<Component> lines = portLines::add;
        super.appendHoverText(stack, context, portLines, flag);
        TooltipBuilder tooltip = Tooltips.builder(AccentTheme.LIB);
        int cells = cells(stack);
        if (cells > 0) {
            tooltip.stat(TooltipIcon.CELLS, Component.translatable(CELLS_KEY, cells));
        }
        StoragePriority priority = priorities(stack);
        if (!priority.isDefault()) {
            tooltip.stat(TooltipIcon.PRIORITY, priority.line());
        }
        tooltip.appendTo(lines);
    }

    /** The priority in a drive item's block entity data; 0 without data. */
    public static int priority(ItemStack stack) {
        CustomData data = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        return data == null ? 0 : Nbt.getIntOr(TypedEntityData.copyTagWithoutId(data), "priority", 0);
    }

    /** The insert and extract priority in a drive item's block entity data; the default without data. */
    public static StoragePriority priorities(ItemStack stack) {
        CustomData data = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        return data == null
                ? new StoragePriority()
                : StoragePriority.of(TypedEntityData.copyTagWithoutId(data), "priority");
    }
}
