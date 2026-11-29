package dev.silencebound.maxtech.farms.sampler;

import com.mojang.serialization.MapCodec;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * A sampler and one upgrade item, anywhere in the grid, give the sampler with that upgrade's tier, keeping its charge
 * and the other upgrade. Only a higher tier than the sampler has applies, so an upgrade is never wasted. The grid's
 * items are consumed as for any recipe; the sampler comes back as the result, never twice.
 */
public final class SamplerUpgradeRecipe extends CustomRecipe {
    public static final RecipeSerializer<SamplerUpgradeRecipe> SERIALIZER = new RecipeSerializer<>(
            MapCodec.unit(SamplerUpgradeRecipe::new), StreamCodec.unit(new SamplerUpgradeRecipe()));

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return plan(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        Plan plan = plan(input);
        if (plan == null) {
            return ItemStack.EMPTY;
        }
        ItemStack result = plan.sampler().copyWithCount(1);
        SamplerUpgrades.setTier(result, plan.upgrade().kind(), plan.upgrade().tier());
        return result;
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

    /** One display per upgrade item, for recipe viewers: a plain sampler plus the upgrade makes the upgraded one. */
    @Override
    public List<RecipeDisplay> display() {
        List<RecipeDisplay> displays = new ArrayList<>();
        for (SamplerUpgrades.Kind kind : SamplerUpgrades.Kind.values()) {
            for (int tier = 1; tier <= SamplerUpgrades.MAX_TIER; tier++) {
                ItemStack result = new ItemStack(FarmsContent.SAMPLER.get());
                SamplerUpgrades.setTier(result, kind, tier);
                displays.add(new ShapelessCraftingRecipeDisplay(
                        List.of(new SlotDisplay.ItemSlotDisplay(FarmsContent.SAMPLER.get()),
                                new SlotDisplay.ItemSlotDisplay(FarmsContent.upgrade(kind, tier).get())),
                        new SlotDisplay.ItemStackSlotDisplay(ItemStackTemplate.fromNonEmptyStack(result)),
                        new SlotDisplay.ItemSlotDisplay(Items.CRAFTING_TABLE)));
            }
        }
        return displays;
    }

    @Override
    public RecipeSerializer<SamplerUpgradeRecipe> getSerializer() {
        return SERIALIZER;
    }

    private record Plan(ItemStack sampler, UpgradeItem upgrade) {
    }
}
