package dev.silencebound.maxtech.storage.neoforge.compat.polymorph;

import com.illusivesoulworks.polymorph.api.PolymorphApi;
import dev.silencebound.maxtech.storage.terminal.crafting.CraftingRecipeChoice;
import net.minecraft.world.item.crafting.RecipeType;

/** Hands the choice among matching crafting recipes to Polymorph, which keeps each player's pick. */
final class PolymorphChooser {
    private PolymorphChooser() {
    }

    static void install() {
        CraftingRecipeChoice.install((menu, player, input, level, matches, previous) -> PolymorphApi.getInstance()
                .getRecipeManager().getPlayerRecipe(menu, RecipeType.CRAFTING, input, level, player, matches));
    }
}
