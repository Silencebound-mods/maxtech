package dev.silencebound.maxtech.farms.neoforge;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

@Mod(MaxtechFarms.MOD_ID)
public final class MaxtechFarmsNeoForge {
    public MaxtechFarmsNeoForge() {
        MaxtechFarms.init();
        LabHubSetup.init();
        // Danger class tag overrides are cached per mob type until the tags change.
        NeoForge.EVENT_BUS.addListener(TagsUpdatedEvent.ServerDataLoad.class, event -> DangerClasses.clear());
        NeoForge.EVENT_BUS.addListener(TagsUpdatedEvent.ClientPacketReceived.class, event -> DangerClasses.clear());
    }
}
