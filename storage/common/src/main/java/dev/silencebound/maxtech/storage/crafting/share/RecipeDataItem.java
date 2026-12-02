package dev.silencebound.maxtech.storage.crafting.share;

import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * Recipe data (batch D decision 9): carries recipes from one Recipe Library to another. "Copy selected" at a library
 * core writes the player's selected recipes into the item's entry in the world's saved data ({@link RecipeDataStore}),
 * replacing what it held; "Import" adds them to a core's book and leaves the entry as it is, so one item serves any
 * number of copies and imports. The item carries only the entry's id and a summary ({@link RecipeDataRef}).
 */
public final class RecipeDataItem extends Item {
    public RecipeDataItem(Properties properties) {
        super(properties.stacksTo(16));
    }

    /** What {@code stack} carries; empty for a blank item or any other item. */
    public static Optional<RecipeDataRef> ref(ItemStack stack) {
        if (!(stack.getItem() instanceof RecipeDataItem)) {
            return Optional.empty();
        }
        return Optional.ofNullable(stack.get(ModDataComponents.RECIPE_DATA.get()));
    }

    /** Makes {@code stack} carry {@code ref}. */
    public static void write(ItemStack stack, RecipeDataRef ref) {
        stack.set(ModDataComponents.RECIPE_DATA.get(), ref);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        Optional<RecipeDataRef> ref = ref(stack);
        if (ref.isEmpty()) {
            lines.add(Component.translatable(ShareContent.EMPTY_KEY).withStyle(ChatFormatting.GRAY));
            return;
        }
        lines.add(Component.translatable(ShareContent.HOLDS_KEY, InfoFormat.number(ref.get().count()))
                .withStyle(ChatFormatting.GRAY));
        for (Component name : ref.get().preview()) {
            lines.add(Component.literal("  ").append(name).withStyle(ChatFormatting.DARK_GRAY));
        }
        if (ref.get().count() > ref.get().preview().size()) {
            lines.add(Component.literal("  ...").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
