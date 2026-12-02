package dev.silencebound.maxtech.storage.crafting.detect;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.shim.CodecJsonReloadListener;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

/**
 * Loads the datapack map of auto-detection from {@code data/<namespace>/maxtech_storage/worker_recipe_types/*.json} on
 * server start and on {@code /reload}: each file names blocks and the recipe types they run,
 * {@code {"blocks": ["mymod:kiln"], "recipe_types": ["mymod:firing"]}}. Files naming the same block add up; the result
 * replaces the code table's and compat entries' list for each block it names (an empty {@code recipe_types} switches a
 * block off). A file that does not parse is logged and left out. The loader adds it as a server reload listener.
 */
public final class WorkerRecipeTypesListener extends CodecJsonReloadListener<WorkerRecipeTypesListener.Entry> {
    /** The folder inside a namespace's data that holds the map's files. */
    public static final String DIRECTORY = MaxtechStorage.MOD_ID + "/worker_recipe_types";
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * One file: {@code blocks} run {@code recipeTypes}.
     *
     * @param blocks
     *            block ids, at least one
     * @param recipeTypes
     *            recipe type ids; empty switches detection for the blocks off
     */
    public record Entry(List<ResourceLocation> blocks, List<ResourceLocation> recipeTypes) {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance
                .group(ResourceLocation.CODEC.listOf(1, 256).fieldOf("blocks").forGetter(Entry::blocks),
                        ResourceLocation.CODEC.listOf(0, 64).fieldOf("recipe_types").forGetter(Entry::recipeTypes))
                .apply(instance, Entry::new));
    }

    public WorkerRecipeTypesListener() {
        super(Entry.CODEC, FileToIdConverter.json(DIRECTORY));
    }

    @Override
    protected void apply(Map<ResourceLocation, Entry> loaded, ResourceManager manager, ProfilerFiller profiler) {
        WorkerRecipeTypes.applyPack(byBlock(loaded.values()));
        LOGGER.info("Loaded {} worker recipe type files", loaded.size());
    }

    /** The files' entries by block; types of one block from several files add up, each once. Pure. */
    static Map<ResourceLocation, List<ResourceLocation>> byBlock(Iterable<Entry> entries) {
        Map<ResourceLocation, List<ResourceLocation>> byBlock = new LinkedHashMap<>();
        for (Entry entry : entries) {
            for (ResourceLocation block : entry.blocks()) {
                List<ResourceLocation> types = byBlock.computeIfAbsent(block, key -> new ArrayList<>(2));
                for (ResourceLocation type : entry.recipeTypes()) {
                    if (!types.contains(type)) {
                        types.add(type);
                    }
                }
            }
        }
        return byBlock;
    }
}
