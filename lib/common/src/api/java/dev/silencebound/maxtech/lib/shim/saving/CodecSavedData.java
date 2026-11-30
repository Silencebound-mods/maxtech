package dev.silencebound.maxtech.lib.shim.saving;

import java.nio.file.Path;
import java.io.File;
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
 *
 * <p>
 * Before a save replaces the file, the hook Lib's save layer installs ({@code lib.save.SavedDataFiles}) backs it up, or
 * copies a file that could not be loaded ({@link #markUnreadable}) aside and refuses to save while that copy fails. The
 * flags here only carry that state; the logic is in {@code SavedDataFiles}.
 */
public abstract class CodecSavedData extends SavedData {
    /** Until Lib installs its hook, a file that could not be loaded is never saved over. */
    private static BeforeSave beforeSave = (file, broken) -> !broken;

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

    /** Runs before dirty data replaces {@code file}; {@code broken}: the file could not be loaded. */
    @FunctionalInterface
    public interface BeforeSave {
        /** {@return false when the file must not be replaced} */
        boolean run(Path file, boolean broken);
    }

    /** Sets what runs before a save replaces a file; Lib's save layer calls it once. */
    public static void installBeforeSave(BeforeSave hook) {
        beforeSave = hook;
    }

    @Override
    public void save(File file, HolderLookup.Provider registries) {
        if (isDirty()) {
            if (!beforeSave.run(file.toPath(), unreadable)) {
                return;
            }
            unreadable = false;
        }
        super.save(file, registries);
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
