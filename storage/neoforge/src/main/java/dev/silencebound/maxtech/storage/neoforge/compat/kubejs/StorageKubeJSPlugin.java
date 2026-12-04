package dev.silencebound.maxtech.storage.neoforge.compat.kubejs;

import dev.latvian.mods.kubejs.event.EventGroupRegistry;
import dev.latvian.mods.kubejs.plugin.KubeJSPlugin;
import dev.latvian.mods.kubejs.recipe.schema.RecipeSchema;
import dev.latvian.mods.kubejs.recipe.schema.RecipeSchemaRegistry;
import dev.latvian.mods.kubejs.script.ScriptManager;
import dev.latvian.mods.kubejs.script.ScriptType;
import dev.silencebound.maxtech.lib.neoforge.compat.kubejs.MachineRecipeKeys;
import dev.silencebound.maxtech.storage.crafting.hooks.CraftingHooks;
import dev.silencebound.maxtech.storage.logic.controller.LogicEvents;
import net.minecraft.resources.ResourceLocation;

/**
 * Storage's KubeJS plugin. Recipes: every Storage machine recipe type gets a schema, so a script writes
 * {@code event.recipes.maxtech_storage.lithograph(outputs, inputs, energyPerTick, duration).mode('print')}; the
 * optional {@code mode} and {@code research} are set with their builder methods, and the recipe serializer validates
 * the result like a datapack recipe. Logic: Storage's {@code notice} and {@code ruleRan} events
 * ({@link StorageLogicKubeEvents}) in Lib's {@code MaxtechLogicEvents} group; script node types are Lib's. Crafting and
 * the Recipe Book: the {@code MaxtechStorageEvents} group ({@link StorageKubeEvents}). Listed in Storage's
 * {@code kubejs.plugins.txt}; KubeJS instantiates it, nothing else does.
 */
public final class StorageKubeJSPlugin implements KubeJSPlugin {
    /**
     * Hands logic notices and rule runs to {@code MaxtechLogicEvents}, crafting jobs and book changes to
     * {@code MaxtechStorageEvents}; runs on both sides as KubeJS loads.
     */
    @Override
    public void init() {
        LogicEvents.setListener(new StorageLogicKubeEvents.Listener());
        CraftingHooks.setListener(new StorageKubeEvents.Listener());
    }

    /** Once the startup scripts ran, their auto-detect mappings are added ({@code registerRecipeMappings}). */
    @Override
    public void afterScriptsLoaded(ScriptManager manager) {
        if (manager.scriptType == ScriptType.STARTUP) {
            StorageKubeEvents.registerRecipeMappings();
        }
    }

    /**
     * Registers Lib's group once more, after loading {@link StorageLogicKubeEvents} adds Storage's handlers to it; the
     * registry keys groups by name, so this is the same group Lib registered.
     */
    @Override
    public void registerEvents(EventGroupRegistry registry) {
        registry.register(StorageLogicKubeEvents.GROUP);
        registry.register(StorageKubeEvents.GROUP);
    }

    @Override
    public void registerRecipeSchemas(RecipeSchemaRegistry registry) {
        for (ResourceLocation id : StorageRecipeSchemas.MACHINE_RECIPES) {
            registry.register(id, machineSchema());
        }
    }

    /** The {@code StorageMachineRecipe} fields; a schema per type, since KubeJS keys are mutable. */
    private static RecipeSchema machineSchema() {
        return new RecipeSchema(MachineRecipeKeys.itemOutputs("outputs"), MachineRecipeKeys.itemInputs("inputs"),
                MachineRecipeKeys.energyPerTick("energy_per_tick"), MachineRecipeKeys.duration("duration"),
                MachineRecipeKeys.optionalString("mode"), MachineRecipeKeys.optionalId("research"));
    }
}
