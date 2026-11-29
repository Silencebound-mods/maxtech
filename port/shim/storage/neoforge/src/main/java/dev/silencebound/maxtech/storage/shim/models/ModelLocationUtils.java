package dev.silencebound.maxtech.storage.shim.models;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/** 26.1's {@code ModelLocationUtils}: {@code <namespace>:block/<path>} and {@code item/<path>} model ids. */
public final class ModelLocationUtils {
    private ModelLocationUtils() {
    }

    public static ResourceLocation getModelLocation(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).withPrefix("block/");
    }

    public static ResourceLocation getModelLocation(Block block, String suffix) {
        return BuiltInRegistries.BLOCK.getKey(block).withPath(path -> "block/" + path + suffix);
    }

    public static ResourceLocation getModelLocation(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).withPrefix("item/");
    }
}
