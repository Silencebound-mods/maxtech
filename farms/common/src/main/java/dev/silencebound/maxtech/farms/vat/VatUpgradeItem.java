package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.Tooltips;
import dev.silencebound.maxtech.lib.api.upgrade.UpgradeCard;
import dev.silencebound.maxtech.lib.api.upgrade.UpgradeKind;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * A gel vat upgrade card of one kind and tier, for the vat's upgrade slots (Farms PRD 9), on Lib's upgrade api: speed
 * shortens the cycle, batch multiplies the kills per cycle and with them the cost, player-kill lets the drops in
 * {@code maxtech_farms:player_kill_drops} roll, shrink lets a mob bigger than the vat size cap grow shrunk. The kinds'
 * values, stacking and caps are in {@link VatUpgrades}.
 */
public class VatUpgradeItem extends Item implements UpgradeCard {
    /** What an upgrade changes, with its highest tier. */
    public enum Kind {
        SPEED("speed", CycleNumbers.SPEED_TIERS), BATCH("batch", CycleNumbers.BATCH_TIERS),
        /** Lets the vat's player-kill drops roll; one tier, cards add their chance. */
        PLAYER_KILL("player_kill", 1),
        /** Lets a mob bigger than {@code vat.maxSize} grow shrunk to fit ({@link VatSize#shrunk}); one tier. */
        SHRINK("shrink", 1);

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

        /** The kind on Lib's upgrade api. */
        public UpgradeKind upgrade() {
            return switch (this) {
                case SPEED -> VatUpgrades.SPEED;
                case BATCH -> VatUpgrades.BATCH;
                case PLAYER_KILL -> VatUpgrades.PLAYER_KILL;
                case SHRINK -> VatUpgrades.SHRINK;
            };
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
    public UpgradeKind upgradeKind() {
        return kind.upgrade();
    }

    @Override
    public int upgradeTier() {
        return tier;
    }

    @Override
    @SuppressWarnings("deprecation") // overriding is intended; only calling it is deprecated
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        TooltipBuilder tooltip = Tooltips.builder();
        appendUpgradeTooltip(tooltip);
        tooltip.line(
                Component.translatable("tooltip.maxtech_farms.vat_upgrade.usage").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.appendTo(lines::add);
    }
}
