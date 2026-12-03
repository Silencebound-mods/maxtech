package dev.silencebound.maxtech.lib.api.logic;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * An item, fluid or tag a node names, through an item input or an item, fluid or tag setting. The host makes and
 * resolves keys: a behaviour reads what the key names and hands it back to the host's services or in an action, but
 * never builds one. Immutable and safe on any thread; hosts give equal keys for equal saved values.
 */
@ApiStatus.Experimental
public interface NodeKey {
    /** What a key names. */
    enum Kind {
        /** One item, components ignored here. */
        ITEM,
        /** One fluid. */
        FLUID,
        /** Every item in an item tag. */
        ITEM_TAG,
        /** Every fluid in a fluid tag. */
        FLUID_TAG,
        /** A resource of another type the host knows (a chemical, say). */
        OTHER
    }

    /** What the key names. */
    Kind kind();

    /**
     * The item's or fluid's registry id, the tag's id, or for {@link Kind#OTHER} the resource's id in its own registry.
     */
    ResourceLocation id();
}
