package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import java.math.BigDecimal;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * A gel vat upgrade of one kind and tier, for the vat's upgrade slots (Farms PRD 9): speed shortens the cycle
 * ({@code upgrades.speedPercentTier<n>}), batch multiplies the kills per cycle and with them the cost
 * ({@code upgrades.batchKillsTier<n>}), player-kill lets the drops in {@code maxtech_farms:player_kill_drops} roll
 * ({@code upgrades.playerKillPercent} per kill, at most {@link CycleNumbers#PLAYER_KILL_CAP}). Upgrades of one kind in
 * a vat stack ({@link CycleNumbers#stackedSpeedPercent}, {@link CycleNumbers#stackedKills},
 * {@link CycleNumbers#stackedPlayerKillPercent}).
 */
public class VatUpgradeItem extends Item {
    /** What an upgrade changes, with its highest tier. */
    public enum Kind {
        SPEED("speed", CycleNumbers.SPEED_TIERS), BATCH("batch", CycleNumbers.BATCH_TIERS),
        /** Lets the vat's player-kill drops roll; one tier, cards add their chance. */
        PLAYER_KILL("player_kill", 1);

        private final String id;
        private final int maxTier;

        Kind(String id, int maxTier) {
            this.id = id;
            this.maxTier = maxTier;
        }

        /** The name in item ids and lang keys. */
        public String id() {
            return id;
        }

        /** The highest tier; tiers start at 1. */
        public int maxTier() {
            return maxTier;
        }
    }

    private final Kind kind;
    private final int tier;

    public VatUpgradeItem(Item.Properties properties, Kind kind, int tier) {
        super(properties);
        this.kind = kind;
        this.tier = tier;
    }

    public Kind kind() {
        return kind;
    }

    /** The tier, 1 to {@link Kind#maxTier()}. */
    public int tier() {
        return tier;
    }

    @Override
    @SuppressWarnings("deprecation") // overriding is intended; only calling it is deprecated
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        String factor = switch (kind) {
            case SPEED -> factorText(CycleNumbers.speedPercent(tier));
            case BATCH -> Integer.toString(CycleNumbers.kills(tier));
            case PLAYER_KILL -> Integer.toString(FarmsServerConfig.upgradesPlayerKillPercent());
        };
        lines.add(Component.translatable("tooltip.maxtech_farms.vat_upgrade." + kind.id(), factor)
                .withStyle(ChatFormatting.GRAY));
        lines.add(
                Component.translatable("tooltip.maxtech_farms.vat_upgrade.usage").withStyle(ChatFormatting.DARK_GRAY));
    }

    /** {@code percent} as a factor: 250 is "2.5", 1000 is "10". */
    static String factorText(int percent) {
        return BigDecimal.valueOf(percent, 2).stripTrailingZeros().toPlainString();
    }
}
