package dev.silencebound.maxtech.storage.crafting.pattern;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.resource.StackKeys;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.controller.recorder.RecordTexts;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.terminal.ResourceDescriptions;
import net.minecraft.network.chat.Component;

/** Display names of the keys and ingredients of recipes and crafting steps, for messages, notices and displays. */
public final class PatternNames {
    private PatternNames() {
    }

    /**
     * The display name of {@code key}: an item's hover name, a fluid's name, another stored kind's name by its registry
     * ({@link ResourceDescriptions#name}), else unknown with the kind id.
     */
    public static Component name(StoredKey<?> key) {
        return switch (key.key()) {
            case ItemKey item -> item.toStack(1).getHoverName();
            case FluidKey fluid -> StackKeys.toResource(fluid).getHoverName();
            default -> StorageKeys.storable(key)
                    ? ResourceDescriptions.name(key)
                    : Component.translatable(RecordTexts.UNKNOWN_KEY, key.typeId().toString());
        };
    }

    /** An ingredient's display name: the key's, or {@code #tag} for a tag. */
    public static Component name(PatternIngredient ingredient) {
        return switch (ingredient) {
            case PatternIngredient.Exact exact -> name(exact.key());
            case PatternIngredient.ItemTag tag -> Component.literal("#" + tag.tag().location());
            case PatternIngredient.FluidTag tag -> Component.literal("#" + tag.tag().location());
        };
    }
}
