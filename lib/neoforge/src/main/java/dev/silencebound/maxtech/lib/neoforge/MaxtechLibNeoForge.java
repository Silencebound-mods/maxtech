package dev.silencebound.maxtech.lib.neoforge;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.menu.MenuTesting;
import dev.silencebound.maxtech.lib.api.menu.Menus;
import dev.silencebound.maxtech.lib.api.research.ResearchTrees;
import dev.silencebound.maxtech.lib.menu.FilterDropPayload;
import dev.silencebound.maxtech.lib.menu.LabelPayload;
import dev.silencebound.maxtech.lib.menu.LibMenus;
import dev.silencebound.maxtech.lib.menu.MenuValuesPayload;
import dev.silencebound.maxtech.lib.neoforge.api.inventory.Handlers;
import dev.silencebound.maxtech.lib.neoforge.compat.arsnouveau.ArsSource;
import dev.silencebound.maxtech.lib.neoforge.compat.ftbteams.FtbTeamsCompat;
import dev.silencebound.maxtech.lib.neoforge.compat.mekanism.MekanismChemicals;
import dev.silencebound.maxtech.lib.neoforge.compat.thaumaturge.ThaumaturgeEssentia;
import dev.silencebound.maxtech.lib.neoforge.transfer.ResourceHandlerBridge;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.save.SavedDataFiles;
import dev.silencebound.maxtech.lib.team.ScoreboardTeamSource;
import dev.silencebound.maxtech.lib.team.TeamSources;
import dev.silencebound.maxtech.lib.tool.layer.ConduitLayerContent;
import dev.silencebound.maxtech.lib.tool.layer.LayerWorld;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@Mod(MaxtechLib.MOD_ID)
public final class MaxtechLibNeoForge {
    /** FTB Teams' mod id; its compat class must not load without it. */
    private static final String FTB_TEAMS = "ftbteams";
    /** Mekanism's mod id; its compat classes must not load without it. */
    public static final String MEKANISM = "mekanism";
    /** Ars Nouveau's mod id; its compat classes must not load without it. */
    public static final String ARS_NOUVEAU = "ars_nouveau";
    /** Thaumaturge's mod id; its compat classes must not load without it. */
    public static final String THAUMATURGE = "thaumaturge";

    /** Research's sender: sends {@code payload} when the player's client has its channel (tests put it back). */
    public static void sendResearch(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection.hasChannel(payload)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public MaxtechLibNeoForge() {
        MaxtechLib.init();
        // saved data writes join the IO worker chain the game's own saved data uses, which a stopping server waits for
        SavedDataFiles.useWriteQueue(IOUtilities::withIOWorker);
        Handlers.install(new LibHandlerBridge());
        // Toolkit menu layouts throw on problems in dev runs only (MenuDefinition).
        LibMenus menus = new LibMenus(!FMLEnvironment.production);
        Menus.setBackend(menus);
        MenuTesting.setSupport(menus);
        ConduitLayerContent.registerMenu();
        LayerWorld.install((level, pos, state, player) -> !CommonHooks
                .fireBlockBreak(level, player.gameMode.getGameModeForPlayer(), player, pos, state).isCanceled());
        ResourceHandlerBridge.register();
        ContentEnabledCondition.init();
        ResearchTrees.setSender(MaxtechLibNeoForge::sendResearch);
        ShowcaseSetup.init();
        Platform.get().network().registerToClient(MaxtechLib.MOD_ID, MenuValuesPayload.TYPE, MenuValuesPayload.CODEC,
                MenuValuesPayload::receive);
        Platform.get().network().registerToServer(MaxtechLib.MOD_ID, FilterDropPayload.TYPE, FilterDropPayload.CODEC,
                FilterDropPayload::receive);
        Platform.get().network().registerToServer(MaxtechLib.MOD_ID, LabelPayload.TYPE, LabelPayload.CODEC,
                LabelPayload::receive);
        // FTB's classes load only inside the lambda, when FTB Teams is installed.
        if (TeamSources.install(ModList.get().isLoaded(FTB_TEAMS), () -> FtbTeamsCompat.init())) {
            // Before the levels load, so lookups while they load already see the scoreboard's teams.
            NeoForge.EVENT_BUS.addListener(ServerAboutToStartEvent.class,
                    event -> ScoreboardTeamSource.INSTANCE.start(event.getServer()));
            NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> ScoreboardTeamSource.INSTANCE.stop());
        }
        // Resource types register during construction only (ResourceTypes); Storage's chemical cells look it up later.
        if (ModList.get().isLoaded(MEKANISM)) {
            MekanismChemicals.register();
        }
        if (ModList.get().isLoaded(ARS_NOUVEAU)) {
            ArsSource.register();
        }
        if (ModList.get().isLoaded(THAUMATURGE)) {
            ThaumaturgeEssentia.register();
        }
    }
}
