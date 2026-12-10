package dev.silencebound.maxtech.farms.animal;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * A tool card (FM6 item 2): in a stall row's card slots it unlocks the animal products that name it in the products
 * data map ({@link AnimalProduct#card()}). Cards never wear out (owner 2026-12-10).
 */
public class ToolCardItem extends Item {
    /** The tool a card stands for. */
    public enum Kind {
        SHEARS("shears"), BUCKET("bucket"), BOTTLE("bottle"), BOWL("bowl"), BRUSH("brush");

        private final String id;

        Kind(String id) {
            this.id = id;
        }

        /** The name in item ids ({@code <id>_card}) and lang keys. */
        public String id() {
            return id;
        }
    }

    private final Kind kind;

    public ToolCardItem(Item.Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
    }

    /** The tool this card stands for. */
    public Kind kind() {
        return kind;
    }

    /** The tooltip line's lang key. */
    public static String tooltipKey(Kind kind) {
        return "item.maxtech_farms." + kind.id() + "_card.tooltip";
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(tooltipKey(kind)).withStyle(ChatFormatting.GRAY));
    }
}
