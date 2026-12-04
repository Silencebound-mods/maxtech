package dev.silencebound.maxtech.lib.neoforge;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.research.ResearchTrees;
import dev.silencebound.maxtech.lib.api.research.TreeSpec;
import dev.silencebound.maxtech.lib.research.ResearchCommand;
import dev.silencebound.maxtech.lib.research.ResearchEvents;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

/**
 * Loader glue for research: each tree's datapack registry, synced so a mod's research screen can draw it (trees
 * register during mod construction, which is over when this event fires; later registrations throw), advancement
 * points, a team check and unlock snapshots when a player logs in, and {@code /maxtech research}. Brigadier merges
 * literals of the same name, so other mods' {@code /maxtech} subcommands sit beside it.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
final class LibResearchSetup {
    private LibResearchSetup() {
    }

    @SubscribeEvent
    static void registries(DataPackRegistryEvent.NewRegistry event) {
        for (TreeSpec tree : ResearchTrees.closeRegistration()) {
            event.dataPackRegistry(tree.registryKey(), tree.entryCodec(), tree.entryCodec());
            ResearchEvents.watch(tree);
        }
    }

    @SubscribeEvent
    static void advancementEarned(AdvancementEvent.AdvancementEarnEvent event) {
        AdvancementHolder advancement = event.getAdvancement();
        // Recipe unlocks and other hidden bookkeeping advancements have no display and give no points. NeoForge 21.1
        // posts the event only for displayed advancements already; the check keeps that true whatever version posts it.
        if (event.getEntity() instanceof ServerPlayer player && advancement.value().display().isPresent()) {
            ResearchTrees.advancementEarned(player, advancement.id());
        }
    }

    @SubscribeEvent
    static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ResearchTrees.playerLoggedIn(player);
        }
    }

    @SubscribeEvent
    static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("maxtech").then(ResearchCommand.build()));
    }
}
