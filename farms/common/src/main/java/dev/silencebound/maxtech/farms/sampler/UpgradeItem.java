package dev.silencebound.maxtech.farms.sampler;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * A sampler upgrade of one kind and tier. Crafted together with a sampler it sets that tier on the sampler; the item
 * itself does nothing on its own.
 */
public class UpgradeItem extends Item {
    private final SamplerUpgrades.Kind kind;
    private final int tier;

    public UpgradeItem(Item.Properties properties, SamplerUpgrades.Kind kind, int tier) {
        super(properties);
        this.kind = kind;
        this.tier = tier;
    }

    public SamplerUpgrades.Kind kind() {
        return kind;
    }

    /** The tier it sets, 1 to {@link SamplerUpgrades#MAX_TIER}. */
    public int tier() {
        return tier;
    }

    @Override
    @SuppressWarnings("deprecation") // overriding is intended; only calling it is deprecated
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
            Consumer<Component> builder, TooltipFlag flag) {
        builder.accept(Component
                .translatable("tooltip.maxtech_farms.upgrade.effect",
                        Component.translatable("tooltip.maxtech_farms.sampler."
                                + (kind == SamplerUpgrades.Kind.RANGE ? "range" : "speed")),
                        effect(kind, tier))
                .withStyle(ChatFormatting.GRAY));
        builder.accept(
                Component.translatable("tooltip.maxtech_farms.upgrade.usage").withStyle(ChatFormatting.DARK_GRAY));
    }

    /** What {@code kind} at {@code tier} does, as a line: "Range +50%" or "Scan speed x1.5". */
    public static MutableComponent effect(SamplerUpgrades.Kind kind, int tier) {
        if (kind == SamplerUpgrades.Kind.RANGE) {
            return Component.translatable("tooltip.maxtech_farms.sampler.range_value",
                    SamplerUpgrades.rangeBonusPercent(tier));
        }
        return Component.translatable("tooltip.maxtech_farms.sampler.speed_value",
                SamplerUpgrades.speedFactorText(tier));
    }
}
