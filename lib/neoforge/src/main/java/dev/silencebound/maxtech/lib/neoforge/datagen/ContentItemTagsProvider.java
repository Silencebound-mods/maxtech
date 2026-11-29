package dev.silencebound.maxtech.lib.neoforge.datagen;

import dev.silencebound.maxtech.lib.content.Content;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.ItemTagsProvider;
import net.minecraft.data.tags.TagsProvider;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.common.data.ExistingFileHelper;

/** The item tags a mod's content declared. A subclass adding more calls {@code super.addTags} first. */
public class ContentItemTagsProvider extends ItemTagsProvider {
    private final Content content;

    public ContentItemTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries,
            Content content) {
        super(output, registries, CompletableFuture.completedFuture(TagsProvider.TagLookup.empty()), content.modId(),
                new ExistingFileHelper(List.of(), Set.of(), false, null, null));
        this.content = content;
    }

    @Override
    protected void addTags(HolderLookup.Provider registries) {
        ContentDatagen.itemTags(content, (tag, item) -> tag(tag).add(item));
        ContentDatagen.standaloneItemTags(content, (tag, includes) -> {
            var builder = tag(tag);
            for (TagKey<Item> include : includes) {
                builder.addTag(include);
            }
        });
    }
}
