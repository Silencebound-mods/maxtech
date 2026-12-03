package dev.silencebound.maxtech.storage.neoforge.datagen;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.logic.template.BuiltInTemplates;
import dev.silencebound.maxtech.storage.logic.template.LogicTemplate;
import dev.silencebound.maxtech.storage.logic.controller.LogicTemplateListener;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.tags.TagKey;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import net.neoforged.neoforge.common.data.JsonCodecProvider;

/**
 * The rule templates in Storage's jar ({@code data/maxtech_storage/maxtech_storage/logic_templates/}), from
 * {@link BuiltInTemplates}.
 */
final class LogicTemplateDatagen extends JsonCodecProvider<LogicTemplate<LogicKey>> {
    LogicTemplateDatagen(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, PackOutput.Target.DATA_PACK, LogicTemplateListener.DIRECTORY, PackType.SERVER_DATA,
                LogicTemplateListener.CODEC, registries, MaxtechStorage.MOD_ID,
                new ExistingFileHelper(List.of(), Set.of(), false, null, null));
    }

    @Override
    protected void gather() {
        // "#namespace:path" names an item tag (the For each template's ores), anything else an item.
        Map<String, LogicTemplate<LogicKey>> all = BuiltInTemplates.all(id -> id.startsWith("#")
                ? LogicKey.tag(TagKey.create(Registries.ITEM, ResourceLocation.parse(id.substring(1))))
                : LogicKey.of(ItemKey.of(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)))));
        all.forEach((path, template) -> unconditional(MaxtechStorage.id(path), template));
    }

    @Override
    public String getName() {
        return "Logic rule templates";
    }
}
