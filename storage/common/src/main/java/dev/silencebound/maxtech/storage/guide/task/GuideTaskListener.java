package dev.silencebound.maxtech.storage.guide.task;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.shim.CodecJsonReloadListener;
import java.util.Map;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

/**
 * Loads the guide tasks from {@code data/<namespace>/maxtech_storage/guide_tasks/**.json} on server start and
 * {@code /reload}. A file that does not parse or fails {@link GuideTask#CODEC}'s checks is logged with its id and left
 * out, so one broken file never stops the others; a file whose {@code neoforge:conditions} fail is skipped. The loader
 * adds it as a server reload listener.
 */
public final class GuideTaskListener extends CodecJsonReloadListener<GuideTask> {
    /** The data folder of task files, inside any namespace. */
    public static final String DIRECTORY = MaxtechStorage.MOD_ID + "/guide_tasks";
    private static final Logger LOGGER = LogUtils.getLogger();

    public GuideTaskListener() {
        super(GuideTask.CODEC, FileToIdConverter.json(DIRECTORY));
    }

    @Override
    protected void apply(Map<ResourceLocation, GuideTask> loaded, ResourceManager manager, ProfilerFiller profiler) {
        GuideTasks.apply(loaded);
        LOGGER.info("Loaded {} guide tasks", GuideTasks.tasks().size());
    }
}
