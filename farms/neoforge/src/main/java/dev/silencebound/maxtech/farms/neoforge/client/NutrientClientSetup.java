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
 * The media's look: vanilla's water sprites with a tint per tier (pale green, orange, violet; deep violet for
 * nucleotide gel), a placeholder until the FM8 textures pass. Lib's tank gauges read the same textures, so the gauges
 * are pale green too. Client only.
 * <p>
 * One client fluid type extension per medium's fluid type, with the same sprites and a constant tint.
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
        register(event, NutrientFluids.of(MediumTier.BASIC), NutrientFluids.BASIC_TINT);
        register(event, NutrientFluids.of(MediumTier.ENRICHED), NutrientFluids.ENRICHED_TINT);
        register(event, NutrientFluids.of(MediumTier.ADVANCED), NutrientFluids.ADVANCED_TINT);
        register(event, NutrientFluids.GEL, NutrientFluids.GEL_TINT);
    }

    private static void register(RegisterClientExtensionsEvent event, NutrientFluids.Medium medium, int tint) {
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
        }, medium.type().get());
    }
}
