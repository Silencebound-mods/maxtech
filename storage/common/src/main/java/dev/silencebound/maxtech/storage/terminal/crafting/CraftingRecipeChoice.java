package dev.silencebound.maxtech.storage.terminal.crafting;

import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import org.jspecify.annotations.Nullable;

/**
 * Which crafting recipe a Storage crafting grid (crafting terminal, crafting tablet) uses when several match its items.
 * Without a {@link Chooser} that is vanilla's first match, or the previous recipe while it still matches. A recipe
 * selector mod (Polymorph, {@code compat.polymorph}) installs a chooser that returns the player's pick. Server thread.
 */
public final class CraftingRecipeChoice {
    private static @Nullable Chooser chooser;

    private CraftingRecipeChoice() {
    }

    /** Picks one of several recipes that match a grid. */
    @FunctionalInterface
    public interface Chooser {
        /**
         * Picks the recipe the grid uses.
         *
         * @param menu
         *            the player's open menu showing the grid, or null when the lookup is not for display (a craft's
         *            remainders)
         * @param matches
         *            every recipe that matches {@code input}, never empty
         * @param previous
         *            the recipe the grid used last, or null
         * @return one of {@code matches}, or empty for none
         */
        Optional<RecipeHolder<CraftingRecipe>> choose(@Nullable AbstractContainerMenu menu, ServerPlayer player,
                CraftingInput input, ServerLevel level, List<RecipeHolder<CraftingRecipe>> matches,
                @Nullable RecipeHolder<CraftingRecipe> previous);
    }

    /** Installs {@code installed}, or the vanilla choice with null. */
    public static void install(@Nullable Chooser installed) {
        chooser = installed;
    }

    /** Whether a chooser is installed. */
    public static boolean installed() {
        return chooser != null;
    }

    /** The recipe for {@code input}: the installed chooser's pick among all matches, else vanilla's choice. */
    public static Optional<RecipeHolder<CraftingRecipe>> find(@Nullable AbstractContainerMenu menu, ServerPlayer player,
            ServerLevel level, CraftingInput input, @Nullable RecipeHolder<CraftingRecipe> previous) {
        Chooser current = chooser;
        if (current == null) {
            return level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level, previous);
        }
        List<RecipeHolder<CraftingRecipe>> matches = level.getServer().getRecipeManager()
                .getRecipesFor(RecipeType.CRAFTING, input, level);
        if (matches.isEmpty()) {
            return Optional.empty();
        }
        return current.choose(menu, player, input, level, matches, previous);
    }
}
