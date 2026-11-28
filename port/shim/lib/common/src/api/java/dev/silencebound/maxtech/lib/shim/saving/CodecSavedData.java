package dev.silencebound.maxtech.lib.shim.saving;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;
import org.jspecify.annotations.Nullable;

/**
 * Port only (1.21.1): saved data that saves through its {@link SavedDataType}'s codec, as all saved data does in 26.1.
 * port/rules/storage_saving.py makes 26.1's {@code extends SavedData} extend this class. The type binds itself when it
 * creates, loads or sets the data; data saved before that is a bug, and saving it throws rather than write an empty
 * file over the saved one.
 */
public abstract class CodecSavedData extends SavedData {
    private @Nullable SavedDataType<?> type;

    void bind(SavedDataType<?> type) {
        this.type = type;
    }

    @Override
    public final CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        SavedDataType<?> bound = type;
        if (bound == null) {
            throw new IllegalStateException(getClass().getName() + " is saved before its SavedDataType bound it");
        }
        Tag saved = encode(bound, registries);
        if (saved instanceof CompoundTag compound) {
            return compound;
        }
        tag.put(SavedDataType.VALUE, saved);
        return tag;
    }

    @SuppressWarnings("unchecked")
    private <T extends SavedData> Tag encode(SavedDataType<T> bound, HolderLookup.Provider registries) {
        return bound.codec().encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), (T) this)
                .getOrThrow(error -> new IllegalStateException("Can't save " + bound.id() + ": " + error));
    }
}
