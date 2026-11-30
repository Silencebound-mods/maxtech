package dev.silencebound.maxtech.lib.shim.saving;

import java.nio.file.Path;
import java.io.File;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;
import org.jspecify.annotations.Nullable;

/**
 * Port only (1.21.1): saved data that saves through its {@link SavedDataType}'s codec, as all saved data does in 26.1.
 * port/rules/storage_saving.py makes 26.1's {@code extends SavedData} extend this class. The type binds itself when it
 * creates, loads or sets the data; data saved before that is a bug, and saving it throws rather than write an empty
 * file over the saved one.
 *
 * <p>
 * Saves go through the {@link Writer} Lib's save layer installs ({@code lib.save.SavedDataFiles}), which backs the file
 * up or copies a file that could not be loaded ({@link #markUnreadable}) aside before writing it. The flags here only
 * carry that state; the logic is in {@code SavedDataFiles}.
 */
public abstract class CodecSavedData extends SavedData {
    private static @Nullable Writer writer;

    private @Nullable SavedDataType<?> type;
    private boolean unreadable;
    private boolean unchecked;

    void bind(SavedDataType<?> type) {
        this.type = type;
    }

    /** The file this data is saved to could not be loaded whole; keep a copy of it before saving over it. */
    public void markUnreadable() {
        unreadable = true;
    }

    /** {@return whether the copy of the file that could not be loaded is still to be made} */
    public boolean keepsUnreadableFile() {
        return unreadable;
    }

    /** Loaded from a file, and {@code SavedDataFiles} has not yet decided whether to use it or the backup. */
    void markLoaded() {
        unchecked = true;
    }

    /** {@return whether this data was loaded and not yet checked by {@code SavedDataFiles}} */
    public boolean loadedUnchecked() {
        return unchecked;
    }

    /** {@code SavedDataFiles} has checked this data. */
    public void markChecked() {
        unchecked = false;
    }

    /** Writes a saved data file: Lib's save layer, {@code SavedDataFiles}. */
    @FunctionalInterface
    public interface Writer {
        /**
         * Writes {@code fileTag} (the whole file, a copy nothing else holds) to {@code file}; {@code broken}: the file
         * there could not be loaded.
         */
        void write(Path file, CompoundTag fileTag, boolean broken);
    }

    /** Sets the writer every save goes through; Lib's save layer calls it once. */
    public static void installWriter(Writer hook) {
        writer = hook;
    }

    /** 1.21.1's save, as the patched {@code SavedData.save} builds the file, handed to the installed {@link Writer}. */
    @Override
    public void save(File file, HolderLookup.Provider registries) {
        if (!isDirty()) {
            return;
        }
        Writer installed = writer;
        if (installed == null) {
            // without Lib's writer a file that could not be loaded is never saved over
            if (!unreadable) {
                super.save(file, registries);
            }
            return;
        }
        CompoundTag fileTag = new CompoundTag();
        fileTag.put("data", save(new CompoundTag(), registries));
        NbtUtils.addCurrentDataVersion(fileTag);
        installed.write(file.toPath(), fileTag.copy(), unreadable);
        unreadable = false;
        setDirty(false);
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
