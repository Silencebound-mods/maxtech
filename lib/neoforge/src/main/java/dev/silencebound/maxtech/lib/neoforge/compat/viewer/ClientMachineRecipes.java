package dev.silencebound.maxtech.lib.neoforge.compat.viewer;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipe;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeType;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeViews;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RecipesReceivedEvent;

/**
 * The machine recipes the server sent this client ({@link MachineRecipeSync}), per registered type. Replaced on each
 * sync, cleared on logout. Client thread.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID, value = Dist.CLIENT)
public final class ClientMachineRecipes {
    private static volatile Map<MachineRecipeType, List<RecipeHolder<MachineRecipe>>> recipes = Map.of();

    private ClientMachineRecipes() {
    }

    /** The recipes of {@code type}; empty before the first sync. */
    public static List<RecipeHolder<MachineRecipe>> of(MachineRecipeType type) {
        return recipes.getOrDefault(type, List.of());
    }

    // Highest priority so the list is current before a recipe viewer reloads on the same event.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onRecipesReceived(RecipesReceivedEvent event) {
        Map<MachineRecipeType, List<RecipeHolder<MachineRecipe>>> received = new HashMap<>();
        for (MachineRecipeViews.Entry entry : MachineRecipeViews.entries()) {
            if (event.getRecipeTypes().contains(entry.type().recipeType())) {
                received.put(entry.type(), List.copyOf(event.getRecipeMap().byType(entry.type().recipeType())));
            }
        }
        recipes = received;
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        recipes = Map.of();
    }
}
