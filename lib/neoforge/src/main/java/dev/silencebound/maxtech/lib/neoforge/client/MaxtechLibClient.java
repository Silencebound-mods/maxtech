package dev.silencebound.maxtech.lib.neoforge.client;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.client.gui.Accent;
import dev.silencebound.maxtech.lib.api.client.gui.Motion;
import dev.silencebound.maxtech.lib.api.client.gui.tab.ScreenSettings;
import dev.silencebound.maxtech.lib.api.client.gui.TextScale;
import dev.silencebound.maxtech.lib.api.client.hologram.Holograms;
import dev.silencebound.maxtech.lib.api.client.resource.ResourceLooks;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.text.Tooltips;
import dev.silencebound.maxtech.lib.client.conduit.ConduitLooks;
import dev.silencebound.maxtech.lib.client.menu.ToolkitScreen;
import dev.silencebound.maxtech.lib.client.tooltip.RichTooltips;
import dev.silencebound.maxtech.lib.conduit.ContentsPacking;
import dev.silencebound.maxtech.lib.config.ClientConfig;
import dev.silencebound.maxtech.lib.menu.LibMenus;
import dev.silencebound.maxtech.lib.neoforge.MaxtechLibNeoForge;
import dev.silencebound.maxtech.lib.neoforge.compat.arsnouveau.ArsSourceLook;
import dev.silencebound.maxtech.lib.neoforge.compat.mekanism.MekanismChemicalLook;
import dev.silencebound.maxtech.lib.neoforge.compat.thaumaturge.ThaumaturgeEssentiaLook;
import dev.silencebound.maxtech.lib.neoforge.guide.LibGuides;
import java.util.List;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;

/**
 * Lib's client-only entrypoint. FML constructs it after the common one, during mod construction; client-only
 * registration that must happen then (screens, before client setup) goes here.
 */
@Mod(value = MaxtechLib.MOD_ID, dist = Dist.CLIENT)
public final class MaxtechLibClient {
    /** Top sections of Lib's config files, most often changed first. */
    private static final List<String> CONFIG_ORDER = List.of("gui", "overlay", "text", "tooltips", "accessibility",
            "highlights", "holograms", "facades", "energy", "networks", "security", "scheduler", "sync", "workers");

    public MaxtechLibClient(ModContainer container) {
        ConfigScreens.register(container, CONFIG_ORDER);
        TextScale.setOptionSource(ClientConfig::textScale);
        Accent.setThemeSource(ClientConfig::guiTheme);
        Motion.setLevelSource(ClientConfig::guiMotion);
        ScreenSettings.setWriters(ClientConfig::setGuiTheme, ClientConfig::setGuiMotion);
        Holograms.setLimits(ClientConfig::hologramViewDistance, ClientConfig::hologramsPerChunk);
        Holograms.setShownSource(ClientConfig::hologramsShown);
        ResourceLooks.register(ResourceTypes.FLUID, new NeoForgeFluidLook());
        if (ModList.get().isLoaded(MaxtechLibNeoForge.MEKANISM)) {
            MekanismChemicalLook.register();
        }
        if (ModList.get().isLoaded(MaxtechLibNeoForge.ARS_NOUVEAU)) {
            ArsSourceLook.register();
        }
        if (ModList.get().isLoaded(MaxtechLibNeoForge.THAUMATURGE)) {
            ThaumaturgeEssentiaLook.register();
        }
        ContentsPacking.install(ConduitLooks::pack);
        // Before any addon's construction, where toolkit menus register.
        LibMenus.bindScreensWith(ToolkitScreen::bind);
        // Before any addon's construction too, where mods declare their guides (Guides.register).
        LibGuides.install();
        // Before any item tooltip is built.
        Tooltips.bindClient(RichTooltips::offer);
        ShowcaseClientSetup.init();
    }
}
