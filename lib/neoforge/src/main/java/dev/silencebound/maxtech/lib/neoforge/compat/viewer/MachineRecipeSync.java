package dev.silencebound.maxtech.lib.neoforge.compat.viewer;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeViews;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;

/**
 * Sends the recipes of every type registered with {@link MachineRecipeViews} to clients on login and datapack reload,
 * so recipe viewers can show them; the server keeps recipes to itself otherwise. No viewer classes, so it runs on
 * servers without one.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
final class MachineRecipeSync {
    private MachineRecipeSync() {
    }

    @SubscribeEvent
    static void onDatapackSync(OnDatapackSyncEvent event) {
        for (MachineRecipeViews.Entry entry : MachineRecipeViews.entries()) {
            event.sendRecipes(entry.type().recipeType());
        }
    }
}
