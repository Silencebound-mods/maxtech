// port-override: base=ecd1d5357086405f
package dev.silencebound.maxtech.farms.sampler;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.lib.shim.misc.RecipeSerializers;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * A sampler and one upgrade item, anywhere in the grid, give the sampler with that upgrade's tier, keeping its charge
 * and the other upgrade. Only a higher tier than the sampler has applies, so an upgrade is never wasted. The grid's
 * items are consumed as for any recipe; the sampler comes back as the result, never twice.
 * <p>
 * 1.21.1 port: 1.21.1's custom recipes take a book category and have no recipe displays, so the upgrade shows no
 * displays in recipe viewers (26.1 gives one per upgrade item).
 */
public final class SamplerUpgradeRecipe extends CustomRecipe {
    public static final RecipeSerializer<SamplerUpgradeRecipe> SERIALIZER = RecipeSerializers
            .of(MapCodec.unit(SamplerUpgradeRecipe::new), StreamCodec.unit(new SamplerUpgradeRecipe()));

    public SamplerUpgradeRecipe() {
        this(CraftingBookCategory.MISC);
    }

    public SamplerUpgradeRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return plan(input) != null;
    }

    /** The upgraded sampler, or empty when {@code input} does not match. */
    public ItemStack assemble(CraftingInput input) {
        Plan plan = plan(input);
        if (plan == null) {
            return ItemStack.EMPTY;
        }
        ItemStack result = plan.sampler().copyWithCount(1);
        SamplerUpgrades.setTier(result, plan.upgrade().kind(), plan.upgrade().tier());
        return result;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return assemble(input);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    /** The sampler and upgrade in {@code input} when that is all it holds and the upgrade is an improvement. */
    private static @Nullable Plan plan(CraftingInput input) {
        ItemStack sampler = ItemStack.EMPTY;
        UpgradeItem upgrade = null;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.getItem() instanceof SamplerItem && sampler.isEmpty()) {
                sampler = stack;
            } else if (stack.getItem() instanceof UpgradeItem found && upgrade == null) {
                upgrade = found;
            } else {
                return null;
            }
        }
        if (sampler.isEmpty() || upgrade == null
                || !SamplerUpgrades.canApply(SamplerUpgrades.tier(sampler, upgrade.kind()), upgrade.tier())) {
            return null;
        }
        return new Plan(sampler, upgrade);
    }

    @Override
    public RecipeSerializer<SamplerUpgradeRecipe> getSerializer() {
        return SERIALIZER;
    }

    private record Plan(ItemStack sampler, UpgradeItem upgrade) {
    }
}
