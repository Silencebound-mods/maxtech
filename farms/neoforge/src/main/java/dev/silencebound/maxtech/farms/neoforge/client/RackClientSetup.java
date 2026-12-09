package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.rack.SoilRackMenu;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** Binds the soil rack's menu to its screen. Client only. */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
final class RackClientSetup {
    private RackClientSetup() {
    }

    @SubscribeEvent
    static void screens(RegisterMenuScreensEvent event) {
        event.register(SoilRackMenu.MENU.get(), SoilRackScreen::new);
    }
}
