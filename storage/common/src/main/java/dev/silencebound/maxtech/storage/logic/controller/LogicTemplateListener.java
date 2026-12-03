package dev.silencebound.maxtech.storage.logic.controller;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.logic.template.LogicTemplate;
import dev.silencebound.maxtech.storage.logic.template.LogicTemplates;
import dev.silencebound.maxtech.storage.shim.CodecJsonReloadListener;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

/**
 * Loads the rule templates from {@code data/<namespace>/maxtech_storage/logic_templates/**.json} into
 * {@link #TEMPLATES} on server start and on {@code /reload}. Read with the server's registries (a graph's items may
 * carry components), through the same scan as vanilla's JSON listeners: a later pack's file replaces the same id, a
 * file whose {@code neoforge:conditions} fail is skipped, and a file that does not parse (an unknown node type or item,
 * a bad field) is logged with its id and left out, so one broken file never stops the others. The loader adds it as a
 * server reload listener.
 */
public final class LogicTemplateListener
        extends
            SimplePreparableReloadListener<Map<ResourceLocation, LogicTemplate<LogicKey>>> {
    /** The folder inside a namespace's data that holds template files. */
    public static final String DIRECTORY = MaxtechStorage.MOD_ID + "/logic_templates";
    /** The listener's key for the loader. */
    public static final ResourceLocation ID = MaxtechStorage.id("logic_templates");
    /** The templates the server loaded. */
    public static final LogicTemplates<LogicKey> TEMPLATES = new LogicTemplates<>(LogicKey.GRAPH_CODEC);
    /** The codec of a template file. */
    public static final Codec<LogicTemplate<LogicKey>> CODEC = TEMPLATES.codec();
    private static final Logger LOGGER = LogUtils.getLogger();

    @Override
    protected Map<ResourceLocation, LogicTemplate<LogicKey>> prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, LogicTemplate<LogicKey>> loaded = new HashMap<>();
        // makeConditionalOps() carries the server's registries and the condition context.
        CodecJsonReloadListener.scanDirectory(manager, FileToIdConverter.json(DIRECTORY), makeConditionalOps(), CODEC,
                loaded);
        return loaded;
    }

    @Override
    protected void apply(Map<ResourceLocation, LogicTemplate<LogicKey>> loaded, ResourceManager manager,
            ProfilerFiller profiler) {
        TEMPLATES.apply(loaded);
        LOGGER.info("Loaded {} logic rule templates", loaded.size());
    }
}
