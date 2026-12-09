package dev.silencebound.maxtech.farms.neoforge.harvest;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.harvest.HarvestTables;
import dev.silencebound.maxtech.farms.harvest.Harvests;
import dev.silencebound.maxtech.farms.harvest.TreeCapture;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.level.BlockGrowFeatureEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Loads the harvest tables ({@link HarvestTables#DIRECTORY}) with the server's datapacks, answers the tree capture
 * ({@link TreeCapture}) from NeoForge's grow-feature event, and forgets the made harvests when the server stops.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class HarvestSetup {
    private HarvestSetup() {
    }

    @SubscribeEvent
    static void addReloadListener(AddReloadListenerEvent event) {
        event.addListener(new TableLoader());
    }

    /** Last, so the feature is the one other mods' listeners settled on. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void growFeature(BlockGrowFeatureEvent event) {
        if (!TreeCapture.active()) {
            return;
        }
        switch (TreeCapture.offer(event.getLevel(), event.getPos(), event.getFeature())) {
            case CLEAR -> event.setFeature((Holder<ConfiguredFeature<?, ?>>) null);
            case CANCEL -> event.setCanceled(true);
            case PASS -> {
            }
        }
    }

    @SubscribeEvent
    static void serverStopped(ServerStoppedEvent event) {
        Harvests.clear();
    }

    private static final class TableLoader extends SimpleJsonResourceReloadListener {
        TableLoader() {
            super(new Gson(), HarvestTables.DIRECTORY);
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources,
                ProfilerFiller profiler) {
            HarvestTables.load(files);
        }
    }
}
