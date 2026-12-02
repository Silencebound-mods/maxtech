package dev.silencebound.maxtech.storage.crafting.share;

import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * Recipe data (batch D decision 9): carries recipes from one Recipe Library to another. "Copy selected" at a library
 * core writes the player's selected recipes onto it, replacing what it held; "Import" adds them to a core's book and
 * leaves the item as it is, so one item serves any number of copies and imports.
 */
public final class RecipeDataItem extends Item {
    public RecipeDataItem(Properties properties) {
        super(properties.stacksTo(16));
    }

    /** The recipes {@code stack} holds; empty for any other item. */
    public static RecipeData data(ItemStack stack) {
        if (!(stack.getItem() instanceof RecipeDataItem)) {
            return RecipeData.EMPTY;
        }
        return stack.getOrDefault(ModDataComponents.RECIPE_DATA.get(), RecipeData.EMPTY);
    }

    /** Replaces what {@code stack} holds with {@code data}. */
    public static void write(ItemStack stack, RecipeData data) {
        if (data.isEmpty()) {
            stack.remove(ModDataComponents.RECIPE_DATA.get());
        } else {
            stack.set(ModDataComponents.RECIPE_DATA.get(), data);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        RecipeData data = data(stack);
        lines.add(data.isEmpty()
                ? Component.translatable(ShareContent.EMPTY_KEY).withStyle(ChatFormatting.GRAY)
                : Component.translatable(ShareContent.HOLDS_KEY, InfoFormat.number(data.size()))
                        .withStyle(ChatFormatting.GRAY));
    }
}
