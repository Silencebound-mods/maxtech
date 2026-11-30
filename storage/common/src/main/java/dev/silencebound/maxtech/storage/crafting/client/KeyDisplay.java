package dev.silencebound.maxtech.storage.crafting.client;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.resource.StackKeys;
import dev.silencebound.maxtech.storage.controller.recorder.RecordTexts;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.AmountFormat;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** How the crafting screens draw a key: its item (a fluid as its bucket), its name and amounts. Client only. */
public final class KeyDisplay {
    private KeyDisplay() {
    }

    /** The stack to draw for {@code key}; a fluid without a bucket draws as an empty bucket, other kinds as nothing. */
    public static ItemStack icon(KindKey<?> key) {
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
    public static Component name(KindKey<?> key) {
        return switch (key.key()) {
            case ItemKey item -> item.toStack(1).getHoverName();
            case FluidKey fluid -> StackKeys.toResource(fluid).getHoverName();
            default -> Component.translatable(RecordTexts.UNKNOWN_KEY, key.kindId().toString());
        };
    }

    /** {@code amount} of {@code key} in short form: mB for fluids, a plain count for other kinds. */
    public static String amount(KindKey<?> key, long amount) {
        return StorageKeys.fluid(key) ? AmountFormat.fluid(amount) : AmountFormat.compact(amount);
    }
}
