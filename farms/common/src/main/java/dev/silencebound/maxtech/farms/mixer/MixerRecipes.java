package dev.silencebound.maxtech.farms.mixer;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeViews;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeShape;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeType;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;

/**
 * The mixer's recipe type: one item input and one water-type tank input make one tank output. Amounts, duration and
 * energy are recipe data (Lib's machine recipes), so a datapack or script changes them.
 */
public final class MixerRecipes {
    /** The type {@code maxtech_farms:mixer}. */
    public static final MachineRecipeType TYPE = MachineRecipeType.define(MaxtechFarms.MOD_ID, "mixer",
            new MachineRecipeShape(1, 0, 0, 1, 1, List.of()));

    /** Convention tag of water and flowing water; what the mixer's input tank takes. */
    public static final TagKey<Fluid> WATER = TagKey.create(Registries.FLUID,
            Identifier.fromNamespaceAndPath("c", "water"));

    private MixerRecipes() {
    }

    /**
     * Loads the class so the recipe type registers during mod construction; called from {@link MaxtechFarms#init()}.
     * Also gives the type its recipe viewer page and KubeJS schema, with the mixer as the machine.
     */
    public static void init() {
        MachineRecipeViews.register(TYPE, FarmsContent.MIXER_ITEM);
    }
}
