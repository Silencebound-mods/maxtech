package dev.silencebound.maxtech.storage.neoforge.datagen;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.guide.task.GuideTask;
import dev.silencebound.maxtech.storage.guide.task.GuideTaskListener;
import dev.silencebound.maxtech.storage.guide.task.StarterTasks;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import net.neoforged.neoforge.common.data.JsonCodecProvider;

/** Storage's starter guide tasks ({@link StarterTasks}) as task files, which packs may replace. */
final class GuideTaskDatagen extends JsonCodecProvider<GuideTask> {
    GuideTaskDatagen(PackOutput output, CompletableFuture<HolderLookup.Provider> registries,
            ExistingFileHelper existingFileHelper) {
        super(output, PackOutput.Target.DATA_PACK, GuideTaskListener.DIRECTORY, PackType.SERVER_DATA, GuideTask.CODEC,
                registries, MaxtechStorage.MOD_ID, existingFileHelper);
    }

    @Override
    protected void gather() {
        for (Map.Entry<ResourceLocation, GuideTask> task : StarterTasks.all().entrySet()) {
            unconditional(task.getKey(), task.getValue());
        }
    }

    @Override
    public String getName() {
        return "Guide tasks";
    }
}
