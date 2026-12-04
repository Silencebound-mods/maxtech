package dev.silencebound.maxtech.storage.neoforge.compat.mysticalagriculture;

import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import net.minecraft.resources.ResourceLocation;

/**
 * Auto-detection for Mystical Agriculture's machines: the seed reprocessor runs its reprocessor recipes (one seed to
 * essence, read by the generic ingredient-and-result reader) and the essence furnace runs vanilla smelting. Upgrades
 * change speed only. The soul extractor fills soul jars rather than making items, and the infusion and awakening altars
 * need items on pedestals around them, so they are left to the datapack map. Names no class of Mystical Agriculture;
 * load only with it.
 */
public final class MysticalAgricultureDetect {
    /** Mystical Agriculture's mod id. */
    public static final String MOD_ID = "mysticalagriculture";

    private MysticalAgricultureDetect() {
    }

    /** Registers the blocks; called once during mod construction with Mystical Agriculture loaded. */
    public static void register() {
        WorkerRecipeTypes.register(id("seed_reprocessor"), id("reprocessor"));
        WorkerRecipeTypes.register(id("furnace"), ResourceLocation.withDefaultNamespace("smelting"));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
