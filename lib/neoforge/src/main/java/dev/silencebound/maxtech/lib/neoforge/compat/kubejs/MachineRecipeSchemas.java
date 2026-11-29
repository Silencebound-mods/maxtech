package dev.silencebound.maxtech.lib.neoforge.compat.kubejs;

import dev.latvian.mods.kubejs.recipe.schema.RecipeSchema;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipe;
import java.util.List;

/**
 * The KubeJS schema of {@link MachineRecipe}, shared by every type from {@code MachineRecipeType.define}: Lib's plugin
 * registers it for each one, so a mod needs no KubeJS code for its machine recipes. The duration is the one required
 * argument; everything else is set with builder methods named after the JSON field in camel case:
 *
 * <pre>
 * event.recipes.maxtech_farms.mixer(100).energyPerTick(10).inputs('minecraft:bone_meal')
 *     .tankInputs({kind: 'maxtech_lib:fluid', tag: 'c:water', amount: 1000})
 *     .tankOutputs({resource: {kind: 'maxtech_lib:fluid', id: 'maxtech_farms:basic_medium'}, amount: 1000})
 * </pre>
 *
 * The mod's serializer checks the finished recipe against the type's shape like a datapack recipe.
 */
public final class MachineRecipeSchemas {
    private MachineRecipeSchemas() {
    }

    /** A new schema (KubeJS keys are mutable, so one per type). */
    public static RecipeSchema machine() {
        return new RecipeSchema(MachineRecipeKeys.duration("duration"),
                MachineRecipeKeys.energyPerTick("energy_per_tick").optional(0),
                MachineRecipeKeys.itemInputs("inputs").optional(List.of()), MachineRecipeKeys.tankInputs("tank_inputs"),
                MachineRecipeKeys.itemOutputs("outputs").optional(List.of()),
                MachineRecipeKeys.tankOutputs("tank_outputs"), MachineRecipeKeys.optionalString("mode"));
    }
}
