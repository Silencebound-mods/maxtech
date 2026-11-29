// port-override: base=5729e85c40658bcc
package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/**
 * The media's look: vanilla's water sprites with a tint per tier (pale green, orange, violet), a placeholder until the
 * FM8 textures pass. Lib's tank gauges read the same textures, so the gauges are pale green too. Client only.
 * <p>
 * 1.21.1 port: 26.1's fluid models ({@code RegisterFluidModelsEvent}) are NeoForge 21.1's client fluid type extensions,
 * one per medium's fluid type, with the same sprites and constant tint.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
final class NutrientClientSetup {
    private static final ResourceLocation STILL = ResourceLocation.withDefaultNamespace("block/water_still");
    private static final ResourceLocation FLOW = ResourceLocation.withDefaultNamespace("block/water_flow");
    private static final ResourceLocation OVERLAY = ResourceLocation.withDefaultNamespace("block/water_overlay");

    private NutrientClientSetup() {
    }

    @SubscribeEvent
    static void registerFluidModels(RegisterClientExtensionsEvent event) {
        register(event, MediumTier.BASIC, NutrientFluids.BASIC_TINT);
        register(event, MediumTier.ENRICHED, NutrientFluids.ENRICHED_TINT);
        register(event, MediumTier.ADVANCED, NutrientFluids.ADVANCED_TINT);
    }

    private static void register(RegisterClientExtensionsEvent event, MediumTier tier, int tint) {
        event.registerFluidType(new IClientFluidTypeExtensions() {
            @Override
            public ResourceLocation getStillTexture() {
                return STILL;
            }

            @Override
            public ResourceLocation getFlowingTexture() {
                return FLOW;
            }

            @Override
            public ResourceLocation getOverlayTexture() {
                return OVERLAY;
            }

            @Override
            public int getTintColor() {
                return tint;
            }
        }, NutrientFluids.of(tier).type().get());
    }
}
