package dev.silencebound.maxtech.lib.shim.misc;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jspecify.annotations.Nullable;

/**
 * Port only (1.21.1): 26.1's {@code TypedEntityData<BlockEntityType<?>>}, the value of
 * {@code DataComponents.BLOCK_ENTITY_DATA}, is 1.21.1's {@link CustomData} with the type's id under {@code id} (as
 * {@code BlockItem.setBlockEntityData} writes it). port/rules/storage_api.py turns the type into CustomData and
 * {@code TypedEntityData.of}, {@code data.type()} and {@code data.copyTagWithoutId()} into the methods here.
 */
public final class TypedEntityData {
    private TypedEntityData() {
    }

    /** 26.1's {@code TypedEntityData.of(type, tag)}: a copy of {@code tag} with {@code type}'s id. */
    public static CustomData of(BlockEntityType<?> type, CompoundTag tag) {
        CompoundTag data = tag.copy();
        data.remove("id");
        BlockEntity.addEntityType(data, type);
        return CustomData.of(data);
    }

    /** 26.1's {@code type()}: the block entity type the data names, or null when its id names none. */
    public static @Nullable BlockEntityType<?> type(CustomData data) {
        ResourceLocation id = ResourceLocation.tryParse(data.getUnsafe().getString("id"));
        return id == null ? null : BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(id).orElse(null);
    }

    /** 26.1's {@code copyTagWithoutId()}. */
    public static CompoundTag copyTagWithoutId(CustomData data) {
        CompoundTag tag = data.copyTag();
        tag.remove("id");
        return tag;
    }
}
