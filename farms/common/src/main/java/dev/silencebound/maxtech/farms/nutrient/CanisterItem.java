package dev.silencebound.maxtech.farms.nutrient;

import dev.silencebound.maxtech.farms.registry.FarmsContent;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
// PLATFORM-LEAK: NeoForge's fluid content component; the canister is a fluid container item.
import net.neoforged.neoforge.fluids.SimpleFluidContent;

/**
 * A canister: holds nutrient medium or nucleotide gel in a data component and fills and empties through NeoForge's
 * fluid item capability ({@link CanisterFluidHandler}, registered by the loader glue), so the mixer, the lab hub and
 * any other tank fill it or take from it like a bucket in any amount. Empty ones stack to 16, a filled one to 1.
 */
public final class CanisterItem extends Item {
    /** Stack size of empty canisters. */
    public static final int EMPTY_STACK = 16;

    private final CanisterTier tier;

    public CanisterItem(Properties properties, CanisterTier tier) {
        super(properties);
        this.tier = tier;
    }

    /** The size of this canister. */
    public CanisterTier tier() {
        return tier;
    }

    /** What {@code stack} holds; empty content for an empty canister. */
    public static SimpleFluidContent content(ItemStack stack) {
        return stack.getOrDefault(FarmsContent.CANISTER_FLUID.get(), SimpleFluidContent.EMPTY);
    }

    @Override
    @SuppressWarnings("deprecation") // overriding is intended; only calling it is deprecated
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> portLines,
            TooltipFlag flag) {
        Consumer<Component> builder = portLines::add;
        SimpleFluidContent content = content(stack);
        if (content.isEmpty()) {
            builder.accept(Component.translatable("tooltip.maxtech_farms.canister.empty", tier.capacityMb())
                    .withStyle(ChatFormatting.GRAY));
        } else {
            builder.accept(
                    Component
                            .translatable("tooltip.maxtech_farms.canister.filled", content.getAmount(),
                                    tier.capacityMb(), content.getFluidType().getDescription())
                            .withStyle(ChatFormatting.GRAY));
        }
    }
}
