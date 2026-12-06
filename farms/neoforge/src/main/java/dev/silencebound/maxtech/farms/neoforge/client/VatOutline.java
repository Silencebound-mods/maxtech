package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import org.jspecify.annotations.Nullable;

/**
 * The selection outline of a gel vat: one box round the whole cage instead of the single block under the crosshair, so
 * a formed vat does not show the seams between its blocks when looked at. The vat's renderer hands over the box of the
 * vat the player looks at ({@link #show}) while it draws it; the block outline is drawn after the block entities, so
 * the box is there when the highlight event comes. Client render thread only.
 */
final class VatOutline {
    /** The box of the vat looked at, in world coordinates; null until one was. */
    private static @Nullable AABB box;

    private VatOutline() {
    }

    /** Remembers {@code vat} as the box to outline while the player looks at one of its blocks. */
    static void show(AABB vat) {
        box = vat;
    }

    /** Replaces the single-block outline of a cage block by the outline of its whole vat. */
    @EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
    static final class Setup {
        private Setup() {
        }

        @SubscribeEvent
        static void highlight(RenderHighlightEvent.Block event) {
            AABB vat = box;
            BlockHitResult hit = event.getTarget();
            Level level = Minecraft.getInstance().level;
            if (vat == null || level == null || hit.getType() != HitResult.Type.BLOCK) {
                return;
            }
            BlockPos at = hit.getBlockPos();
            if (!vat.contains(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5)
                    || !level.getBlockState(at).is(FarmsContent.VAT_CAGE.get())) {
                return;
            }
            Vec3 camera = event.getCamera().getPosition();
            PoseStack pose = event.getPoseStack();
            VertexConsumer lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
            LevelRenderer.renderLineBox(pose, lines, vat.move(-camera.x, -camera.y, -camera.z), 0F, 0F, 0F, 0.4F);
            event.setCanceled(true);
        }
    }
}
