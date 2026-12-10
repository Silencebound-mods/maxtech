package dev.silencebound.maxtech.farms.neoforge.client;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.rack.RackLook;
import dev.silencebound.maxtech.farms.rack.RackPanel;
import dev.silencebound.maxtech.farms.rack.RackPanelLines;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilRackControllerBlockEntity;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlock;
import dev.silencebound.maxtech.farms.vat.VatPanelLines;
import java.util.List;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Draws a soil rack's hologram (FM5 item 3d, mockup B5) from the panel its controller received ({@link RackPanel}), as
 * {@link RackHologramRenderer} does: the plot panel shows the plant's name, its status and the cycle bar, and stands in
 * the plant's cell. The panel shows while the crosshair is on the tray block itself (the plant is not a block, and
 * posts do not count). Client render thread only.
 */
final class RackRenderer extends RackHologramRenderer<SoilRackControllerBlockEntity, RackPanel> {
    /** Where a plot's panel and marker stand above the tray's block: in the plant's cell. */
    private static final float PLOT_PANEL_RISE = 1.05F;
    private static final float MARKER_RISE = 1.15F;

    RackRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    RackLook<RackPanel> look(SoilRackControllerBlockEntity controller) {
        return controller.look();
    }

    /** Either half of a unit is its plot, filed under the tray's position. */
    @Override
    long plotAt(Level level, BlockPos hit) {
        return SoilTrayBlock.plotPos(level.getBlockState(hit), hit).asLong();
    }

    @Override
    List<VatPanelLines.Line> summaryLines(RackPanel panel, int nextSeconds) {
        return RackPanelLines.summary(panel, nextSeconds);
    }

    @Override
    void layoutPlot(RackPanel panel, int index, Part<RackPanel> part, int widthPixels) {
        ResourceLocation id = panel.plant(index);
        Component name = id == null
                ? Component.translatable(RackPanelLines.EMPTY_PLOT_KEY)
                : BuiltInRegistries.BLOCK.get(id).getName();
        part.layout = hologram.layout(RackPanelLines.plot(panel, index, name), widthPixels);
    }

    @Override
    float plotPanelRise() {
        return PLOT_PANEL_RISE;
    }

    @Override
    float markerRise() {
        return MARKER_RISE;
    }

    /** Registers the renderer. Client only. */
    @EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
    static final class Setup {
        private Setup() {
        }

        @SubscribeEvent
        static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(SoilRackContent.CONTROLLER_ENTITY.get(), RackRenderer::new);
        }
    }
}
