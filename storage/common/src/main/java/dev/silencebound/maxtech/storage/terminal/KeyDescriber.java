package dev.silencebound.maxtech.storage.terminal;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.resource.StackKeys;
import dev.silencebound.maxtech.lib.sync.SyncedListIndex;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * Describes terminal entries for Lib's client search and sort: an item's hover name (custom names included) or a
 * fluid's name, the namespace of its registry id, and its item or fluid tags. A key of another kind (a chemical) is
 * described by {@link ResourceDescriptions}: named by its translation or id (the screen names it through the kind's
 * look instead), with its registry id's namespace and its tags. Uses no client-only types, so the GameTests can run the
 * same search on the server.
 */
public final class KeyDescriber implements SyncedListIndex.EntryDescriber<StoredKey<?>> {
    public static final KeyDescriber INSTANCE = new KeyDescriber();

    private KeyDescriber() {
    }

    @Override
    public String name(StoredKey<?> entry) {
        return switch (entry.key()) {
            case ItemKey item -> item.toStack(1).getHoverName().getString();
            case FluidKey fluid -> StackKeys.toResource(fluid).getHoverName().getString();
            default -> ResourceDescriptions.name(entry).getString();
        };
    }

    @Override
    public String modId(StoredKey<?> entry) {
        return switch (entry.key()) {
            case ItemKey item -> BuiltInRegistries.ITEM.getKey(item.item()).getNamespace();
            case FluidKey fluid -> BuiltInRegistries.FLUID.getKey(fluid.fluid()).getNamespace();
            default -> ResourceDescriptions.namespace(entry);
        };
    }

    @Override
    public List<String> tags(StoredKey<?> entry) {
        List<String> tags = new ArrayList<>();
        switch (entry.key()) {
            case ItemKey item ->
                item.item().builtInRegistryHolder().tags().forEach(tag -> tags.add(tag.location().toString()));
            case FluidKey fluid ->
                fluid.fluid().builtInRegistryHolder().tags().forEach(tag -> tags.add(tag.location().toString()));
            default -> {
                for (ResourceLocation tag : ResourceDescriptions.tags(entry)) {
                    tags.add(tag.toString());
                }
            }
        }
        return tags;
    }
}
