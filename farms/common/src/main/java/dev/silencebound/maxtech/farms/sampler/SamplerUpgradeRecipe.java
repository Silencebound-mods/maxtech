package dev.silencebound.maxtech.farms.sampler;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.resources.ResourceLocation;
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
 * Custom recipes describe nothing to recipe viewers on 1.21.1, so Farms' JEI and REI plugins draw one page per upgrade
 * item from {@link #displays()}.
 */
public final class SamplerUpgradeRecipe extends CustomRecipe {
    public static final RecipeSerializer<SamplerUpgradeRecipe> SERIALIZER = RecipeSerializers
            .of(MapCodec.unit(SamplerUpgradeRecipe::new), StreamCodec.of((buf, recipe) -> {
            }, buf -> new SamplerUpgradeRecipe()));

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
        if (sampler.isEmpty() || upgrade == null || !SamplerUpgrades.canApply(upgrade.kind(),
                SamplerUpgrades.tier(sampler, upgrade.kind()), upgrade.tier())) {
            return null;
        }
        return new Plan(sampler, upgrade);
    }

    @Override
    public RecipeSerializer<SamplerUpgradeRecipe> getSerializer() {
        return SERIALIZER;
    }

    /** One upgrade as a recipe viewer shows it: a plain sampler plus the upgrade item makes {@code result}. */
    public record Display(ResourceLocation id, ItemStack sampler, ItemStack upgrade, ItemStack result) {
    }

    /** One display per upgrade item, in kind then tier order. Items must be registered. */
    public static List<Display> displays() {
        List<Display> displays = new ArrayList<>();
        for (SamplerUpgrades.Kind kind : SamplerUpgrades.Kind.values()) {
            for (int tier = 1; tier <= kind.maxTier(); tier++) {
                ItemStack result = new ItemStack(FarmsContent.SAMPLER.get());
                SamplerUpgrades.setTier(result, kind, tier);
                ResourceLocation id = MaxtechFarms
                        .id("/sampler_upgrade/" + kind.name().toLowerCase(Locale.ROOT) + "_" + tier);
                displays.add(new Display(id, new ItemStack(FarmsContent.SAMPLER.get()),
                        new ItemStack(FarmsContent.upgrade(kind, tier).get()), result));
            }
        }
        return displays;
    }

    private record Plan(ItemStack sampler, UpgradeItem upgrade) {
    }
}
