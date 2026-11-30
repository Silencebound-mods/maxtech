package dev.silencebound.maxtech.storage.cell;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import dev.silencebound.maxtech.lib.api.text.TooltipBar;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.TooltipDetail;
import dev.silencebound.maxtech.lib.api.text.TooltipIcon;
import dev.silencebound.maxtech.lib.api.text.TooltipSection;
import dev.silencebound.maxtech.lib.api.text.TooltipState;
import dev.silencebound.maxtech.lib.api.text.Tooltips;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.controller.recovery.CellRecovery;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jspecify.annotations.Nullable;

/**
 * A storage cell (PRD 7.2, the cell builder): one item per casing. The item holds only its {@link CellData}: the parts
 * it is built from, its id and a cache of its stats; the contents live in {@link CellStorage}. Its name carries its
 * type ("Small Item Storage Cell") and its tooltip the bytes used and the kinds held, as of the last time it left a
 * drive or its drive was saved, then (with Shift) a preview of its biggest kinds ({@link CellContents}) and its parts.
 * Held over another cell, it shows the difference in capacity.
 */
public class StorageCellItem extends Item {
    public static final String BYTES_KEY = "tooltip.maxtech_storage.cell.bytes";
    public static final String KINDS_KEY = "tooltip.maxtech_storage.cell.kinds";
    public static final String KEPT_KEY = "tooltip.maxtech_storage.cell.kept";
    public static final String ID_KEY = "tooltip.maxtech_storage.cell.id";
    public static final String MEMORY_KEY = "tooltip.maxtech_storage.cell.memory";
    public static final String ADDONS_KEY = "tooltip.maxtech_storage.cell.addons";
    public static final String BULK_KEY = "tooltip.maxtech_storage.cell.bulk";
    public static final String FILTER_KEY = "tooltip.maxtech_storage.cell.filter";
    public static final String FUZZY_KEY = "tooltip.maxtech_storage.cell.fuzzy";
    public static final String DENY_KEY = "tooltip.maxtech_storage.cell.deny";
    public static final String DENY_FUZZY_KEY = "tooltip.maxtech_storage.cell.deny_fuzzy";

    /** Cells compare with cells: held over another, the tooltip shows the difference in capacity. */
    public static final ResourceLocation COMPARE_GROUP = MaxtechStorage.id("storage_cell");
    /** The compared stat: the capacity in bytes. */
    public static final String CAPACITY_STAT = "bytes";

    private final CellCasing casing;

    public StorageCellItem(Properties properties, CellCasing casing) {
        super(properties.stacksTo(1));
        this.casing = casing;
    }

    /** The cell's casing. */
    public CellCasing casing() {
        return casing;
    }

    /** Burnt, blown up or pricked to death: the contents go to the recovery bin of the cell's network (M7C item 20). */
    @Override
    public void onDestroyed(ItemEntity entity, DamageSource source) {
        super.onDestroyed(entity, source);
        if (entity.level() instanceof ServerLevel level) {
            CellRecovery.lost(level, entity.getItem());
        }
    }

    /** The cell's data; {@code null} for a stack without it (only possible through commands). */
    public static @Nullable CellData data(ItemStack stack) {
        return stack.get(ModDataComponents.CELL.get());
    }

    /** Sets {@code stack}'s content summary, or removes it when {@code contents} is empty. */
    public static void setContents(ItemStack stack, CellContents contents) {
        if (contents.isEmpty()) {
            stack.remove(ModDataComponents.CELL_CONTENTS.get());
        } else {
            stack.set(ModDataComponents.CELL_CONTENTS.get(), contents);
        }
    }

    @Override
    public Component getName(ItemStack stack) {
        CellData data = data(stack);
        Component type = data == null
                ? Component.literal("?")
                : Component.translatable(CellTypes.translationKey(data.type()));
        return Component.translatable(getDescriptionId(), type);
    }

    @Override
    @SuppressWarnings("deprecation") // overriding is how items add tooltip lines; only calling it is deprecated
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> portLines, TooltipFlag flag) {
        Consumer<Component> lines = portLines::add;
        super.appendHoverText(stack, context, portLines, flag);
        CellData data = data(stack);
        if (data == null) {
            return;
        }
        // A cell that was never in a drive has no cached capacity; its parts give it from the server config, which a
        // client in a world has.
        long total = data.totalBytes() > 0
                ? data.totalBytes()
                : StorageServerConfig.loadedOr(() -> data.capacity(casing), 0);
        Object shownTotal = total > 0 ? total : "?";
        TooltipBuilder tooltip = Tooltips.builder(AccentTheme.LIB);
        Component bytes = Component.translatable(BYTES_KEY, data.usedBytes(), shownTotal)
                .withStyle(ChatFormatting.GRAY);
        tooltip.comparesAs(COMPARE_GROUP);
        if (total > 0) {
            tooltip.bar(TooltipBar.STORAGE, bytes, data.usedBytes(), total).compare(CAPACITY_STAT, total);
        } else {
            tooltip.stat(TooltipIcon.BYTES, bytes);
        }
        tooltip.stat(TooltipIcon.KINDS, Component.translatable(KINDS_KEY, data.kinds()).withStyle(ChatFormatting.GRAY));
        if (data.kept() > 0) {
            tooltip.section(TooltipSection.STATE).state(TooltipState.ACTION,
                    Component.translatable(KEPT_KEY, data.kept()));
        }
        CellContents contents = stack.get(ModDataComponents.CELL_CONTENTS.get());
        // The contents and parts are details: the drawn tooltip shows them while Shift is held, text views always.
        if (contents != null && !contents.isEmpty()) {
            tooltip.detail(TooltipDetail.SHIFT,
                    held -> held.section(TooltipSection.CONTENTS).preview(contents.preview(), contents.kinds()));
        }
        tooltip.detail(TooltipDetail.SHIFT, parts -> {
            parts.section(TooltipSection.ABOUT)
                    .line(Component.translatable(MEMORY_KEY, data.memory().size(), casing.memorySlots())
                            .withStyle(ChatFormatting.DARK_GRAY));
            if (casing.bulk()) {
                parts.line(Component.translatable(BULK_KEY).withStyle(ChatFormatting.DARK_GRAY));
            }
            for (Item addon : data.addons()) {
                parts.line(Component.translatable(ADDONS_KEY, Component.translatable(addon.getDescriptionId()))
                        .withStyle(ChatFormatting.DARK_AQUA));
            }
            CellType type = CellTypes.byId(data.type());
            if (type != null) {
                type.noteKey().ifPresent(
                        note -> parts.line(Component.translatable(note).withStyle(ChatFormatting.DARK_GRAY)));
            }
            if ((data.has(CellAddon.PARTITION) || data.has(CellAddon.VOID_OVERFLOW)) && !data.filter().isBlank()) {
                parts.line(Component
                        .translatable(filterKey(data.filter()),
                                data.filter().entries().size() + data.filter().kept().size())
                        .withStyle(ChatFormatting.DARK_AQUA));
            }
        });
        if (flag.isAdvanced() && data.hasId()) {
            tooltip.section(TooltipSection.ABOUT)
                    .line(Component.translatable(ID_KEY, data.id()).withStyle(ChatFormatting.DARK_GRAY));
        }
        tooltip.appendTo(lines);
    }

    /** The tooltip line's key for a filter: allow or deny list, exact or fuzzy. */
    static String filterKey(CellFilter filter) {
        if (filter.deny()) {
            return filter.fuzzy() ? DENY_FUZZY_KEY : DENY_KEY;
        }
        return filter.fuzzy() ? FUZZY_KEY : FILTER_KEY;
    }
}
