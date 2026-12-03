package dev.silencebound.maxtech.storage.sensor;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.lib.logic.reader.PackReader;
import dev.silencebound.maxtech.lib.logic.reader.PackReaders;
import dev.silencebound.maxtech.storage.logic.controller.LogicDataFolders;
import dev.silencebound.maxtech.storage.shim.CodecJsonReloadListener;
import java.util.Map;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

/**
 * Loads the pack readers from {@code data/<namespace>/maxtech_storage/readers/**.json} and
 * {@code data/<namespace>/maxtech_lib/readers/**.json} ({@link LogicDataFolders}: on the same id Storage's folder wins)
 * on server start and on {@code /reload}. A file in a later pack replaces the same file id in an earlier one, as for
 * any data file; a file whose {@code neoforge:conditions} fail is skipped; a file that does not parse is logged with
 * its id and the problem and left out, so one broken file never stops the others. The loader adds it as a server reload
 * listener.
 */
public final class PackReaderListener extends CodecJsonReloadListener<PackReader> {
    /** The folder inside Storage's and Lib's data folder of a namespace that holds reader files. */
    public static final String FOLDER = "readers";
    /** Storage's folder of reader files, where its own readers are written. */
    public static final String DIRECTORY = MaxtechStorage.MOD_ID + "/" + FOLDER;
    /** The listener's key for the loader. */
    public static final ResourceLocation ID = MaxtechStorage.id("pack_readers");
    private static final Logger LOGGER = LogUtils.getLogger();

    public PackReaderListener() {
        super(PackReader.CODEC, FileToIdConverter.json(DIRECTORY));
    }

    @Override
    protected Map<ResourceLocation, PackReader> prepare(ResourceManager manager, ProfilerFiller profiler) {
        return LogicDataFolders.scan(manager, FOLDER, makeConditionalOps(), PackReader.CODEC);
    }

    @Override
    protected void apply(Map<ResourceLocation, PackReader> loaded, ResourceManager manager, ProfilerFiller profiler) {
        PackReaders.apply(loaded);
        LOGGER.info("Loaded {} sensor pack readers", loaded.size());
    }
}
