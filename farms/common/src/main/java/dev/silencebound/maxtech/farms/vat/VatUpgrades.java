package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.lib.api.upgrade.UpgradeKind;
import dev.silencebound.maxtech.lib.api.upgrade.UpgradeSlots;
import java.math.BigDecimal;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/**
 * The gel vat's upgrade kinds on Lib's upgrade api (Farms PRD 9) and the spec of its four upgrade slots. Speed adds
 * each card's percent above 100 ({@code upgrades.speedPercentTier<n>}), so two speed II at 250 % run at 400 %; batch
 * adds the cards' kills ({@code upgrades.batchKillsTier<n>}), two batch II roll 8, at most
 * {@link CycleNumbers#MAX_KILLS}; player-kill adds {@code upgrades.playerKillPercent} per card, at most
 * {@link CycleNumbers#PLAYER_KILL_CAP}; one shrink card is enough. The slots' totals follow
 * {@link FarmsServerConfig#generation()}.
 */
public final class VatUpgrades {
    /** Cycle speed in percent; 100 without a card. */
    public static final UpgradeKind SPEED = UpgradeKind
            .builder(MaxtechFarms.id("gel_vat_speed"), CycleNumbers.SPEED_TIERS).bonusAbove(100).cap(Integer.MAX_VALUE)
            .value(CycleNumbers::speedPercent).describe(percent -> line("speed", factorText(percent))).build();
    /** Kills per cycle; 1 without a card. */
    public static final UpgradeKind BATCH = UpgradeKind
            .builder(MaxtechFarms.id("gel_vat_batch"), CycleNumbers.BATCH_TIERS).sum(1).cap(CycleNumbers.MAX_KILLS)
            .value(CycleNumbers::kills).describe(kills -> line("batch", Long.toString(kills))).build();
    /** Chance in percent per kill of each player-kill drop; 0 without a card. */
    public static final UpgradeKind PLAYER_KILL = UpgradeKind.builder(MaxtechFarms.id("gel_vat_player_kill"), 1).sum(0)
            .cap(CycleNumbers.PLAYER_KILL_CAP).value(tier -> FarmsServerConfig.upgradesPlayerKillPercent())
            .describe(percent -> line("player_kill", Long.toString(percent))).build();
    /** 1 while a shrink card is in the vat: a mob over {@code vat.maxSize} grows shrunk to fit; 0 without. */
    public static final UpgradeKind SHRINK = UpgradeKind.builder(MaxtechFarms.id("gel_vat_shrink"), 1).sum(0).cap(1)
            .value(tier -> 1).describe(value -> line("shrink", Long.toString(value))).build();
    /** The vat's upgrade slots: every tier of the four kinds. */
    public static final UpgradeSlots.Spec SLOTS = UpgradeSlots.spec(GelVat.UPGRADES).accept(SPEED).accept(BATCH)
            .accept(PLAYER_KILL).accept(SHRINK).reloadsWith(FarmsServerConfig::generation).build();

    private VatUpgrades() {
    }

    private static Component line(String kind, String value) {
        return Component.translatable("tooltip.maxtech_farms.vat_upgrade." + kind, value)
                .withStyle(ChatFormatting.GRAY);
    }

    /** {@code percent} as a factor: 250 is "2.5", 1000 is "10". */
    static String factorText(long percent) {
        return BigDecimal.valueOf(percent, 2).stripTrailingZeros().toPlainString();
    }
}
