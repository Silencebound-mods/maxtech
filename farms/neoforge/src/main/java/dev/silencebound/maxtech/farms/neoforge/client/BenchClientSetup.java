package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** Binds the experiment bench's menu to its screen, Farms' only screen not built by Lib. Client only. */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
final class BenchClientSetup {
    private BenchClientSetup() {
    }

    @SubscribeEvent
    static void screens(RegisterMenuScreensEvent event) {
        event.register(FarmsContent.EXPERIMENT_BENCH_MENU.get(), ExperimentBenchScreen::new);
    }
}
