package dev.silencebound.maxtech.storage.shim;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import org.slf4j.Logger;

/**
 * Port only: 26.1's {@code SimpleJsonResourceReloadListener<T>}, which decodes each JSON file of a folder with a codec
 * (NeoForge's load conditions included); 1.21.1's hands the raw JSON over. Same constructor and
 * {@link #scanDirectory} as 26.1's. Reload threads, as any reload listener.
 */
public abstract class CodecJsonReloadListener<T> extends SimplePreparableReloadListener<Map<ResourceLocation, T>> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final Codec<T> codec;
    private final FileToIdConverter lister;

    protected CodecJsonReloadListener(Codec<T> codec, FileToIdConverter lister) {
        this.codec = codec;
        this.lister = lister;
    }

    @Override
    protected Map<ResourceLocation, T> prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, T> result = new HashMap<>();
        scanDirectory(manager, lister, makeConditionalOps(), codec, result);
        return result;
    }

    /**
     * Decodes every file {@code lister} finds into {@code result} by id; a file whose conditions fail is skipped, one
     * that does not decode is logged, a second file for an id throws (as 26.1).
     */
    public static <T> void scanDirectory(ResourceManager manager, FileToIdConverter lister, DynamicOps<JsonElement> ops,
            Codec<T> codec, Map<ResourceLocation, T> result) {
        Codec<Optional<T>> conditional = ConditionalOps.createConditionalCodec(codec);
        for (Map.Entry<ResourceLocation, Resource> entry : lister.listMatchingResources(manager).entrySet()) {
            ResourceLocation location = entry.getKey();
            ResourceLocation id = lister.fileToId(location);
            try (Reader reader = entry.getValue().openAsReader()) {
                conditional.parse(ops, JsonParser.parseReader(reader)).ifSuccess(parsed -> {
                    if (parsed.isEmpty()) {
                        LOGGER.debug("Skipping loading data file '{}' from '{}' as its conditions were not met", id,
                                location);
                    } else if (result.putIfAbsent(id, parsed.get()) != null) {
                        throw new IllegalStateException("Duplicate data file ignored with ID " + id);
                    }
                }).ifError(error -> LOGGER.error("Couldn't parse data file '{}' from '{}': {}", id, location, error));
            } catch (IllegalArgumentException | IOException | JsonParseException e) {
                LOGGER.error("Couldn't parse data file '{}' from '{}'", id, location, e);
            }
        }
    }
}
