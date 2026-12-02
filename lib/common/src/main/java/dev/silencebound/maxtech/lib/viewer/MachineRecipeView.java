package dev.silencebound.maxtech.lib.viewer;

import dev.silencebound.maxtech.lib.api.recipe.ItemInput;
import dev.silencebound.maxtech.lib.api.recipe.ItemOutput;
import dev.silencebound.maxtech.lib.api.recipe.ResourceInput;
import dev.silencebound.maxtech.lib.api.recipe.ResourceOutput;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipe;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;

/**
 * What a recipe viewer page shows of a machine recipe, so one page serves Lib's {@link MachineRecipe} and a mod's own
 * recipe class. Immutable.
 *
 * @param inputs
 *            item inputs, catalysts included
 * @param tankInputs
 *            tank inputs
 * @param outputs
 *            item outputs
 * @param tankOutputs
 *            tank outputs
 * @param energyPerTick
 *            MU drawn each tick
 * @param duration
 *            ticks per run
 * @param mode
 *            the mode id the recipe runs in, empty for a machine without modes
 * @param note
 *            one extra full-width line below the others (a research requirement), empty for none
 */
public record MachineRecipeView(List<ItemInput> inputs, List<ResourceInput> tankInputs, List<ItemOutput> outputs,
        List<ResourceOutput> tankOutputs, int energyPerTick, int duration, Optional<String> mode,
        Optional<Component> note) {
    /** The view of a Lib machine recipe, without a note. */
    public static MachineRecipeView of(MachineRecipe recipe) {
        return new MachineRecipeView(recipe.inputs(), recipe.tankInputs(), recipe.outputs(), recipe.tankOutputs(),
                recipe.energyPerTick(), recipe.duration(), recipe.mode(), Optional.empty());
    }
}
