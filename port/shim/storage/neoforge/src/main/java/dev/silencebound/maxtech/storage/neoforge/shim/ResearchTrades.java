package dev.silencebound.maxtech.storage.neoforge.shim;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.research.source.SourceContent;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;

/**
 * Port only (1.21.1): the librarian's research notes trade. On 26.1 it is data, a {@code villager_trade} entry tagged
 * into the librarian's level-3 trade set ({@code ResearchSourceDatagen}); 1.21.1 has no villager trade registry, so the
 * same trade (5 emeralds for one note, 4 uses, 10 XP, a reputation discount of 0.05) is added in code to the level-3
 * librarian trades (owner decision 2026-11-29). Main has no config for it, so neither has this. NeoForge rebuilds the
 * trade lists from vanilla's on every data load, so the trade is added once per load.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ResearchTrades {
    /** The journeyman level, as main's {@code librarian/3} trade. */
    public static final int LEVEL = 3;
    /** The notes trade, one instance, so a test can find it in the librarian's list. */
    public static final VillagerTrades.ItemListing NOTES = (trader, random) -> new MerchantOffer(
            new ItemCost(Items.EMERALD, 5), new ItemStack(SourceContent.RESEARCH_NOTES.get()), 4, 10, 0.05F);

    private ResearchTrades() {
    }

    @SubscribeEvent
    static void trades(VillagerTradesEvent event) {
        if (event.getType() == VillagerProfession.LIBRARIAN) {
            event.getTrades().get(LEVEL).add(NOTES);
        }
    }
}
