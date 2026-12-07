package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.jspecify.annotations.Nullable;

/**
 * Draws the culture inside a mineral vat (mockup FM4 5A): the bed's ore with its living specimen on top, small and
 * still, in the gel. Nothing is drawn for an empty vat, and nothing is ticked: it is two block models a frame. Client
 * render thread only.
 */
final class MineralVatRenderer implements BlockEntityRenderer<MineralVatBlockEntity> {
    /** Where the ore stands: on the vat's floor, which is three pixels up. */
    private static final float FLOOR = 3.2F / 16F;
    private static final float ORE_SIZE = 0.3F;
    private static final float SPECIMEN_SIZE = 0.42F;

    private final BlockRenderDispatcher blocks;
    /** The mineral {@link #ore} and {@link #specimen} were looked up for. */
    private @Nullable ResourceLocation known;
    private @Nullable BlockState ore;
    private @Nullable BlockState specimen;

    MineralVatRenderer(BlockEntityRendererProvider.Context context) {
        this.blocks = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(MineralVatBlockEntity vat, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int packedLight, int packedOverlay) {
        ResourceLocation mineral = vat.shownMineral().orElse(null);
        if (mineral == null) {
            return;
        }
        if (!mineral.equals(known)) {
            known = mineral;
            ore = null;
            specimen = null;
            for (MineralBed bed : MineralBed.values()) {
                if (BedContent.specimen(bed).id().equals(mineral)) {
                    ore = bed.oreBlock().defaultBlockState();
                    specimen = BedContent.specimen(bed).get().defaultBlockState();
                }
            }
        }
        if (ore == null || specimen == null) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5F - ORE_SIZE / 2, FLOOR, 0.5F - ORE_SIZE / 2);
        pose.pushPose();
        pose.scale(ORE_SIZE, ORE_SIZE, ORE_SIZE);
        blocks.renderSingleBlock(ore, pose, buffers, packedLight, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        pose.translate((ORE_SIZE - SPECIMEN_SIZE) / 2, ORE_SIZE, (ORE_SIZE - SPECIMEN_SIZE) / 2);
        pose.scale(SPECIMEN_SIZE, SPECIMEN_SIZE, SPECIMEN_SIZE);
        blocks.renderSingleBlock(specimen, pose, buffers, packedLight, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    /** Registers the renderer. Client only. */
    @EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
    static final class Setup {
        private Setup() {
        }

        @SubscribeEvent
        static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(MineralVatContent.MINERAL_VAT_ENTITY.get(), MineralVatRenderer::new);
        }
    }
}
