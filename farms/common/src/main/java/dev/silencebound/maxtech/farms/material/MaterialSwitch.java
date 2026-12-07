package dev.silencebound.maxtech.farms.material;

import dev.silencebound.maxtech.farms.config.FarmsCommonConfig;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;
import org.jspecify.annotations.Nullable;

/**
 * The material switch in effect ({@link MaterialMode}). Worldgen runs only in {@code full}; in {@code vanilla} the
 * minerals and alloys are turned off: Farms' ores, metals and minerals, the mineral beds' crystals and specimens,
 * nitrate dust and the four alloys. Biomass, bioplastic, lab glass and the crystal seed stay in every mode. Turned-off
 * items stay registered (worlds keep them); recipes that make them do not load and the creative tab leaves them out.
 * Any thread.
 */
public final class MaterialSwitch {
    private static volatile @Nullable MaterialMode override;
    private static volatile @Nullable Set<Item> turnedOff;

    private MaterialSwitch() {
    }

    /** The mode in effect: the common config's {@code materials.mode}, {@code full} before it loads. */
    public static MaterialMode mode() {
        MaterialMode forced = override;
        return forced != null ? forced : FarmsCommonConfig.materialsMode();
    }

    /**
     * Makes {@link #mode()} return {@code mode} regardless of the config, or follow the config again with {@code null}.
     * For GameTests, which restore it before they return.
     */
    public static void overrideMode(@Nullable MaterialMode mode) {
        override = mode;
    }

    /** Whether Farms' ores and mineral beds generate: only in {@code full}. */
    public static boolean worldgen() {
        return mode() == MaterialMode.FULL;
    }

    /** Whether {@code item} is turned off in {@code mode}: a mineral or alloy in {@code vanilla}. */
    public static boolean turnedOff(ItemLike item, MaterialMode mode) {
        return mode == MaterialMode.VANILLA && vanillaOff().contains(item.asItem());
    }

    /** Whether {@code item} is turned off in the mode in effect. */
    public static boolean turnedOff(ItemLike item) {
        return turnedOff(item, mode());
    }

    /** The items {@code vanilla} turns off. Call after registration. */
    public static Set<Item> vanillaOff() {
        Set<Item> items = turnedOff;
        if (items == null) {
            items = Collections.newSetFromMap(new IdentityHashMap<>());
            for (RegistryEntry<Item, ? extends Item> material : MaterialContent.items()) {
                items.add(material.get());
            }
            for (RegistryEntry<Item, ? extends Item> bed : BedContent.items()) {
                items.add(bed.get());
            }
            items.remove(BedContent.CRYSTAL_SEED.get());
            items.add(BioForgeContent.NITRATE_DUST.get());
            for (RegistryEntry<Item, Item> alloy : BioForgeContent.alloys()) {
                items.add(alloy.get());
            }
            items = Collections.unmodifiableSet(items);
            turnedOff = items;
        }
        return items;
    }
}
