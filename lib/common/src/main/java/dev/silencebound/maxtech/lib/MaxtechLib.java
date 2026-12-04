package dev.silencebound.maxtech.lib;

import dev.silencebound.maxtech.lib.api.conduit.ConduitFaceModes;
import dev.silencebound.maxtech.lib.api.conduit.Conduits;
import dev.silencebound.maxtech.lib.api.conduit.model.ConduitParts;
import dev.silencebound.maxtech.lib.api.energy.EnergyNetworks;
import dev.silencebound.maxtech.lib.api.guide.GuideConfigValues;
import dev.silencebound.maxtech.lib.api.inventory.InventoryFactory;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.logic.ScriptNodes;
import dev.silencebound.maxtech.lib.logic.WatchKind;
import dev.silencebound.maxtech.lib.api.machine.MachineProcessFactory;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.net.Payloads;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.research.ResearchTrees;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.security.OwnerSecurity;
import dev.silencebound.maxtech.lib.api.transfer.TransferPortFactory;
import dev.silencebound.maxtech.lib.client.conduit.LibConduitParts;
import dev.silencebound.maxtech.lib.concurrent.WorkerPool;
import dev.silencebound.maxtech.lib.conduit.ConduitAttachments;
import dev.silencebound.maxtech.lib.config.ClientConfig;
import dev.silencebound.maxtech.lib.config.LibConfigFactory;
import dev.silencebound.maxtech.lib.config.ServerConfig;
import dev.silencebound.maxtech.lib.content.LibConduits;
import dev.silencebound.maxtech.lib.energy.LevelEnergy;
import dev.silencebound.maxtech.lib.gui.transfer.CraftingGridMenus;
import dev.silencebound.maxtech.lib.highlight.Highlights;
import dev.silencebound.maxtech.lib.inventory.LibInventoryFactory;
import dev.silencebound.maxtech.lib.level.LevelState;
import dev.silencebound.maxtech.lib.machine.LibMachineProcess;
import dev.silencebound.maxtech.lib.machine.MachineTasks;
import dev.silencebound.maxtech.lib.multiblock.LibMultiblocks;
import dev.silencebound.maxtech.lib.multiblock.PreviewService;
import dev.silencebound.maxtech.lib.level.LevelState;
import dev.silencebound.maxtech.lib.network.NetworkBootstrap;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.PlatformPayloads;
import dev.silencebound.maxtech.lib.profile.LibProfiler;
import dev.silencebound.maxtech.lib.registry.ModContent;
import dev.silencebound.maxtech.lib.research.ResearchPayloads;
import dev.silencebound.maxtech.lib.resource.LibResourceTags;
import dev.silencebound.maxtech.lib.save.LegacySavedData;
import dev.silencebound.maxtech.lib.save.SavedDataFiles;
import dev.silencebound.maxtech.lib.schedule.LevelTasks;
import dev.silencebound.maxtech.lib.showcase.ShowcaseServer;
import dev.silencebound.maxtech.lib.transfer.LibTransferPorts;
import dev.silencebound.maxtech.lib.transfer.PortRegistry;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * MaxTech Lib: the shared code every MaxTech mod builds on, with no player-facing content of its own apart from shared
 * conduit tools (ADR-0014).
 */
public final class MaxtechLib {
    public static final String MOD_ID = "maxtech_lib";

    private MaxtechLib() {
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** Called once from the loader entrypoint during mod construction, before any other MaxTech mod's. */
    public static void init() {
        // Resolve the platform now so a missing or duplicate implementation fails at startup, not on first use.
        Platform.get();
        LibConfigFactory.install();
        SavedDataFiles.install();
        Registrars.setFactory(new Registrars.Factory() {
            @Override
            public <R> Registrar<R> create(String modId, ResourceKey<? extends Registry<R>> registry) {
                return Platform.get().registry().registrar(modId, registry);
            }
        });
        Payloads.setBackend(new PlatformPayloads(Platform.get().network()));
        ResearchPayloads.register();
        ShowcaseServer.register();
        Conduits.setFactory(new LibConduits());
        ConduitParts.setFactory(new LibConduitParts());
        InventoryFactory.install(new LibInventoryFactory());
        LibResourceTags.register();
        TransferPortFactory.install(new LibTransferPorts());
        MachineProcessFactory.install(LibMachineProcess.FACTORY);
        Multiblocks.setBackend(new LibMultiblocks());
        ServerConfig.register();
        OwnerSecurity.setOpsBypassSource(() -> ServerConfig.loadedOr(ServerConfig.OPS_BYPASS_OWNERSHIP, true));
        EnergyNetworks.setFeRateSource(ServerConfig::feRate);
        ClientConfig.register();
        ModContent.init();
        Highlights.register();
        CraftingGridMenus.register();
        PreviewService.register();
        LevelState.bootstrap();
        NetworkBootstrap.bootstrap();
        ConduitAttachments.bootstrap();
        LevelTasks.bootstrap();
        LibProfiler.bootstrap();
        PortRegistry.bootstrap();
        MachineTasks.bootstrap();
        LevelEnergy.bootstrap();
        WorkerPool.bootstrap();
        ResearchTrees.setDataSource(LegacySavedData::computeIfAbsent);
        Platform.get().lifecycle().onServerStopped(server -> ResearchTrees.serverStopped());
        GuideConfigValues.register(MOD_ID, ServerConfig.guideSource());
        // Other mods register conduit types too, so check them all once registration is over.
        Platform.get().lifecycle().onCommonSetup(MOD_ID, ConduitFaceModes::validateRegistered);
        // Mods register resource types during construction, which is over for every mod by common setup.
        Platform.get().lifecycle().onCommonSetup(MOD_ID, ResourceTypes::freeze);
        WatchKind.registerAll();
        // Logic node types and sensor readings likewise; saved rules load with worlds, after this.
        Platform.get().lifecycle().onCommonSetup(MOD_ID, LogicRegistry::freeze);
        // Script node types too: KubeJS runs its startup scripts while it is constructed, possibly before other mods.
        Platform.get().lifecycle().onCommonSetup(MOD_ID, ScriptNodes::close);
    }
}
