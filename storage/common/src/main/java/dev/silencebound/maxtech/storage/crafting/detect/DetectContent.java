package dev.silencebound.maxtech.storage.crafting.detect;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.registry.ModContent;

/** Registers auto-detection: the table in code, the index's lifecycle hooks, the payloads and the reason texts. */
public final class DetectContent {
    private DetectContent() {
    }

    /** Called once during mod construction. */
    public static void init() {
        GameRecipeReaders.register();
        Platform.get().lifecycle().onServerStarting(WorkerRecipeIndex::of);
        // Recipes and tags are bound anew together; the index reads its types again then.
        Platform.get().lifecycle().onServerTagsReloaded(WorkerRecipeIndex::reloaded);
        Platform.get().lifecycle().onServerStopped(server -> {
            WorkerRecipeIndex.stopped();
            DetectedRecipes.clearCache();
        });
        DetectPayloads.init();
        ModContent.CONTENT.translation(DetectReason.NO_WORKER.key(), "No worker on the network runs it");
        ModContent.CONTENT.translation(DetectReason.NEEDS_CHEMICALS.key(), "Needs Storage's chemical type");
        ModContent.CONTENT.translation(DetectReason.UNSUPPORTED_INPUT.key(), "An input the network cannot hold");
        ModContent.CONTENT.translation(DetectReason.MISSING.key(), "Recipe missing after a datapack reload");
        ModContent.CONTENT.translation(DetectReason.TOO_MANY_OUTPUTS.key(), "More than 6 outputs; a recipe holds 6");
    }
}
