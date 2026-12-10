package dev.silencebound.maxtech.farms.neoforge;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.DropTiers;
import dev.silencebound.maxtech.farms.neoforge.animal.AnimalSetup;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.MobDrops;
import dev.silencebound.maxtech.farms.lab.VirtualKills;
import dev.silencebound.maxtech.farms.neoforge.material.MaterialSwitchSetup;
import dev.silencebound.maxtech.farms.rack.ZoneToolItem;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.farms.vat.VatSizes;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

@Mod(MaxtechFarms.MOD_ID)
public final class MaxtechFarmsNeoForge {
    public MaxtechFarmsNeoForge() {
        MaxtechFarms.init();
        LabHubSetup.init();
        AnimalSetup.init();
        MaterialSwitchSetup.init();
        // Danger class and vat size tag overrides are cached per mob type until the tags change, the drop tiers per
        // loot table.
        // Only the server's data load: in singleplayer the client's tag packet fires on the client thread too.
        NeoForge.EVENT_BUS.addListener(TagsUpdatedEvent.class, MaxtechFarmsNeoForge::onTagsUpdated);
        // The cache holds loot tables of the stopped server's registries.
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            DropTiers.clear();
            MobDrops.clear();
        });
        // The specimen tooltip's drops: made once the server's data is loaded, so a join only sends them; remade on a
        // reload (the sync without a player) and sent to everyone.
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class,
                event -> MobDrops.payload(event.getServer().overworld()));
        NeoForge.EVENT_BUS.addListener(OnDatapackSyncEvent.class, MaxtechFarmsNeoForge::sendMobDrops);
        // Last, so other mods' drops are in: a gel vat's virtual kill takes the drops and none reach the world.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDropsEvent.class, event -> {
            if (VirtualKills.capture(event.getEntity(), event.getDrops())) {
                event.setCanceled(true);
            }
        });
        // The zone tool's sweep is per held use; one a disconnect or a portal cut short must not linger.
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class,
                event -> ZoneToolItem.forget(event.getEntity()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerChangedDimensionEvent.class,
                event -> ZoneToolItem.forget(event.getEntity()));
        VirtualKills.install();
        // A changed server limit (more vats per lab) reaches labs that wait for an event.
        FarmsServerConfig.onChange(() -> {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                server.execute(LabNetwork::wakeAll);
            }
        });
    }

    /** Sends the drop summary to the players the sync is for whose client listens (a GameTest's mock does not). */
    private static void sendMobDrops(OnDatapackSyncEvent event) {
        MobDrops.Payload payload = MobDrops.payload(event.getPlayerList().getServer().overworld());
        event.getRelevantPlayers().forEach(player -> {
            if (player.connection.hasChannel(payload)) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        });
    }

    public static void onTagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
            DangerClasses.clear();
            VatSizes.clear();
            DropTiers.clear();
        } else {
            // A client joining a server gets that server's tags; the vat renderer reads the size tags.
            VatSizes.clear();
        }
    }
}
