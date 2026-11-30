package dev.silencebound.maxtech.storage.cell;

import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.storage.terminal.KindDescriptions;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What a ghost filter slot holds for a key of a kind other than items and fluids (a Mekanism chemical, say): an item
 * that carries the key in {@link CellContent#GHOST_KEY}, saved through {@link KindKey#CODEC}, so port filters keep
 * their slots as item stacks and an item or fluid entry saves as before. Never obtainable: no recipe, no creative tab,
 * hidden from recipe viewers. Screens draw the kind's look over it; its name is the key's.
 */
public final class KindGhostItem extends Item {
    public KindGhostItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    /** A ghost standing for {@code key}. */
    public static ItemStack of(KindKey<?> key) {
        ItemStack stack = new ItemStack(CellContent.KIND_GHOST.get());
        stack.set(CellContent.GHOST_KEY.get(), key);
        return stack;
    }

    /** The key {@code stack} stands for if it is a ghost; null for every other stack. */
    public static @Nullable KindKey<?> key(ItemStack stack) {
        return stack.getItem() instanceof KindGhostItem ? stack.get(CellContent.GHOST_KEY.get()) : null;
    }

    @Override
    public Component getName(ItemStack stack) {
        KindKey<?> key = key(stack);
        return key == null ? super.getName(stack) : KindDescriptions.name(key);
    }
}
