package dev.silencebound.maxtech.storage.crafting.client;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.resource.StackKeys;
import dev.silencebound.maxtech.lib.shim.client.gui.GuiGraphicsExtractor;
import dev.silencebound.maxtech.storage.controller.recorder.RecordTexts;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import dev.silencebound.maxtech.storage.terminal.client.ResourceIcons;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * How the crafting and logic screens draw a key: its item (a fluid as its bucket, another stored kind as its look's
 * sprite), its name and amounts. Client only.
 */
public final class KeyDisplay {
    private KeyDisplay() {
    }

    /** The stack to draw for {@code key}; a fluid without a bucket draws as an empty bucket, other kinds as nothing. */
    public static ItemStack icon(StoredKey<?> key) {
        return switch (key.key()) {
            case ItemKey item -> item.toStack(1);
            case FluidKey fluid -> {
                ItemStack bucket = new ItemStack(fluid.fluid().getBucket());
                yield bucket.isEmpty() ? new ItemStack(Items.BUCKET) : bucket;
            }
            default -> ItemStack.EMPTY;
        };
    }

    /** The name of {@code key}; a key of another kind or an unknown one shows as unknown with its kind id. */
    public static Component name(StoredKey<?> key) {
        return switch (key.key()) {
            case ItemKey item -> item.toStack(1).getHoverName();
            case FluidKey fluid -> StackKeys.toResource(fluid).getHoverName();
            default -> StorageKeys.storable(key)
                    ? ResourceIcons.name(key)
                    : Component.translatable(RecordTexts.UNKNOWN_KEY, key.typeId().toString());
        };
    }

    /** Draws {@code key} as a 16 pixel icon: {@link #icon} for items and fluids, the kind's sprite for other kinds. */
    public static void draw(GuiGraphicsExtractor graphics, StoredKey<?> key, int x, int y) {
        if (StorageKeys.movable(key)) {
            graphics.item(icon(key), x, y);
        } else if (StorageKeys.storable(key)) {
            ResourceIcons.draw(graphics, key, x, y);
        }
    }

    /** {@code amount} of {@code key} in short form: mB for fluids and kinds counted like them, else a plain count. */
    public static String amount(StoredKey<?> key, long amount) {
        return StorageKeys.countsLikeFluid(key.type()) ? AmountFormat.fluid(amount) : AmountFormat.compact(amount);
    }
}
