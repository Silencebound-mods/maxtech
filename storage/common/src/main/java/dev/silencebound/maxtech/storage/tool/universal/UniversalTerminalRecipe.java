package dev.silencebound.maxtech.storage.tool.universal;

import dev.silencebound.maxtech.lib.shim.misc.RecipeSerializers;
import dev.silencebound.maxtech.storage.energy.ItemEnergy;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.signal.WirelessTerminalItem;
import dev.silencebound.maxtech.storage.tool.tablet.CraftingTabletItem;
import dev.silencebound.maxtech.storage.tool.uplink.PocketUplinkItem;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The universal terminal's recipe: shapeless, the wireless terminal, the crafting tablet and the pocket uplink. The
 * result keeps each component's data: every component patch is carried over (the uplink's settings, the terminal's view
 * filters, names), the network link is the one the bound components share, and the charge is the terminal's and the
 * tablet's together, up to the wireless terminal's capacity. Components bound to different networks do not match, so
 * the grid shows no result (refused rather than one picked); unbound components join any link. The JSON is a plain
 * shapeless recipe under its own serializer, so recipe viewers show it as one.
 */
public final class UniversalTerminalRecipe extends ShapelessRecipe {
    public static final RecipeSerializer<UniversalTerminalRecipe> SERIALIZER = RecipeSerializers.of(
            RecipeSerializer.SHAPELESS_RECIPE.codec().xmap(UniversalTerminalRecipe::new, recipe -> recipe),
            shapelessStream().map(UniversalTerminalRecipe::new, recipe -> recipe));

    /** The recipe with {@code base}'s group, category, result and ingredients. */
    public UniversalTerminalRecipe(ShapelessRecipe base) {
        super(base.getGroup(), base.category(), base.getResultItem(RegistryAccess.EMPTY), base.getIngredients());
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return super.matches(input, level) && linksAgree(input);
    }

    /** Whether every bound stack in {@code input} is bound to the same controller. */
    public static boolean linksAgree(CraftingInput input) {
        GlobalPos seen = null;
        for (int i = 0; i < input.size(); i++) {
            GlobalPos link = input.getItem(i).get(ModDataComponents.WIRELESS_LINK.get());
            if (link != null) {
                if (seen != null && !seen.equals(link)) {
                    return false;
                }
                seen = link;
            }
        }
        return true;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack result = getResultItem(registries).copy();
        long energy = 0;
        @Nullable
        GlobalPos link = null;
        // The uplink and tablet first, so the terminal's own patch (a name) wins where they overlap.
        for (int pass = 0; pass < 3; pass++) {
            for (int i = 0; i < input.size(); i++) {
                ItemStack stack = input.getItem(i);
                if (order(stack) != pass) {
                    continue;
                }
                energy += ItemEnergy.getInt(stack, ModDataComponents.WIRELESS_ENERGY.get());
                GlobalPos own = stack.get(ModDataComponents.WIRELESS_LINK.get());
                if (own != null) {
                    link = own;
                }
                result.applyComponents(stack.getComponentsPatch());
            }
        }
        if (link != null) {
            result.set(ModDataComponents.WIRELESS_LINK.get(), link);
        }
        result.remove(ModDataComponents.WIRELESS_ENERGY.get());
        result.remove(ModDataComponents.ENERGY_IN_MU.get());
        if (energy > 0) {
            ItemEnergy.setInt(result, ModDataComponents.WIRELESS_ENERGY.get(),
                    (int) Math.min(energy, Math.max(0, WirelessTerminalItem.capacity())));
        }
        return result;
    }

    private static int order(ItemStack stack) {
        if (stack.getItem() instanceof PocketUplinkItem) {
            return 0;
        }
        return stack.getItem() instanceof CraftingTabletItem
                ? 1
                : stack.getItem() instanceof WirelessTerminalItem ? 2 : -1;
    }

    @Override
    public RecipeSerializer<ShapelessRecipe> getSerializer() {
        @SuppressWarnings("unchecked") // the serializer writes this subclass; vanilla's return type names the parent
        RecipeSerializer<ShapelessRecipe> serializer = (RecipeSerializer<ShapelessRecipe>) (RecipeSerializer<?>) UniversalContent.RECIPE
                .get();
        return serializer;
    }

    private static StreamCodec<RegistryFriendlyByteBuf, ShapelessRecipe> shapelessStream() {
        return RecipeSerializer.SHAPELESS_RECIPE.streamCodec();
    }
}
