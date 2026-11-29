package dev.silencebound.maxtech.lib.shim.saving;

import com.mojang.logging.LogUtils;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Port only (1.21.1): saved data that saves through its {@link SavedDataType}'s codec, as all saved data does in 26.1.
 * port/rules/storage_saving.py makes 26.1's {@code extends SavedData} extend this class. The type binds itself when it
 * creates, loads or sets the data; data saved before that is a bug, and saving it throws rather than write an empty
 * file over the saved one.
 *
 * <p>
 * Data its type could not load whole ({@link #markUnreadable}) keeps the file it came from: before its first save the
 * file is copied to {@code <file>.unreadable} (a numbered name when that exists), and while the copy fails the data is
 * not saved at all, so the unreadable file is never replaced without a copy.
 */
public abstract class CodecSavedData extends SavedData {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Suffix of the copy kept of a file its type could not load. */
    static final String UNREADABLE = ".unreadable";

    private @Nullable SavedDataType<?> type;
    private boolean unreadable;

    void bind(SavedDataType<?> type) {
        this.type = type;
    }

    /** The file this data came from could not be loaded whole; keep a copy of it before saving over it. */
    void markUnreadable() {
        unreadable = true;
    }

    /** {@return whether the unreadable file's copy is still to be made; tests read it} */
    boolean keepsUnreadableFile() {
        return unreadable;
    }

    @Override
    public void save(File file, HolderLookup.Provider registries) {
        if (unreadable && isDirty()) {
            if (!keepCopy(file.toPath())) {
                return;
            }
            unreadable = false;
        }
        super.save(file, registries);
    }

    /** Copies {@code file} aside; {@return false when that failed and the file must not be replaced} */
    private boolean keepCopy(Path file) {
        if (!Files.exists(file)) {
            return true;
        }
        Path copy = file.resolveSibling(file.getFileName() + UNREADABLE);
        for (int n = 1; Files.exists(copy); n++) {
            copy = file.resolveSibling(file.getFileName() + UNREADABLE + "." + n);
        }
        try {
            Files.copy(file, copy, StandardCopyOption.COPY_ATTRIBUTES);
            LOGGER.error("Saved data {} could not be loaded; kept it as {} before saving over it", file, copy);
            return true;
        } catch (IOException e) {
            LOGGER.error("Saved data {} could not be loaded nor copied aside; not saving over it", file, e);
            return false;
        }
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
