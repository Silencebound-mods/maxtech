package dev.silencebound.maxtech.storage.logic.controller;

import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.shim.CodecJsonReloadListener;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;

/**
 * The two data folders the logic files load from: Storage's ({@code data/<namespace>/maxtech_storage/<folder>}, the one
 * packs have used so far) and Lib's ({@code data/<namespace>/maxtech_lib/<folder>}), since the logic engine moved into
 * Lib. Both load; when both hold a file with the same id, Storage's folder wins and the clash is logged as a warning,
 * once per file per game session (not again on every reload), so packs written for Storage keep behaving as before.
 * Reload threads, as any reload listener.
 */
public final class LogicDataFolders {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Clashes already logged, as {@code folder/id}. */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private LogicDataFolders() {
    }

    /**
     * Decodes every file in both folders named {@code folder} (as {@link CodecJsonReloadListener#scanDirectory}: failed
     * conditions skip a file, a broken file is logged and left out) and merges them by id, Storage's folder winning.
     */
    public static <T> Map<ResourceLocation, T> scan(ResourceManager manager, String folder, DynamicOps<JsonElement> ops,
            Codec<T> codec) {
        Map<ResourceLocation, T> lib = new HashMap<>();
        CodecJsonReloadListener.scanDirectory(manager, FileToIdConverter.json(MaxtechLib.MOD_ID + "/" + folder), ops,
                codec, lib);
        Map<ResourceLocation, T> storage = new HashMap<>();
        CodecJsonReloadListener.scanDirectory(manager, FileToIdConverter.json(MaxtechStorage.MOD_ID + "/" + folder),
                ops, codec, storage);
        return merge(lib, storage, id -> {
            if (firstClash(folder, id)) {
                LOGGER.warn("Data file {} is in both {}/{} and {}/{}; using {}'s", id, MaxtechStorage.MOD_ID, folder,
                        MaxtechLib.MOD_ID, folder, MaxtechStorage.MOD_ID);
            }
        });
    }

    /** Whether the clash of {@code id} in {@code folder} is new this game session, so it is logged. */
    static boolean firstClash(String folder, ResourceLocation id) {
        return WARNED.add(folder + "/" + id);
    }

    /** {@code lib} with {@code storage} put over it; {@code clash} hears each id both hold. */
    static <T> Map<ResourceLocation, T> merge(Map<ResourceLocation, T> lib, Map<ResourceLocation, T> storage,
            Consumer<ResourceLocation> clash) {
        Map<ResourceLocation, T> merged = new HashMap<>(lib);
        for (Map.Entry<ResourceLocation, T> entry : storage.entrySet()) {
            if (merged.put(entry.getKey(), entry.getValue()) != null) {
                clash.accept(entry.getKey());
            }
        }
        return merged;
    }
}
