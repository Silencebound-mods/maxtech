package dev.silencebound.maxtech.lib.neoforge.compat.rei;

import dev.silencebound.maxtech.lib.neoforge.client.ScreenSettingsClient;
import java.util.ArrayList;
import java.util.List;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.screen.ExclusionZones;
import me.shedaniel.rei.forge.REIPluginClient;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;

/**
 * Lib's REI plugin: keeps REI's overlay clear of the side tab column and open flyout of every MaxTech container screen
 * (the counterpart of the JEI and EMI exclusions). REI finds it by its annotation and loads it only when REI is
 * installed. Client only.
 */
@REIPluginClient
public final class LibReiPlugin implements REIClientPlugin {
    /** REI matches a provider's class with {@code isAssignableFrom}, so one provider covers every container screen. */
    @Override
    public void registerExclusionZones(ExclusionZones zones) {
        zones.register(AbstractContainerScreen.class, screen -> {
            List<Rect2i> areas = ScreenSettingsClient.tabAreasOf(screen);
            List<Rectangle> out = new ArrayList<>(areas.size());
            for (Rect2i area : areas) {
                out.add(new Rectangle(area.getX(), area.getY(), area.getWidth(), area.getHeight()));
            }
            return out;
        });
    }
}
