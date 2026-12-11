package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.booster.BoosterContent;
import dev.silencebound.maxtech.farms.booster.ClimateCardItem;
import net.minecraft.util.FastColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/**
 * The climate card's band (L1): its second layer takes the recorded tag's colour ({@link ClimateCardItem#bandColour}),
 * the body colour on a blank card. Item colours are ARGB on 1.21.1, so the colour is made opaque. Client only.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
final class BoosterClientSetup {
    private static final int BAND_LAYER = 1;

    private BoosterClientSetup() {
    }

    @SubscribeEvent
    static void itemColours(RegisterColorHandlersEvent.Item event) {
        event.register((stack, layer) -> layer == BAND_LAYER
                ? FastColor.ARGB32.opaque(ClimateCardItem.bandColour(ClimateCardItem.climate(stack)))
                : -1, BoosterContent.CLIMATE_CARD.get());
    }
}
