package dev.silencebound.maxtech.farms.mixer;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientTags;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.lib.api.recipe.ItemInput;
import dev.silencebound.maxtech.lib.api.recipe.ResourceInput;
import dev.silencebound.maxtech.lib.api.recipe.ResourceOutput;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipe;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeShape;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeType;
import dev.silencebound.maxtech.lib.api.recipe.MachineRecipeViews;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.material.Fluid;

/**
 * The mixer's recipe type: one item input and one water-type tank input make one tank output, one recipe per ingredient
 * of each {@link MediumTier}, and one for nucleotide gel (nucleotide mix and water). The recipe says what is mixed; how
 * much, how long and at what MU cost come from Farms' server config ({@link MixerNumbers}), applied by {@link #adjust}.
 * The recipe's own amounts, duration and energy are the defaults the generated recipe carries; recipe viewers show the
 * adjusted numbers (a client without the server's config yet shows the defaults).
 */
public final class MixerRecipes {
    /** The type {@code maxtech_farms:mixer}. */
    public static final MachineRecipeType TYPE = MachineRecipeType.define(MaxtechFarms.MOD_ID, "mixer",
            new MachineRecipeShape(1, 0, 0, 1, 1, List.of()));

    /** Convention tag of water and flowing water; what the mixer's input tank takes. */
    public static final TagKey<Fluid> WATER = TagKey.create(Registries.FLUID,
            ResourceLocation.fromNamespaceAndPath("c", "water"));

    private MixerRecipes() {
    }

    /** Whether any recipe of the mixer's type in {@code recipes} has an item input that {@code stack} satisfies. */
    public static boolean takes(RecipeManager recipes, ItemStack stack) {
        for (RecipeHolder<MachineRecipe> holder : recipes.getAllRecipesFor(TYPE.recipeType())) {
            for (ItemInput input : holder.value().inputs()) {
                if (input.ingredient().test(stack)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Loads the class so the recipe type registers during mod construction; called from {@link MaxtechFarms#init()}.
     * Also gives the type its recipe viewer page and KubeJS schema, with the mixer as the machine.
     */
    public static void init() {
        MachineRecipeViews.register(TYPE, FarmsContent.MIXER_ITEM,
                recipe -> adjust(recipe, FarmsServerConfig::mixerNumbers, FarmsServerConfig::mixerGelNumbers));
    }

    /**
     * {@code recipe} with the numbers for its tank output in place of its first item input's count, first tank input's
     * amount, first tank output's amount, duration and energy per tick: {@code gelNumbers} for nucleotide gel
     * ({@link NutrientTags#GEL}), else what {@code numbersOf} gives for the medium's tier. Everything else stays as the
     * recipe says. The same recipe and numbers give an equal result.
     */
    public static MachineRecipe adjust(MachineRecipe recipe, Function<MediumTier, MixerNumbers> numbersOf,
            Supplier<MixerNumbers> gelNumbers) {
        Optional<Fluid> output = recipe.tankOutputs().isEmpty()
                ? Optional.empty()
                : recipe.tankOutputs().getFirst().resource().as(ResourceTypes.FLUID).map(key -> key.fluid());
        MixerNumbers numbers = output.isPresent() && output.get().is(NutrientTags.GEL)
                ? gelNumbers.get()
                : numbersOf.apply(output.flatMap(MediumTier::of).orElse(MediumTier.BASIC));
        List<ItemInput> inputs = new ArrayList<>(recipe.inputs());
        if (!inputs.isEmpty()) {
            ItemInput first = inputs.getFirst();
            inputs.set(0, new ItemInput(first.ingredient(), numbers.items(), first.consumed()));
        }
        List<ResourceInput> tankInputs = new ArrayList<>(recipe.tankInputs());
        if (!tankInputs.isEmpty()) {
            ResourceInput first = tankInputs.getFirst();
            tankInputs.set(0,
                    first.tag().isPresent()
                            ? ResourceInput.tag(first.kind(), first.tag().get(), numbers.waterMb())
                            : ResourceInput.of(first.resource().orElseThrow(), numbers.waterMb()));
        }
        List<ResourceOutput> tankOutputs = new ArrayList<>(recipe.tankOutputs());
        if (!tankOutputs.isEmpty()) {
            tankOutputs.set(0, new ResourceOutput(tankOutputs.getFirst().resource(), numbers.mediumMb()));
        }
        return new MachineRecipe(recipe.type(), recipe.mode(), inputs, tankInputs, recipe.outputs(), tankOutputs,
                numbers.muPerTick(), numbers.durationTicks());
    }
}
