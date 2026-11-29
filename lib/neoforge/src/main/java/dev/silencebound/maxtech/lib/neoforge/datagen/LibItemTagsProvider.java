package dev.silencebound.maxtech.lib.neoforge.datagen;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.tool.ToolTags;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.ItemTagsProvider;
import net.minecraft.data.tags.TagsProvider;
import net.neoforged.neoforge.common.data.ExistingFileHelper;

/**
 * The tool tag Lib's wrench checks read (PRD 5.5). The wrenches themselves are content mods', which put them into
 * {@code c:tools/wrench} or {@code maxtech_lib:acts_as/wrench}.
 */
final class LibItemTagsProvider extends ItemTagsProvider {
    LibItemTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries, CompletableFuture.completedFuture(TagsProvider.TagLookup.empty()), MaxtechLib.MOD_ID,
                new ExistingFileHelper(List.of(), Set.of(), false, null, null));
    }

    @Override
    protected void addTags(HolderLookup.Provider registries) {
        // In-world wrench actions check this; every wrench acts, and other items may join.
        tag(ToolTags.ACTS_AS_WRENCH).addTag(ToolTags.WRENCH);
    }
}
