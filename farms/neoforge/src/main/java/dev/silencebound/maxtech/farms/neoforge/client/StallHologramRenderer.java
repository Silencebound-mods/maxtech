package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.animal.AnimalYield;
import dev.silencebound.maxtech.farms.rack.RackLook;
import dev.silencebound.maxtech.farms.stall.StallBlock;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.stall.StallLook;
import dev.silencebound.maxtech.farms.stall.StallPanel;
import dev.silencebound.maxtech.farms.stall.StallPanelLines;
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlockEntity;
import dev.silencebound.maxtech.farms.vat.VatPanelLines;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.jspecify.annotations.Nullable;

/**
 * Draws a stall row's hologram (FM6 item 3d, mockup H2) from the panel its controller received ({@link StallPanel}), as
 * {@link RackHologramRenderer} does. The panel of the stall under the crosshair shows the animal, its status, the cycle
 * bar and the icons of the products a cycle makes; products that are skipped are named in short lines under the icons
 * ({@link StallPanelLines}). The panel and the marker stand on the stall's gate like a sign, facing the aisle (FM6 item
 * 3e, mockup Ha); the crosshair on either half counts as on the stall. Client render thread only.
 */
final class StallHologramRenderer extends RackHologramRenderer<StallRowControllerBlockEntity, StallPanel> {

    StallHologramRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    RackLook<StallPanel> look(StallRowControllerBlockEntity controller) {
        return controller.look();
    }

    @Override
    long plotAt(Level level, BlockPos hit) {
        return StallBlock.stallPos(level.getBlockState(hit), hit).asLong();
    }

    @Override
    List<VatPanelLines.Line> summaryLines(StallPanel panel, int nextSeconds) {
        return StallPanelLines.summary(panel, nextSeconds);
    }

    @Override
    void layoutPlot(StallPanel panel, int index, Part<StallPanel> part, int widthPixels) {
        ResourceLocation id = panel.animal(index);
        Component name = id == null ? Component.empty() : BuiltInRegistries.ENTITY_TYPE.get(id).getDescription();
        part.layout = hologram.layout(
                StallPanelLines.stall(panel, index, name, item -> BuiltInRegistries.ITEM.get(item).getDescription()),
                widthPixels);
        int fit = VatHologram.iconsFit(widthPixels);
        ItemStack[] icons = new ItemStack[Math.min(fit, StallPanelLines.made(panel, index))];
        int made = 0;
        for (int i = 0; i < panel.productCount(index) && made < icons.length; i++) {
            AnimalYield.Outcome outcome = panel.productOutcome(index, i);
            if (outcome != AnimalYield.Outcome.NO_CARD && outcome != AnimalYield.Outcome.NO_CONTAINER) {
                icons[made++] = new ItemStack(BuiltInRegistries.ITEM.get(panel.productItem(index, i)));
            }
        }
        part.icons = icons;
    }

    @Override
    void paintExtras(Part<StallPanel> part, PoseStack pose, MultiBufferSource buffers, float height) {
        hologram.paintIcons(part.layout, part.icons, part.icons.length, pose, buffers, height);
    }

    @Override
    float plotPanelRise() {
        return StallLook.SIGN_RISE;
    }

    @Override
    float markerRise() {
        return StallLook.MARKER_RISE;
    }

    @Override
    @Nullable
    Direction plotFacing(Level level, long pos) {
        BlockState state = level.getBlockState(BlockPos.of(pos));
        return state.getBlock() instanceof StallBlock ? state.getValue(StallBlock.FACING) : null;
    }

    @Override
    float plotShift(Level level, long pos) {
        BlockState state = level.getBlockState(BlockPos.of(pos));
        return state.getBlock() instanceof StallBlock ? (StallBlock.sizeOf(state).width() - 1) * 0.5F : 0F;
    }

    @Override
    float plotFront() {
        return StallLook.SIGN_FRONT;
    }

    @Override
    int plotWidthPixels() {
        return StallLook.SIGN_WIDTH_PIXELS;
    }

    /** Registers the renderer. Client only. */
    @EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
    static final class Setup {
        private Setup() {
        }

        @SubscribeEvent
        static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(StallContent.CONTROLLER_ENTITY.get(), StallHologramRenderer::new);
        }
    }
}
