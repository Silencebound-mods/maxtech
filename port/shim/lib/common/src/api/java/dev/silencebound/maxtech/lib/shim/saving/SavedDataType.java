package dev.silencebound.maxtech.lib.shim.saving;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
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
 * Port only (1.21.1): 26.1's codec-based {@code SavedDataType}, which 1.21.1 lacks (it names saved data by a string
 * and saves through {@code SavedData.save(CompoundTag, Provider)}). Data of such a type extends
 * {@link CodecSavedData}, which saves through this type's codec; port/rules/storage_saving.py points
 * {@code storage.computeIfAbsent(TYPE)}, {@code get(TYPE)} and {@code set(TYPE, data)} at the static methods here.
 *
 * <p>Loading matches 26.1's {@code SavedDataStorage}: the codec reads the file's {@code data}, a parse error is logged
 * and the partial result kept if there is one, else the data starts empty. The file is {@code data/<namespace>_<path>
 * .dat} ({@link #fileName}), not 26.1's {@code data/<namespace>/<path>.dat}: 1.21.1 writes into the data folder
 * itself and creates no subfolders. Server thread only, like the storage.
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
        T loaded = codec.parse(registries.createSerializationContext(NbtOps.INSTANCE), saved)
                .resultOrPartial(error -> LOGGER.error("Failed to parse saved data for '{}': {}", id, error))
                .orElse(null);
        return loaded == null ? null : bind(loaded);
    }

    T bind(T data) {
        if (!(data instanceof CodecSavedData codecData)) {
            throw new IllegalArgumentException(data.getClass().getName() + " (saved data " + id
                    + ") must extend CodecSavedData on 1.21.1");
        }
        codecData.bind(this);
        return data;
    }

    /** 26.1's {@code storage.computeIfAbsent(type)}: the loaded data, or new data the storage keeps and saves. */
    public static <T extends SavedData> T computeIfAbsent(DimensionDataStorage storage, SavedDataType<T> type) {
        return storage.computeIfAbsent(type.factory(), type.fileName());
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
