package dev.silencebound.maxtech.lib.neoforge;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryEntry;
import dev.silencebound.maxtech.lib.showcase.ShowcaseCommand;
import dev.silencebound.maxtech.lib.showcase.ShowcaseEnvironment;
import dev.silencebound.maxtech.lib.showcase.ShowcasePlayer;
import dev.silencebound.maxtech.lib.showcase.ShowcaseServer;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The showcase's NeoForge glue: the players' marks as a player attachment (kept on death), what the showcase asks the
 * loader (dev build, loaded mods, their names and versions), {@code /maxtech showcase}, the lecterns in the hall, the
 * command tree after a game mode change (creative players may use the command) and the signs a leaving player hid.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class ShowcaseSetup {
    private static final RegistryEntry<AttachmentType<?>, AttachmentType<ShowcasePlayer>> MARKS = Platform.get()
            .registry().registrar(MaxtechLib.MOD_ID, NeoForgeRegistries.Keys.ATTACHMENT_TYPES)
            .register("showcase", () -> AttachmentType.builder(() -> ShowcasePlayer.EMPTY)
                    .serialize(ShowcasePlayer.CODEC).copyOnDeath().build());

    private ShowcaseSetup() {
    }

    /** Called from Lib's entry point during construction. */
    static void init() {
        ShowcaseEnvironment.install(!FMLEnvironment.production, id -> ModList.get().isLoaded(id),
                id -> ModList.get().getModContainerById(id).map(c -> c.getModInfo().getVersion().toString()),
                id -> ModList.get().getModContainerById(id).map(c -> c.getModInfo().getDisplayName()).orElse(id));
        ShowcasePlayer.install(new ShowcasePlayer.Store() {
            @Override
            public ShowcasePlayer get(ServerPlayer player) {
                return player.getData(MARKS.get());
            }

            @Override
            public void set(ServerPlayer player, ShowcasePlayer data) {
                player.setData(MARKS.get(), data);
            }
        });
        // A client without Lib's channel (a GameTest mock player) gets no state.
        ShowcaseServer.setSender((player, state) -> {
            if (player.connection.hasChannel(state)) {
                PacketDistributor.sendToPlayer(player, state);
            }
        });
    }

    @SubscribeEvent
    static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("maxtech").then(ShowcaseCommand.build()));
    }

    /** The hub's lectern opens the menu, a pad's checklist post the checklist. */
    @SubscribeEvent
    static void useBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !event.getLevel().getBlockState(event.getPos()).is(Blocks.LECTERN)) {
            return;
        }
        if (ShowcaseServer.useBlock(player, event.getPos())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    /** Sends the command tree again a tick after a game mode change: the showcase is open to creative players. */
    @SubscribeEvent
    static void gameModeChanged(PlayerEvent.PlayerChangeGameModeEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            MinecraftServer server = player.server;
            server.tell(new TickTask(server.getTickCount() + 1, () -> server.getCommands().sendCommands(player)));
        }
    }

    @SubscribeEvent
    static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ShowcaseServer.forget(player);
        }
    }
}
