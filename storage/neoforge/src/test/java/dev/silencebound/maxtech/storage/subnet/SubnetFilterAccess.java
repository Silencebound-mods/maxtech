package dev.silencebound.maxtech.storage.subnet;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import net.minecraft.world.item.ItemStack;

/** A subnet filter for tests in other packages; its constructor is package-private. */
public final class SubnetFilterAccess {
    private SubnetFilterAccess() {
    }

    /** Whether a subnet filter holding {@code stacks} lets {@code key} through. */
    public static boolean allows(StoredKey<?> key, ItemStack... stacks) {
        SubnetFilter filter = new SubnetFilter(() -> {
        });
        for (int i = 0; i < stacks.length; i++) {
            filter.setItem(i, stacks[i]);
        }
        filter.rebuild();
        return filter.allows(key);
    }
}
