package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.vat.VatCageBlockEntity;
import dev.silencebound.maxtech.farms.vat.VatLook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Draws a gel vat over its whole cage from the core block (FM3 item 7a): the gel filling the box while it holds a
 * specimen, and the collar, a lit ring along the box's bottom edges in the state colour (dim idle, mint running, amber
 * when something keeps it from running). Only a filled box gets either. Every other cage block draws nothing here; its
 * bars are its baked model. A few quads per vat; nothing animates.
 */
final class VatCageRenderer implements BlockEntityRenderer<VatCageBlockEntity> {
    private static final ResourceLocation GEL = MaxtechFarms.id("block/vat_gel");
    private static final ResourceLocation COLLAR = MaxtechFarms.id("block/vat_collar");
    /** Collar colours by {@link VatLook#tone}: idle, running, warn (the mockup's dim, mint and amber). */
    private static final int[] COLLAR_COLOURS = {0xFF4E5C58, 0xFF6EF0C0, 0xFFF0B040};
    /** The collar's height and depth, two pixels like the bars. */
    private static final float COLLAR_SIZE = 2.0F / 16.0F;
    /** How far the collar stands out of the cage and the gel stays inside it, so neither fights the bars. */
    private static final float GAP = 0.004F;

    VatCageRenderer() {
    }

    @Override
    public void render(VatCageBlockEntity cage, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
            int packedLight, int packedOverlay) {
        int[] look = cage.look();
        if (look == null || !VatLook.box(look[0])) {
            return;
        }
        float x0 = look[1];
        float y0 = look[2];
        float z0 = look[3];
        float x1 = x0 + look[4];
        float y1 = y0 + look[5];
        float z1 = z0 + look[6];
        PoseStack.Pose pose = poseStack.last();
        if (VatLook.gel(look[0])) {
            VertexConsumer gel = buffers.getBuffer(Sheets.translucentCullBlockSheet());
            box(gel, pose, sprite(GEL), 0xFFFFFFFF, packedLight, x0 + GAP, y0 + GAP, z0 + GAP, x1 - GAP, y1 - GAP,
                    z1 - GAP);
        }
        int tone = VatLook.tone(look[0]);
        int light = tone == VatLook.IDLE ? packedLight : LightTexture.FULL_BRIGHT;
        int colour = COLLAR_COLOURS[Math.clamp(tone, 0, COLLAR_COLOURS.length - 1)];
        VertexConsumer collar = buffers.getBuffer(Sheets.cutoutBlockSheet());
        TextureAtlasSprite white = sprite(COLLAR);
        float bx0 = x0 - GAP;
        float bz0 = z0 - GAP;
        float bx1 = x1 + GAP;
        float bz1 = z1 + GAP;
        float top = y0 + COLLAR_SIZE;
        box(collar, pose, white, colour, light, bx0, y0 - GAP, bz0, bx1, top, z0 + COLLAR_SIZE);
        box(collar, pose, white, colour, light, bx0, y0 - GAP, z1 - COLLAR_SIZE, bx1, top, bz1);
        box(collar, pose, white, colour, light, bx0, y0 - GAP, bz0, x0 + COLLAR_SIZE, top, bz1);
        box(collar, pose, white, colour, light, x1 - COLLAR_SIZE, y0 - GAP, bz0, bx1, top, bz1);
    }

    @Override
    public AABB getRenderBoundingBox(VatCageBlockEntity cage) {
        int[] look = cage.look();
        BlockPos pos = cage.getBlockPos();
        if (look == null) {
            return new AABB(pos);
        }
        double x = pos.getX() + look[1];
        double y = pos.getY() + look[2];
        double z = pos.getZ() + look[3];
        return new AABB(x, y, z, x + look[4], y + look[5], z + look[6]).inflate(GAP);
    }

    private static TextureAtlasSprite sprite(ResourceLocation id) {
        return Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(id);
    }

    /** The six faces of a box, outward, each over the whole sprite. */
    private static void box(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite sprite, int colour, int light,
            float x0, float y0, float z0, float x1, float y1, float z1) {
        float u0 = sprite.getU0();
        float u1 = sprite.getU1();
        float v0 = sprite.getV0();
        float v1 = sprite.getV1();
        // Down, up, north, south, west, east.
        quad(out, pose, colour, light, u0, v0, u1, v1, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(out, pose, colour, light, u0, v0, u1, v1, 0, 1, 0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
        quad(out, pose, colour, light, u0, v0, u1, v1, 0, 0, -1, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0);
        quad(out, pose, colour, light, u0, v0, u1, v1, 0, 0, 1, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1);
        quad(out, pose, colour, light, u0, v0, u1, v1, -1, 0, 0, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1);
        quad(out, pose, colour, light, u0, v0, u1, v1, 1, 0, 0, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0);
    }

    private static void quad(VertexConsumer out, PoseStack.Pose pose, int colour, int light, float u0, float v0,
            float u1, float v1, float nx, float ny, float nz, float ax, float ay, float az, float bx, float by,
            float bz, float cx, float cy, float cz, float dx, float dy, float dz) {
        vertex(out, pose, colour, light, u0, v0, nx, ny, nz, ax, ay, az);
        vertex(out, pose, colour, light, u0, v1, nx, ny, nz, bx, by, bz);
        vertex(out, pose, colour, light, u1, v1, nx, ny, nz, cx, cy, cz);
        vertex(out, pose, colour, light, u1, v0, nx, ny, nz, dx, dy, dz);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, int colour, int light, float u, float v,
            float nx, float ny, float nz, float x, float y, float z) {
        out.addVertex(pose, x, y, z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, nx, ny, nz);
    }

    /** Registers the renderer. Client only. */
    @EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
    static final class Setup {
        private Setup() {
        }

        @SubscribeEvent
        static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(FarmsContent.VAT_CAGE_ENTITY.get(), context -> new VatCageRenderer());
        }
    }
}
