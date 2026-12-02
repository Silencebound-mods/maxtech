package dev.silencebound.maxtech.storage.crafting.detect;

import dev.silencebound.maxtech.lib.platform.Platform;

/** Registers auto-detection: the table in code and the index's reload and stop hooks. */
public final class DetectContent {
    private DetectContent() {
    }

    /** Called once during mod construction. */
    public static void init() {
        GameRecipeReaders.register();
        // Recipes and tags are bound anew together; the index reads its types again then.
        Platform.get().lifecycle().onServerTagsReloaded(WorkerRecipeIndex::reloaded);
        Platform.get().lifecycle().onServerStopped(server -> WorkerRecipeIndex.stopped());
    }
}
