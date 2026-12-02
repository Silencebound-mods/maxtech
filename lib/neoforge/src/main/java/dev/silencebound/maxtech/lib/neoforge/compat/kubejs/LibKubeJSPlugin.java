package dev.silencebound.maxtech.lib.neoforge.compat.kubejs;

import dev.latvian.mods.kubejs.plugin.KubeJSPlugin;
import dev.latvian.mods.kubejs.recipe.component.RecipeComponentTypeRegistry;
import dev.latvian.mods.kubejs.recipe.schema.RecipeSchemaRegistry;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeType;

/**
 * Registers Lib's recipe components with KubeJS, so JSON schemas and typing tools can name them, and a
 * {@link MachineRecipeSchemas#machine() schema} for every {@link MachineRecipeType} any mod defined. Listed in Lib's
 * {@code kubejs.plugins.txt}; KubeJS instantiates it, nothing else does.
 */
public final class LibKubeJSPlugin implements KubeJSPlugin {
    @Override
    public void registerRecipeComponents(RecipeComponentTypeRegistry registry) {
        registry.register(MachineRecipeComponents.ITEM_INPUT.type());
        registry.register(MachineRecipeComponents.ITEM_OUTPUT.type());
        registry.register(MachineRecipeComponents.RESOURCE_INPUT.type());
        registry.register(MachineRecipeComponents.RESOURCE_OUTPUT.type());
    }

    @Override
    public void registerRecipeSchemas(RecipeSchemaRegistry registry) {
        for (MachineRecipeType type : MachineRecipeType.all()) {
            registry.register(type.id(), MachineRecipeSchemas.machine());
        }
    }
}
