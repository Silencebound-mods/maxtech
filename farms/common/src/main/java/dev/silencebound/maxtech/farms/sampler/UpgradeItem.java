package dev.silencebound.maxtech.farms.sampler;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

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
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> portLines,
            TooltipFlag flag) {
        Consumer<Component> builder = portLines::add;
        builder.accept(Component
                .translatable("tooltip.maxtech_farms.upgrade.effect",
                        Component.translatable("tooltip.maxtech_farms.sampler." + kind.id()), effect(kind, tier))
                .withStyle(ChatFormatting.GRAY));
        builder.accept(
                Component.translatable("tooltip.maxtech_farms.upgrade.usage").withStyle(ChatFormatting.DARK_GRAY));
    }

    /** What {@code kind} at {@code tier} does, as a value: "+50%", "x1.5" or "living specimens". */
    public static MutableComponent effect(SamplerUpgrades.Kind kind, int tier) {
        return switch (kind) {
            case RANGE -> Component.translatable("tooltip.maxtech_farms.sampler.range_value",
                    SamplerUpgrades.rangeBonusPercent(tier));
            case SPEED -> Component.translatable("tooltip.maxtech_farms.sampler.speed_value",
                    SamplerUpgrades.speedFactorText(tier));
            case MINERAL -> Component.translatable("tooltip.maxtech_farms.sampler.mineral_value");
            case BOTANY -> Component.translatable("tooltip.maxtech_farms.sampler.botany_value");
            case HUSBANDRY -> Component.translatable("tooltip.maxtech_farms.sampler.husbandry_value");
        };
    }
}
