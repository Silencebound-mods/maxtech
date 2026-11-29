package dev.silencebound.maxtech.farms.neoforge.compat.rei;

import dev.silencebound.maxtech.farms.sampler.SamplerUpgradeRecipe;
import java.util.List;
import java.util.Optional;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.common.util.EntryIngredients;
import me.shedaniel.rei.forge.REIPluginClient;
import me.shedaniel.rei.plugin.common.displays.crafting.DefaultCustomShapelessDisplay;

/**
 * Farms' REI plugin: the sampler upgrades, a special crafting recipe REI cannot draw, as shapeless crafting displays.
 * REI finds it by its annotation and loads it only when REI is installed. Client only.
 */
@REIPluginClient
public final class FarmsReiPlugin implements REIClientPlugin {
    @Override
    public void registerDisplays(DisplayRegistry registry) {
        for (SamplerUpgradeRecipe.Display display : SamplerUpgradeRecipe.displays()) {
            registry.add(DefaultCustomShapelessDisplay.simple(
                    List.of(EntryIngredients.of(display.sampler()), EntryIngredients.of(display.upgrade())),
                    List.of(EntryIngredients.of(display.result())), Optional.of(display.id())));
        }
    }
}
