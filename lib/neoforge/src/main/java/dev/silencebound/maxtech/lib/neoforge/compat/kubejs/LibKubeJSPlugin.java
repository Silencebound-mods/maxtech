package dev.silencebound.maxtech.lib.neoforge.compat.kubejs;

import dev.latvian.mods.kubejs.client.LangKubeEvent;
import dev.latvian.mods.kubejs.event.EventGroupRegistry;
import dev.latvian.mods.kubejs.plugin.KubeJSPlugin;
import dev.latvian.mods.kubejs.recipe.component.RecipeComponentTypeRegistry;
import dev.latvian.mods.kubejs.recipe.schema.RecipeSchemaRegistry;
import dev.latvian.mods.kubejs.script.ScriptManager;
import dev.latvian.mods.kubejs.script.ScriptType;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeType;
import dev.silencebound.maxtech.lib.logic.ScriptNodes;
import dev.silencebound.maxtech.lib.research.ResearchEvents;
import java.util.Map;

/**
 * Registers Lib's recipe components with KubeJS, so JSON schemas and typing tools can name them, and a
 * {@link MachineRecipeSchemas#machine() schema} for every {@link MachineRecipeType} any mod defined. Logic: the
 * {@code MaxtechLogicEvents} group ({@link LogicKubeEvents}) with the script node types every logic host runs. Listed
 * in Lib's {@code kubejs.plugins.txt}; KubeJS instantiates it, nothing else does. Research: the
 * {@code MaxtechLibEvents} group ({@link LibKubeEvents}, {@code researchCompleted}).
 */
public final class LibKubeJSPlugin implements KubeJSPlugin {
    /** Hands research completions to {@code MaxtechLibEvents}; runs on both sides as KubeJS loads. */
    @Override
    public void init() {
        ResearchEvents.addListener(LibKubeEvents::researchCompleted);
    }

    @Override
    public void registerEvents(EventGroupRegistry registry) {
        registry.register(LogicKubeEvents.GROUP);
        registry.register(LibKubeEvents.GROUP);
    }

    /** Once the startup scripts ran, their logic node types are registered ({@code registerNodeTypes}). */
    @Override
    public void afterScriptsLoaded(ScriptManager manager) {
        if (manager.scriptType == ScriptType.STARTUP) {
            LogicKubeEvents.registerNodeTypes();
        }
    }

    /** The English texts of script node types, so their names and sentences show without a lang file. */
    @Override
    public void generateLang(LangKubeEvent event) {
        for (Map.Entry<String, String> text : ScriptNodes.english().entrySet()) {
            event.add(MaxtechLib.MOD_ID, text.getKey(), text.getValue());
        }
    }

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
