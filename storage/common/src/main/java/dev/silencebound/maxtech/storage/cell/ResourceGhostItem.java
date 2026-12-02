package dev.silencebound.maxtech.storage.cell;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.terminal.ResourceDescriptions;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What a ghost filter slot holds for a key of a type other than items and fluids (a Mekanism chemical, say): an item
 * that carries the key in {@link CellContent#GHOST_KEY}, saved through {@link StoredKey#CODEC}, so port filters keep
 * their slots as item stacks and an item or fluid entry saves as before. Never obtainable: no recipe, no creative tab,
 * hidden from recipe viewers. Screens draw the type's look over it; its name is the key's.
 */
public final class ResourceGhostItem extends Item {
    public ResourceGhostItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    /** A ghost standing for {@code key}. */
    public static ItemStack of(StoredKey<?> key) {
        ItemStack stack = new ItemStack(CellContent.KIND_GHOST.get());
        stack.set(CellContent.GHOST_KEY.get(), key);
        return stack;
    }

    /** The key {@code stack} stands for if it is a ghost; null for every other stack. */
    public static @Nullable StoredKey<?> key(ItemStack stack) {
        return stack.getItem() instanceof ResourceGhostItem ? stack.get(CellContent.GHOST_KEY.get()) : null;
    }

    @Override
    public Component getName(ItemStack stack) {
        StoredKey<?> key = key(stack);
        return key == null ? super.getName(stack) : ResourceDescriptions.name(key);
    }
}
