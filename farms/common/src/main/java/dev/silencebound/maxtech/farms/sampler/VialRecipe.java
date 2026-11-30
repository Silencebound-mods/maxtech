package dev.silencebound.maxtech.farms.sampler;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.lib.shim.misc.RecipeSerializers;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/**
 * A shapeless recipe whose result count is the server config's {@code sampler.vialsPerCraft}, not the JSON's: the vial
 * recipes. The JSON is a plain shapeless recipe under its own type; the config is synced to clients, so the recipe book
 * and recipe viewers show the same count the grid gives.
 */
public final class VialRecipe extends ShapelessRecipe {
    public static final RecipeSerializer<VialRecipe> SERIALIZER = RecipeSerializers.of(
            RecipeSerializer.SHAPELESS_RECIPE.codec().xmap(VialRecipe::new, recipe -> recipe),
            shapelessStream().map(VialRecipe::new, recipe -> recipe));

    /** The vial recipe with {@code base}'s group, category, result item and ingredients. */
    public VialRecipe(ShapelessRecipe base) {
        super(base.getGroup(), base.category(), base.getResultItem(RegistryAccess.EMPTY), base.getIngredients());
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return super.getResultItem(registries).copyWithCount(FarmsServerConfig.samplerVialsPerCraft());
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return getResultItem(registries);
    }

    @Override
    public RecipeSerializer<VialRecipe> getSerializer() {
        return SERIALIZER;
    }

    private static StreamCodec<RegistryFriendlyByteBuf, ShapelessRecipe> shapelessStream() {
        return RecipeSerializer.SHAPELESS_RECIPE.streamCodec();
    }
}
