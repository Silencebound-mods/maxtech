package dev.silencebound.maxtech.lib.shim.saving;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Port only (1.21.1): 26.1's codec-based {@code SavedDataType}, which 1.21.1 lacks (it names saved data by a string and
 * saves through {@code SavedData.save(CompoundTag, Provider)}). Data of such a type extends {@link CodecSavedData},
 * which saves through this type's codec; port/rules/storage_saving.py points {@code storage.computeIfAbsent(TYPE)},
 * {@code get(TYPE)} and {@code set(TYPE, data)} at the static methods here.
 *
 * <p>
 * Loading reads the file's {@code data} through the codec, as 26.1's {@code SavedDataStorage} does. Unlike 26.1, data
 * that could not be read whole (a parse error, with or without a partial result, or a file the storage could not read)
 * never replaces the file silently: the data starts from the partial result or empty, is marked unreadable, and before
 * its first save {@link CodecSavedData} copies the file aside ({@code <name>.dat.broken-<time>}), or refuses to save if
 * that fails (docs/workflow.md, "never drop data on load"). The file is {@code data/<namespace>_<path>
 * .dat} ({@link #fileName}), not 26.1's {@code data/<namespace>/<path>.dat}: 1.21.1 writes into the data folder itself
 * and creates no subfolders. Server thread only, like the storage.
 */
public record SavedDataType<T extends SavedData>(ResourceLocation id, Supplier<T> constructor, Codec<T> codec) {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Where a codec's result that is not a compound tag is kept inside the file's {@code data} compound. */
    static final String VALUE = "port_value";

    /** The name 1.21.1's storage files this data under. */
    public String fileName() {
        return id.getNamespace() + "_" + id.getPath().replace('/', '_');
    }

    /** 1.21.1's factory: new or loaded data, bound to this type so it saves through {@link #codec}. */
    public SavedData.Factory<T> factory() {
        return new SavedData.Factory<>(() -> bind(constructor.get()), this::load);
    }

    private @Nullable T load(CompoundTag data, HolderLookup.Provider registries) {
        Tag saved = data.contains(VALUE) && data.size() == 1 ? data.get(VALUE) : data;
        boolean[] failed = {false};
        T loaded = codec.parse(registries.createSerializationContext(NbtOps.INSTANCE), saved).resultOrPartial(error -> {
            failed[0] = true;
            LOGGER.error("Failed to parse saved data for '{}' ({}.dat): {}", id, fileName(), error);
        }).orElse(null);
        if (loaded == null) {
            return null;
        }
        bind(loaded);
        ((CodecSavedData) loaded).markLoaded();
        if (failed[0]) {
            ((CodecSavedData) loaded).markUnreadable();
        }
        return loaded;
    }

    /**
     * Whether {@code storage} has a file for this type that it could not load (get gave null although the file is
     * there): the storage logged why, or {@link #load} did.
     */
    private boolean fileUnreadable(DimensionDataStorage storage) {
        try {
            storage.readTagFromDisk(fileName(), null, 0);
            return true;
        } catch (FileNotFoundException | NoSuchFileException missing) {
            return false;
        } catch (IOException | RuntimeException corrupt) {
            return true;
        }
    }

    /** Binds {@code data} to this type, so it saves through {@link #codec}; {@return data} */
    public T bind(T data) {
        if (!(data instanceof CodecSavedData codecData)) {
            throw new IllegalArgumentException(
                    data.getClass().getName() + " (saved data " + id + ") must extend CodecSavedData on 1.21.1");
        }
        codecData.bind(this);
        return data;
    }

    /**
     * 26.1's {@code storage.computeIfAbsent(type)}: the loaded data, or new data the storage keeps and saves. It does
     * not know the storage's folder, so it never loads the backup; MaxTech's data goes through {@code LegacySavedData}.
     */
    public static <T extends SavedData> T computeIfAbsent(DimensionDataStorage storage, SavedDataType<T> type) {
        T loaded = storage.get(type.factory(), type.fileName());
        if (loaded != null) {
            return loaded;
        }
        T fresh = type.bind(type.constructor.get());
        if (type.fileUnreadable(storage)) {
            LOGGER.error("Saved data '{}' ({}.dat) could not be loaded; it starts empty and the file is kept aside",
                    type.id, type.fileName());
            ((CodecSavedData) fresh).markUnreadable();
        }
        storage.set(type.fileName(), fresh);
        return fresh;
    }

    /** 26.1's {@code storage.get(type)}: the loaded data, or null when there is none. */
    public static <T extends SavedData> @Nullable T get(DimensionDataStorage storage, SavedDataType<T> type) {
        return storage.get(type.factory(), type.fileName());
    }

    /** 26.1's {@code storage.set(type, data)}: replaces the data and marks it dirty, so it is saved. */
    public static <T extends SavedData> void set(DimensionDataStorage storage, SavedDataType<T> type, T data) {
        storage.set(type.fileName(), type.bind(data));
        data.setDirty();
    }
}
