package dev.silencebound.maxtech.storage.storagechest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.TooltipDetail;
import dev.silencebound.maxtech.lib.api.text.TooltipSection;
import dev.silencebound.maxtech.lib.api.text.TooltipStack;
import dev.silencebound.maxtech.lib.api.text.Tooltips;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import dev.silencebound.maxtech.lib.shim.saving.ProblemReporter;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemStacksResourceHandler;
import org.jspecify.annotations.Nullable;

/**
 * The storage chest's item: a chest broken while holding something keeps it in vanilla's block entity data, and the
 * tooltip says how many slots are used (CLAUDE.md: stored state shows on the item) and, with Shift, previews the
 * biggest kinds. Reads the saved tag only, so it works on the client; the preview needs the tooltip's registries and is
 * read once per saved tag, not once per frame.
 */
public final class StorageChestItem extends BlockItem {
    public static final String HOLDS_KEY = "tooltip.maxtech_storage.storage_chest.holds";

    public StorageChestItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    @SuppressWarnings("deprecation") // overriding is how items add tooltip lines; only calling it is deprecated
    public void appendHoverText(ItemStack stack, TooltipContext context, java.util.List<Component> portLines,
            TooltipFlag flag) {
        Consumer<Component> lines = portLines::add;
        super.appendHoverText(stack, context, portLines, flag);
        net.minecraft.world.item.component.CustomData data = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        int used = data == null
                ? 0
                : dev.silencebound.maxtech.lib.shim.saving.Nbt.getIntOr(
                        dev.silencebound.maxtech.lib.shim.misc.TypedEntityData.copyTagWithoutId(data), "used_slots", 0);
        if (used <= 0) {
            return;
        }
        TooltipBuilder tooltip = Tooltips.builder(AccentTheme.LIB)
                .line(Component.translatable(HOLDS_KEY, used, StorageChestBlockEntity.SLOTS));
        HolderLookup.Provider registries = context.registries();
        Preview preview = data == null || registries == null ? null : preview(data, registries);
        if (preview != null) {
            tooltip.detail(TooltipDetail.SHIFT,
                    held -> held.section(TooltipSection.CONTENTS).preview(preview.cells(), preview.kinds()));
        }
        tooltip.appendTo(lines);
    }

    /** The last preview read, for the tag it was read from; a hovered tooltip reads its tag every frame. */
    private static volatile @Nullable Preview last;

    // Identity on purpose: a stack's component value is the same object as long as the chest's contents are unchanged.
    @SuppressWarnings("ReferenceEquality")
    private static Preview preview(net.minecraft.world.item.component.CustomData data,
            HolderLookup.Provider registries) {
        Preview cached = last;
        if (cached != null && cached.data() == data) {
            return cached;
        }
        ItemStacksResourceHandler slots = new ItemStacksResourceHandler(StorageChestBlockEntity.SLOTS);
        slots.deserialize(TagValueInput
                .create(ProblemReporter.DISCARDING, registries,
                        dev.silencebound.maxtech.lib.shim.misc.TypedEntityData.copyTagWithoutId(data))
                .childOrEmpty(StorageChestBlockEntity.ITEMS));
        Map<ItemKey, ItemStack> kinds = new LinkedHashMap<>();
        Map<ItemKey, Long> counts = new LinkedHashMap<>();
        for (ItemStack stack : slots.copyToList()) {
            if (!stack.isEmpty()) {
                ItemKey key = ItemKey.of(stack);
                kinds.putIfAbsent(key, stack.copyWithCount(1));
                counts.merge(key, (long) stack.getCount(), Long::sum);
            }
        }
        List<TooltipStack> cells = new ArrayList<>(kinds.size());
        for (Map.Entry<ItemKey, ItemStack> kind : kinds.entrySet()) {
            cells.add(TooltipStack.item(kind.getValue(), counts.getOrDefault(kind.getKey(), 0L)));
        }
        // Biggest first; equal amounts keep the chest's slot order.
        cells.sort((a, b) -> Long.compare(b.amount(), a.amount()));
        Preview read = new Preview(data, List.copyOf(cells), cells.size());
        last = read;
        return read;
    }

    private record Preview(net.minecraft.world.item.component.CustomData data, List<TooltipStack> cells, int kinds) {
    }
}
