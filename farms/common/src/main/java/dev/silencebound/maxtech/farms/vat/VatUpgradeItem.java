package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsGates;
import dev.silencebound.maxtech.lib.api.research.ResearchEntry;
import dev.silencebound.maxtech.lib.api.text.TooltipBuilder;
import dev.silencebound.maxtech.lib.api.text.Tooltips;
import dev.silencebound.maxtech.lib.api.upgrade.UpgradeCard;
import dev.silencebound.maxtech.lib.api.upgrade.UpgradeKind;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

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

    /** Lang key of the header over a card's missing research: "Locked". */
    public static final String LOCKED_KEY = "tooltip.maxtech_farms.vat_upgrade.locked";
    /** Lang key of the research a card needs: "Needs research: %s", the cells it still needs. */
    public static final String NEEDS_RESEARCH_KEY = "tooltip.maxtech_farms.vat_upgrade.needs_research";
    /** Lang key of one cell a card needs: "%s (%s)", the entry's name and its tab's name. */
    public static final String CELL_KEY = "tooltip.maxtech_farms.vat_upgrade.cell";
    /** Lang key joining two cells a card needs: "%s / %s". */
    public static final String OR_KEY = "tooltip.maxtech_farms.vat_upgrade.or";
    /** Lang key prefix of a research tab's name, as the bench's grid names it. */
    private static final String TAB_KEY = "gui.maxtech_farms.research.tab.";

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
        Level level = context.level();
        tooltip(level != null && level.isClientSide() ? level.registryAccess() : null).appendTo(lines::add);
    }

    /**
     * The card's tooltip: its effect and use, and on the client ({@code client} its registries), when the team's
     * research snapshot lacks the card's research on gel vats (the Mobs tab), mineral vats (the Minerals tab) or soil
     * racks (the Crops tab), a "Locked" header and a crossed "Needs research" line naming each cell still missing with
     * its tab (owner 2026-12-07). The server decides what the card does in a vat. Client thread when {@code client} is
     * set.
     */
    public TooltipBuilder tooltip(@Nullable RegistryAccess client) {
        TooltipBuilder tooltip = Tooltips.builder();
        appendUpgradeTooltip(tooltip);
        tooltip.line(
                Component.translatable("tooltip.maxtech_farms.vat_upgrade.usage").withStyle(ChatFormatting.DARK_GRAY));
        if (client == null) {
            return tooltip;
        }
        Component cells = or(
                or(missingCell(FarmsGates.ofCard(kind, tier), client),
                        missingCell(FarmsGates.ofMineralCard(kind, tier), client)),
                missingCell(FarmsGates.ofCropCard(kind, tier), client));
        if (cells != null) {
            tooltip.header(Component.translatable(LOCKED_KEY));
            tooltip.check(false, Component.translatable(NEEDS_RESEARCH_KEY, cells));
        }
        return tooltip;
    }

    /** "{@code first} / {@code second}", or the one that is not null. */
    private static @Nullable Component or(@Nullable Component first, @Nullable Component second) {
        return first != null && second != null
                ? Component.translatable(OR_KEY, first, second)
                : first != null ? first : second;
    }

    /** "Speed II (Minerals)": the entry {@code gate} still needs on the client, with its tab; null when open. */
    private static @Nullable Component missingCell(@Nullable FarmsGate gate, RegistryAccess client) {
        ResourceLocation missing = gate == null ? null : gate.missingOnClient(client).orElse(null);
        if (missing == null) {
            return null;
        }
        String path = missing.getPath();
        int slash = path.indexOf('/');
        Component name = Component.translatable(ResearchEntry.nameKey(missing));
        return slash < 0
                ? name
                : Component.translatable(CELL_KEY, name, Component.translatable(TAB_KEY + path.substring(0, slash)));
    }
}
