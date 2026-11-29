package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterFluidModelsEvent;
import net.neoforged.neoforge.client.fluid.FluidTintSources;

/**
 * The media's look: vanilla's water sprites with a tint per tier (pale green, orange, violet), a placeholder until the
 * FM8 textures pass. Lib's tank gauges read the same model, so the gauges are pale green too. Client only.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
final class NutrientClientSetup {
    private NutrientClientSetup() {
    }

    @SubscribeEvent
    static void registerFluidModels(RegisterFluidModelsEvent event) {
        register(event, MediumTier.BASIC, NutrientFluids.BASIC_TINT);
        register(event, MediumTier.ENRICHED, NutrientFluids.ENRICHED_TINT);
        register(event, MediumTier.ADVANCED, NutrientFluids.ADVANCED_TINT);
    }

    private static void register(RegisterFluidModelsEvent event, MediumTier tier, int tint) {
        FluidModel.Unbaked model = new FluidModel.Unbaked(
                new Material(Identifier.withDefaultNamespace("block/water_still")),
                new Material(Identifier.withDefaultNamespace("block/water_flow")),
                new Material(Identifier.withDefaultNamespace("block/water_overlay")), FluidTintSources.constant(tint));
        NutrientFluids.Medium medium = NutrientFluids.of(tier);
        event.register(model, medium.source().get(), medium.flowing().get());
    }
}
