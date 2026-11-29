package dev.silencebound.maxtech.storage.shim.models;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

/** 26.1's {@code ItemModelUtils}, the plain model only. */
public final class ItemModelUtils {
    private ItemModelUtils() {
    }

    /** An item drawn with model {@code model}: on 1.21.1 the item's model file, or a child of {@code model}. */
    public static PlainModel plainModel(ResourceLocation model) {
        return new PlainModel(model);
    }

    /** 26.1's plain {@code ItemModel.Unbaked}: the item draws {@code model}. */
    public record PlainModel(ResourceLocation model) {
    }

    /** 26.1's {@code ItemModelOutput}: an item's model definition, written as its {@code models/item} file. */
    @FunctionalInterface
    public interface Output {
        void accept(Item item, PlainModel model);
    }
}
