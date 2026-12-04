package dev.silencebound.maxtech.storage.neoforge;

import dev.silencebound.maxtech.lib.api.registry.RegistryEntry;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.guide.task.GuideTaskListener;
import dev.silencebound.maxtech.storage.guide.task.GuideTasks;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Loader glue for the guide tasks: progress as a player attachment (kept on death), the task files as a server reload
 * listener, and the events that may finish a task: joining and a reload (which also send the list), crafting, picking
 * up an item, closing a container and earning an advancement.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
final class GuideTaskSetup {
    private static final RegistryEntry<AttachmentType<?>, AttachmentType<GuideTasks.Progress>> PROGRESS = Platform.get()
            .registry().registrar(MaxtechStorage.MOD_ID, NeoForgeRegistries.Keys.ATTACHMENT_TYPES)
            .register("guide_tasks", () -> AttachmentType.builder(() -> GuideTasks.Progress.EMPTY)
                    .serialize(GuideTasks.Progress.CODEC).copyOnDeath().build());

    private GuideTaskSetup() {
    }

    /** Called from Storage's NeoForge entry point during construction. */
    static void init() {
        GuideTasks.install(new GuideTasks.Store() {
            @Override
            public GuideTasks.Progress get(ServerPlayer player) {
                return player.getData(PROGRESS.get());
            }

            @Override
            public void set(ServerPlayer player, GuideTasks.Progress progress) {
                player.setData(PROGRESS.get(), progress);
            }
        });
    }

    @SubscribeEvent
    static void addReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new GuideTaskListener());
    }

    @SubscribeEvent
    static void datapackSync(OnDatapackSyncEvent event) {
        event.getRelevantPlayers().forEach(player -> {
            GuideTasks.check(player);
            GuideTasks.sync(player);
        });
    }

    @SubscribeEvent
    static void crafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            GuideTasks.check(player);
        }
    }

    @SubscribeEvent
    static void pickedUp(ItemEntityPickupEvent.Post event) {
        if (event.getPlayer() instanceof ServerPlayer player) {
            GuideTasks.check(player);
        }
    }

    @SubscribeEvent
    static void closed(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            GuideTasks.check(player);
        }
    }

    @SubscribeEvent
    static void advancement(AdvancementEvent.AdvancementEarnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            GuideTasks.check(player);
        }
    }
}
