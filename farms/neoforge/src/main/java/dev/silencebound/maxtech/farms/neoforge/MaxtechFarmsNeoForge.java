package dev.silencebound.maxtech.farms.neoforge;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.lab.DropTiers;
import dev.silencebound.maxtech.farms.lab.VirtualKills;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

@Mod(MaxtechFarms.MOD_ID)
public final class MaxtechFarmsNeoForge {
    public MaxtechFarmsNeoForge() {
        MaxtechFarms.init();
        LabHubSetup.init();
        // Danger class tag overrides are cached per mob type until the tags change, the drop tiers per loot table.
        // Only the server's data load: in singleplayer the client's tag packet fires on the client thread too.
        NeoForge.EVENT_BUS.addListener(TagsUpdatedEvent.class, MaxtechFarmsNeoForge::onTagsUpdated);
        // The cache holds loot tables of the stopped server's registries.
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> DropTiers.clear());
        // Last, so other mods' drops are in: a gel vat's virtual kill takes the drops and none reach the world.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDropsEvent.class, event -> {
            if (VirtualKills.capture(event.getEntity(), event.getDrops())) {
                event.setCanceled(true);
            }
        });
        VirtualKills.install();
    }

    public static void onTagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
            DangerClasses.clear();
            DropTiers.clear();
        }
    }
}
