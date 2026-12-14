package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.vat.QuadCut;
import dev.silencebound.maxtech.farms.vat.VatCage;
import dev.silencebound.maxtech.farms.vat.VatControllerBlock;
import dev.silencebound.maxtech.farms.vat.VatControllerBlockEntity;
import dev.silencebound.maxtech.farms.vat.VatLook;
import dev.silencebound.maxtech.farms.vat.VatPanel;
import dev.silencebound.maxtech.farms.vat.VatSize;
import dev.silencebound.maxtech.farms.vat.VatSizes;
import dev.silencebound.maxtech.lib.api.client.hologram.HologramPainter;
import dev.silencebound.maxtech.lib.api.client.hologram.Holograms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/**
 * Draws a gel vat over its whole cage from its controller (FM3 items 7b and 11). On the controller's screen: the
 * specimen's mob's head (its spawn egg for a mob without one) and a status light in the state colour (dim idle, mint
 * running, amber when something keeps it from running). Over a formed vat (one controller, placed right, a filled box):
 * a dark metal plate on the floor, thin bars on the box's side and top edges, the collar, a lit ring along the bottom
 * edges, and, while it holds a specimen, the gel and the mob facing the controller, built part by part behind a rising
 * scan line over the whole cycle and frozen where it was while the vat does not run; with the vat's inside view off
 * none of the mob is built or drawn. With its hologram on, the mint panel ({@link VatHologram}) stands above the box
 * over the side the settings name, relative to the controller's front, never turned to the player; it lights while the
 * player looks at any of the vat's blocks and a moment after, or always ({@link MachineDisplay}). Each vat keeps its
 * {@link VatView} (the mob, the panel's lines) in its controller's render data, made again only when the vat's values
 * change, so a frame allocates nothing of its own.
 */
final class VatCageRenderer implements BlockEntityRenderer<VatControllerBlockEntity>, HologramPainter<VatView> {
    private static final ResourceLocation GEL = MaxtechFarms.id("block/vat_gel");
    private static final ResourceLocation WHITE = MaxtechFarms.id("block/vat_collar");
    private static final ResourceLocation FLOOR = MaxtechFarms.id("block/vat_floor");
    /** Collar and status light colours by {@link VatLook#tone}: idle, running, warn (the mockup's dim, mint, amber). */
    private static final int[] TONE_COLOURS = {0xFF4E5C58, 0xFF6EF0C0, 0xFFF0B040};
    /** The collar's height and depth, two pixels like the bars. */
    private static final float COLLAR_SIZE = 2.0F / 16.0F;
    /** The floor plate's height: as high as the collar, which rings it. */
    private static final float FLOOR_HEIGHT = 2.0F / 16.0F;
    /** The bars' width (3B: thin), and how far they stand out of the cage so they do not fight its painted frame. */
    private static final float BAR = 2.0F / 16.0F;
    private static final float BAR_OUT = 0.25F / 16.0F;
    private static final int BAR_COLOUR = 0xFF96A2A6;
    /** How far the collar stands out of the cage and the gel stays inside it, so neither fights the bars. */
    private static final float GAP = 0.004F;
    /** How far the panel stands in front of the face it turns to, in blocks. */
    private static final float PANEL_FRONT = 0.1F;
    /** The gel's tint over the mob: a light wash, so the mob keeps its own colours. */
    private static final int GEL_COLOUR = 0x60FFFFFF;
    /** The least block light the mob is drawn with, so a vat in a dark room still shows its mob's colours. */
    private static final int MOB_MIN_LIGHT = 12;
    /** How far the panel stands above the box. */
    private static final float PANEL_RISE = 0.1F;
    /** How far an untagged modded mob may be turned from the side it faces, so its model has the box's diagonal. */
    private static final float DIAGONAL = 45F;
    private static final int SCAN_COLOUR = 0x909FF5BD;
    private static final float SCAN_THICKNESS = 0.5F / 16.0F;
    private static final int SPARKS = 6;
    private static final float SPARK = 1.0F / 16.0F;
    private static final int SPARK_COLOUR = 0xFFD8FFE6;
    /** Where the controller's screen and light sit on its north face, in pixels from the block's west and bottom. */
    private static final float ICON_X = 8F / 16F;
    private static final float ICON_Y = 9.5F / 16F;
    private static final float ICON_SIZE = 7F / 16F;
    /** The mob's head on the screen: its larger side, and how far at most it stands out of the screen. */
    private static final float HEAD_SIZE = 6F / 16F;
    private static final float HEAD_DEPTH = 1.5F / 16F;
    private static final float LIGHT_X0 = 2F / 16F;
    private static final float LIGHT_X1 = 5F / 16F;
    private static final float LIGHT_Y0 = 2F / 16F;
    private static final float LIGHT_Y1 = 4F / 16F;
    /** How far the screen's lit parts stand in front of the controller's face. */
    private static final float SCREEN_OUT = 0.1F / 16F;

    private final EntityRenderDispatcher entities;
    private final ItemRenderer items;
    private final VatHologram hologram;
    /** Measures a vat's mob when it turns, to centre its model. */
    private final ModelBounds bounds = new ModelBounds();
    /** Passes on only the mob's parts below the scan line. */
    private final ScanClip clip = new ScanClip();

    VatCageRenderer(BlockEntityRendererProvider.Context context) {
        this.entities = context.getEntityRenderer();
        this.items = context.getItemRenderer();
        this.hologram = new VatHologram(context.getFont());
    }

    @Override
    public void render(VatControllerBlockEntity controller, float partialTick, PoseStack poseStack,
            MultiBufferSource buffers, int packedLight, int packedOverlay) {
        int[] look = controller.look();
        Level level = controller.getLevel();
        if (look == null || level == null) {
            if (controller.renderData() instanceof VatView view) {
                view.drop();
            }
            return;
        }
        VatView view = VatView.of(controller);
        VatPanel panel = controller.panel();
        if (panel != null) {
            view.sync(panel, level, hologram);
        }
        BlockState state = controller.getBlockState();
        Direction facing = state.getBlock() instanceof VatControllerBlock
                ? state.getValue(VatControllerBlock.FACING)
                : Direction.NORTH;
        long gameTime = level.getGameTime();
        MachineDisplay display = controller.display();
        drawScreen(view, poseStack, buffers, facing, look[0], level);
        float x0 = look[1];
        float y0 = look[2];
        float z0 = look[3];
        float x1 = x0 + look[4];
        float y1 = y0 + look[5];
        float z1 = z0 + look[6];
        if (VatLook.box(look[0])) {
            TextureAtlasSprite white = sprite(WHITE);
            drawFloor(poseStack.last(), buffers, packedLight, look, sprite(FLOOR));
            drawBars(poseStack.last(), buffers, packedLight, white, x0, y0, z0, x1, y1, z1);
            if (VatLook.gel(look[0])) {
                if (display.drawsInside()) {
                    float built = panel == null ? 1F : panel.built(gameTime, partialTick);
                    boolean running = VatLook.tone(look[0]) == VatLook.RUNNING;
                    drawMob(view, poseStack, buffers, packedLight, look, facing, built, running,
                            (gameTime + partialTick) / 20F);
                }
                drawGel(poseStack.last(), buffers, packedLight, sprite(GEL), x0, y0, z0, x1, y1, z1);
            }
            drawCollar(poseStack.last(), buffers, packedLight, white, look[0], x0, y0, z0, x1, z1);
        }
        if (panel != null) {
            BlockPos pos = controller.getBlockPos();
            Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            double cx = camera.x - pos.getX();
            double cy = camera.y - pos.getY();
            double cz = camera.z - pos.getZ();
            placePanel(view, display.side().facing(facing), x0, z0, x1, y1, z1);
            boolean looked = lookedAt(level, pos, look);
            if (looked) {
                AABB outline = boxes(view, pos, look).outline();
                if (outline != null) {
                    VatOutline.show(outline);
                }
            }
            view.hologram.power(view.look.lit(display, looked, gameTime), gameTime);
            Holograms.draw(poseStack, buffers, view.hologram, cx, cy, cz, ChunkPos.asLong(pos), gameTime + partialTick,
                    this, view);
        }
    }

    /** The panel's content: the lines of the vat being drawn. */
    @Override
    public void paint(VatView view, PoseStack pose, MultiBufferSource buffers, float width, float height, float time) {
        hologram.paint(view, pose, buffers, height, time);
    }

    /**
     * The controller's flush screen (1A): the specimen's mob's head ({@link MobHead}; its spawn egg for a mob whose
     * model has no head) and the status light, lit, just in front of the face it shows to the side it faces. The
     * block's model is drawn for north; this turns the same way.
     */
    private void drawScreen(VatView view, PoseStack pose, MultiBufferSource buffers, Direction facing, int bits,
            Level level) {
        pose.pushPose();
        pose.translate(0.5F, 0F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(180F - facing.toYRot()));
        pose.translate(-0.5F, 0F, -0.5F);
        int tone = Math.clamp(VatLook.tone(bits), 0, TONE_COLOURS.length - 1);
        VertexConsumer lit = buffers.getBuffer(Sheets.cutoutBlockSheet());
        TextureAtlasSprite white = sprite(WHITE);
        PoseStack.Pose last = pose.last();
        float z = -SCREEN_OUT;
        quad(lit, last, TONE_COLOURS[tone], LightTexture.FULL_BRIGHT, white.getU0(), white.getV0(), white.getU1(),
                white.getV1(), 0, 0, -1, LIGHT_X1, LIGHT_Y1, z, LIGHT_X1, LIGHT_Y0, z, LIGHT_X0, LIGHT_Y0, z, LIGHT_X0,
                LIGHT_Y1, z);
        MobHead head = view.head(entities, bounds);
        if (head != null) {
            pose.translate(ICON_X, ICON_Y, z);
            head.draw(pose, buffers, HEAD_SIZE, HEAD_DEPTH, LightTexture.FULL_BRIGHT);
            pose.popPose();
            return;
        }
        ItemStack icon = view.icon();
        if (!icon.isEmpty()) {
            pose.translate(ICON_X, ICON_Y, z);
            // An item's front faces south: turn it to the screen's north face, and flatten it onto the screen.
            pose.mulPose(Axis.YP.rotationDegrees(180F));
            pose.scale(ICON_SIZE, ICON_SIZE, 0.01F);
            items.renderStatic(icon, ItemDisplayContext.GUI, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose,
                    buffers, level, 0);
        }
        pose.popPose();
    }

    /** The dark metal plate over the bottom layer's floor (2B), one plate per block so its texture tiles. */
    static void drawFloor(PoseStack.Pose pose, MultiBufferSource buffers, int light, int[] look,
            TextureAtlasSprite plate) {
        VertexConsumer out = buffers.getBuffer(Sheets.cutoutBlockSheet());
        float y0 = look[2] + GAP;
        // Just under the collar's top, which overlaps the plate's edge: level tops would fight.
        float y1 = look[2] + FLOOR_HEIGHT - GAP;
        for (int x = 0; x < look[4]; x++) {
            for (int z = 0; z < look[6]; z++) {
                float px = look[1] + x;
                float pz = look[3] + z;
                box(out, pose, plate, 0xFFFFFFFF, light, px, y0, pz, px + 1, y1, pz + 1);
            }
        }
    }

    /**
     * Thin bars (3B) along the box's four upright and four top edges, solid on every side so they show through the
     * glass from inside too; the lit collar is the bottom ring.
     */
    static void drawBars(PoseStack.Pose pose, MultiBufferSource buffers, int light, TextureAtlasSprite white, float x0,
            float y0, float z0, float x1, float y1, float z1) {
        VertexConsumer out = buffers.getBuffer(Sheets.cutoutBlockSheet());
        float ox0 = x0 - BAR_OUT;
        float oz0 = z0 - BAR_OUT;
        float ox1 = x1 + BAR_OUT;
        float oz1 = z1 + BAR_OUT;
        float top = y1 + BAR_OUT;
        float under = y1 - BAR;
        box(out, pose, white, BAR_COLOUR, light, ox0, y0, oz0, x0 + BAR, under, z0 + BAR);
        box(out, pose, white, BAR_COLOUR, light, x1 - BAR, y0, oz0, ox1, under, z0 + BAR);
        box(out, pose, white, BAR_COLOUR, light, ox0, y0, z1 - BAR, x0 + BAR, under, oz1);
        box(out, pose, white, BAR_COLOUR, light, x1 - BAR, y0, z1 - BAR, ox1, under, oz1);
        box(out, pose, white, BAR_COLOUR, light, ox0, under, oz0, ox1, top, z0 + BAR);
        box(out, pose, white, BAR_COLOUR, light, ox0, under, z1 - BAR, ox1, top, oz1);
        box(out, pose, white, BAR_COLOUR, light, ox0, under, z0 + BAR, x0 + BAR, top, z1 - BAR);
        box(out, pose, white, BAR_COLOUR, light, x1 - BAR, under, z0 + BAR, ox1, top, z1 - BAR);
    }

    /**
     * The specimen's mob (4C), facing the controller, with its drawn model centred over the box's floor plate (not its
     * feet: a cow's head reaches far in front of them), scaled down only for a box smaller than the mob's size (a
     * shrink card, a pack's smaller tag). An untagged modded mob stands turned by 45 degrees, where its box is widest,
     * when its model is narrower that way. Below {@code built} 1 only the parts under the scan line show, with the line
     * and, while the vat runs, a few sparks on it.
     */
    private void drawMob(VatView view, PoseStack pose, MultiBufferSource buffers, int light, int[] look,
            Direction facing, float built, boolean running, float seconds) {
        Entity mob = view.mob();
        if (mob == null) {
            return;
        }
        if (view.choosesDiagonal()) {
            view.face(0F);
            bounds.measure(entities, mob, 0F);
            float straight = bounds.footprint();
            view.face(DIAGONAL);
            bounds.measure(entities, mob, DIAGONAL);
            view.chooseDiagonal(straight, bounds.footprint());
        }
        // A mob's yaw: 0 faces south, 90 west, as Direction.toYRot.
        float mobYaw = facing.toYRot() + (view.diagonal() ? DIAGONAL : 0F);
        view.face(mobYaw);
        if (!view.measuredAt(mobYaw)) {
            bounds.measure(entities, mob, mobYaw);
            view.measured(mobYaw, bounds);
        }
        // The size the vat was made for: a tag's box, else the hitbox; a box smaller than that is a shrunk one.
        VatSize tagged = VatSizes.override(mob.getType()).orElse(null);
        float width = tagged == null ? mob.getBbWidth() : tagged.width();
        float height = tagged == null ? mob.getBbHeight() : tagged.height();
        float scale = VatSize.modelScale(look[4], look[5], look[6], width, height);
        float x0 = look[1];
        float y0 = look[2] + FLOOR_HEIGHT;
        float z0 = look[3];
        float x1 = x0 + look[4];
        float z1 = z0 + look[6];
        int lit = LightTexture.pack(Math.max(LightTexture.block(light), MOB_MIN_LIGHT), LightTexture.sky(light));
        pose.pushPose();
        pose.translate((x0 + x1) / 2, y0, (z0 + z1) / 2);
        pose.scale(scale, scale, scale);
        pose.translate(-view.centreX(), -view.floorY(), -view.centreZ());
        EntityRenderer<? super Entity> renderer = entities.getRenderer(mob);
        if (built >= 1F) {
            renderer.render(mob, mobYaw, 0F, pose, buffers, lit);
            pose.popPose();
            return;
        }
        // The line moves in steps of one model pixel (1/16 block in model space; the pose's scale carries it to the
        // drawn size), counted from the feet, so the mob grows row by row.
        float rawY = view.floorY() + built * (view.topY() - view.floorY());
        float scanY = QuadCut.snap(rawY, view.floorY(), 1F / 16F);
        // The pose holds no turn (the vat turns the mob through its yaw), so a model height maps straight to the
        // drawn one.
        Matrix4f matrix = pose.last().pose();
        renderer.render(mob, mobYaw, 0F, pose, clip.over(buffers, matrix.m11() * scanY + matrix.m31()), lit);
        clip.finish();
        pose.popPose();
        // The glowing line itself moves smoothly; only the mob's rows appear in steps.
        float lineY = y0 + (rawY - view.floorY()) * scale;
        VertexConsumer glow = buffers.getBuffer(Sheets.translucentCullBlockSheet());
        TextureAtlasSprite white = sprite(WHITE);
        box(glow, pose.last(), white, SCAN_COLOUR, LightTexture.FULL_BRIGHT, x0 + BAR, lineY, z0 + BAR, x1 - BAR,
                lineY + SCAN_THICKNESS, z1 - BAR);
        if (running) {
            drawSparks(pose.last(), buffers, white, (x0 + x1) / 2, lineY, (z0 + z1) / 2,
                    Math.min(x1 - x0, z1 - z0) * 0.35F, seconds);
        }
    }

    /** A few sparks circling on the scan line around ({@code cx}, {@code y}, {@code cz}), moved by the time. */
    private static void drawSparks(PoseStack.Pose pose, MultiBufferSource buffers, TextureAtlasSprite white, float cx,
            float y, float cz, float radius, float seconds) {
        VertexConsumer out = buffers.getBuffer(Sheets.cutoutBlockSheet());
        for (int i = 0; i < SPARKS; i++) {
            float angle = i * (Mth.TWO_PI / SPARKS) + seconds * 1.5F;
            float r = radius * (0.6F + 0.4F * Mth.sin(i * 1.3F + seconds * 2F));
            float sx = cx + Mth.cos(angle) * r;
            float sz = cz + Mth.sin(angle) * r;
            float sy = y + SPARK * Mth.sin(seconds * 6F + i * 2F);
            box(out, pose, white, SPARK_COLOUR, LightTexture.FULL_BRIGHT, sx - SPARK / 2, sy, sz - SPARK / 2,
                    sx + SPARK / 2, sy + SPARK, sz + SPARK / 2);
        }
    }

    /** The gel filling the box above the floor plate, just inside the cage. */
    static void drawGel(PoseStack.Pose pose, MultiBufferSource buffers, int light, TextureAtlasSprite gel, float x0,
            float y0, float z0, float x1, float y1, float z1) {
        box(buffers.getBuffer(Sheets.translucentCullBlockSheet()), pose, gel, GEL_COLOUR, light, x0 + GAP,
                y0 + FLOOR_HEIGHT, z0 + GAP, x1 - GAP, y1 - GAP, z1 - GAP);
    }

    static void drawCollar(PoseStack.Pose pose, MultiBufferSource buffers, int packedLight, TextureAtlasSprite white,
            int bits, float x0, float y0, float z0, float x1, float z1) {
        int tone = VatLook.tone(bits);
        int light = tone == VatLook.IDLE ? packedLight : LightTexture.FULL_BRIGHT;
        int colour = TONE_COLOURS[Math.clamp(tone, 0, TONE_COLOURS.length - 1)];
        VertexConsumer collar = buffers.getBuffer(Sheets.cutoutBlockSheet());
        float bx0 = x0 - GAP;
        float bz0 = z0 - GAP;
        float bx1 = x1 + GAP;
        float bz1 = z1 + GAP;
        float top = y0 + COLLAR_SIZE;
        // The inner sides stay just behind the uprights' inner sides, which start at the floor: level sides would
        // fight.
        float in = COLLAR_SIZE - GAP;
        box(collar, pose, white, colour, light, bx0, y0 - GAP, bz0, bx1, top, z0 + in);
        box(collar, pose, white, colour, light, bx0, y0 - GAP, z1 - in, bx1, top, bz1);
        box(collar, pose, white, colour, light, bx0, y0 - GAP, bz0, x0 + in, top, bz1);
        box(collar, pose, white, colour, light, x1 - in, y0 - GAP, bz0, bx1, top, bz1);
    }

    /**
     * Places the panel above the box, centred over the face on {@code side} (horizontal) and turned the way that face
     * looks, so it never stands over the pipes and tubes beside the vat.
     */
    private static void placePanel(VatView view, Direction side, float x0, float z0, float x1, float y1, float z1) {
        float y = y1 + PANEL_RISE;
        float cx = (x0 + x1) / 2;
        float cz = (z0 + z1) / 2;
        switch (side) {
            case EAST -> view.hologram.anchor(x1 + PANEL_FRONT, y, cz);
            case NORTH -> view.hologram.anchor(cx, y, z0 - PANEL_FRONT);
            case WEST -> view.hologram.anchor(x0 - PANEL_FRONT, y, cz);
            default -> view.hologram.anchor(cx, y, z1 + PANEL_FRONT);
        }
        view.hologram.size(view.panelWidth(), view.panelHeight()).angles(PanelSide.yaw(side), 0F);
    }

    /** Whether the player's crosshair is on one of the vat's blocks. */
    private static boolean lookedAt(Level level, BlockPos core, int[] look) {
        HitResult hit = Minecraft.getInstance().hitResult;
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }
        BlockPos at = block.getBlockPos();
        return VatLook.contains(look, core, at) && VatCage.isVatBlock(level.getBlockState(at));
    }

    @Override
    public AABB getRenderBoundingBox(VatControllerBlockEntity controller) {
        AABB box = boxes(VatView.of(controller), controller.getBlockPos(), controller.look()).renderBox();
        return box == null ? AABB.INFINITE : box;
    }

    /**
     * {@code view}'s outline and render box for the controller at {@code pos} with {@code look}, made again only when
     * either moved, so a frame allocates none.
     */
    private static VatView boxes(VatView view, BlockPos pos, int @Nullable [] look) {
        long at = pos.asLong();
        if (view.boxesFor(at, look)) {
            return view;
        }
        if (look == null) {
            view.boxes(at, null, null, new AABB(pos));
            return view;
        }
        double x = pos.getX() + look[1];
        double y = pos.getY() + look[2];
        double z = pos.getZ() + look[3];
        // The panel stands above the box, up to its width wide around the box's middle and in front of its faces.
        double reach = VatHologram.WIDTH / 2 + PANEL_FRONT;
        AABB render = new AABB(x - reach, y, z - reach, x + look[4] + reach,
                y + look[5] + PANEL_RISE + VatHologram.MAX_HEIGHT, z + look[6] + reach).inflate(GAP);
        view.boxes(at, look, new AABB(x, y, z, x + look[4], y + look[5], z + look[6]), render);
        return view;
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
            event.registerBlockEntityRenderer(FarmsContent.VAT_CONTROLLER_ENTITY.get(), VatCageRenderer::new);
        }
    }
}
