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

@Mod(MaxtechFarms.MOD_ID)
public final class MaxtechFarmsNeoForge {
    public MaxtechFarmsNeoForge() {
        MaxtechFarms.init();
        LabHubSetup.init();
        // Danger class tag overrides are cached per mob type until the tags change, the drop tiers per loot table.
        NeoForge.EVENT_BUS.addListener(TagsUpdatedEvent.class, event -> {
            DangerClasses.clear();
            DropTiers.clear();
        });
        // Last, so other mods' drops are in: a gel vat's virtual kill takes the drops and none reach the world.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDropsEvent.class, event -> {
            if (VirtualKills.capture(event.getEntity(), event.getDrops())) {
                event.setCanceled(true);
            }
        });
        VirtualKills.install();
    }
}
