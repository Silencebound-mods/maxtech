package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsClientConfig;
import dev.silencebound.maxtech.farms.stall.StallBlock;
import dev.silencebound.maxtech.farms.stall.StallBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.stall.StallCrowd;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jspecify.annotations.Nullable;

/**
 * Draws a stall's animal (mockup V1, FM6 item 3b): a client-only copy of the specimen's animal, made once per specimen
 * and never added to the level, standing in the stall facing its trough, turned to fit the stall (a big animal is
 * scaled down by the circle its model fits, so it can sway without leaving the stall) and idling: it sways to both
 * sides and bobs. A sheep is drawn in its specimen's colour. Stalls further than {@code stalls.animalDistance} draw
 * nothing, and a row draws at most {@code stalls.animalsPerRow} animals, the nearest ({@link StallCrowd}). Nothing is
 * ticked and nothing allocates per frame. Client render thread only.
 */
final class StallRenderer implements BlockEntityRenderer<StallBlockEntity> {
    /** The stall's room: the circle a model's footprint must fit (pixels 5 of 16) and its height above the floor. */
    private static final float ROOM_RADIUS = 5F / 16F;
    private static final float ROOM_HEIGHT = 0.58F;
    /** Where the animal's middle stands: the stall's middle across, 5.5 pixels in from the open side. */
    private static final float SPOT_Z = (5.5F - 8F) / 16F;
    private static final float FLOOR = 3F / 16F;
    private static final float SWAY_DEGREES = 22F;
    private static final float BOB = 0.025F;
    private static final int MIN_LIGHT = 10;

    private static long frame;
    private static final StallCrowd CROWD = new StallCrowd();

    private final EntityRenderDispatcher entities;
    private final ModelBounds bounds = new ModelBounds();

    StallRenderer(BlockEntityRendererProvider.Context context) {
        this.entities = context.getEntityRenderer();
    }

    /** One stall's client state, kept in its render data: the animal copy and where its model stands. */
    private static final class View {
        @Nullable
        ResourceLocation id;
        @Nullable
        DyeColor colour;
        @Nullable
        Entity animal;
        boolean failed;
        float scale = 1F;
        float centreX;
        float centreZ;
        float floorY;
        float phase;
    }

    @Override
    public void render(StallBlockEntity stall, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int packedLight, int packedOverlay) {
        ResourceLocation id = stall.shownAnimal();
        Level level = stall.getLevel();
        int cap = FarmsClientConfig.stallAnimalsPerRow();
        if (id == null || level == null || cap <= 0 || !(stall.getBlockState().getBlock() instanceof StallBlock)) {
            return;
        }
        BlockPos pos = stall.getBlockPos();
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double dx = pos.getX() + 0.5 - camera.x;
        double dy = pos.getY() + 0.5 - camera.y;
        double dz = pos.getZ() + 0.5 - camera.z;
        double distance = FarmsClientConfig.stallAnimalDistance();
        double distanceSq = dx * dx + dy * dy + dz * dz;
        Direction facing = stall.getBlockState().getValue(StallBlock.FACING);
        if (distanceSq > distance * distance
                || !CROWD.admit(StallCrowd.rowKey(pos.getX(), pos.getY(), pos.getZ(), facing.get2DDataValue()),
                        distanceSq, cap, frame)) {
            return;
        }
        View view = stall.renderData() instanceof View existing ? existing : new View();
        stall.setRenderData(view);
        DyeColor colour = stall.shownColour();
        if (!id.equals(view.id) || colour != view.colour) {
            made(view, id, colour, level, pos);
        }
        Entity animal = view.animal;
        if (animal == null || view.failed) {
            return;
        }
        float seconds = (level.getGameTime() + partialTick) / 20F;
        float swing = (float) Math.sin(seconds * 0.9F + view.phase);
        float bob = (float) Math.sin(seconds * 2.6F + view.phase * 1.7F) * BOB;
        animal.tickCount = (int) level.getGameTime();
        int light = LightTexture.pack(Math.max(LightTexture.block(packedLight), MIN_LIGHT),
                LightTexture.sky(packedLight));
        EntityRenderer<? super Entity> renderer = entities.getRenderer(animal);
        pose.pushPose();
        try {
            // The block's model turns clockwise by the facing's angle (north is the unturned open side).
            pose.translate(0.5F, FLOOR + Math.abs(bob), 0.5F);
            pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180F) % 360F)));
            pose.translate(0F, 0F, SPOT_Z);
            // The animal faces the back (south of the unturned stall), swaying about its middle.
            pose.mulPose(Axis.YP.rotationDegrees(-swing * SWAY_DEGREES));
            pose.scale(view.scale, view.scale, view.scale);
            pose.translate(-view.centreX, -view.floorY, -view.centreZ);
            renderer.render(animal, 0F, partialTick, pose, buffers, light);
        } catch (RuntimeException e) {
            // A modded renderer that needs more than a still entity: show no animal instead of crashing the frame.
            view.failed = true;
        } finally {
            pose.popPose();
        }
    }

    /** Makes the animal copy for {@code id}, measures its model and fits it to the stall. */
    private void made(View view, ResourceLocation id, @Nullable DyeColor colour, Level level, BlockPos pos) {
        view.id = id;
        view.colour = colour;
        view.failed = false;
        view.phase = (pos.getX() * 31 + pos.getZ() * 17 + pos.getY()) % 64 * 0.1F;
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        Entity animal = type == null ? null : type.create(level);
        view.animal = animal;
        if (animal == null) {
            return;
        }
        if (animal instanceof Sheep sheep) {
            sheep.setColor(colour == null ? DyeColor.WHITE : colour);
        }
        animal.setYRot(0F);
        animal.yRotO = 0F;
        if (animal instanceof LivingEntity living) {
            living.yBodyRot = 0F;
            living.yBodyRotO = 0F;
            living.yHeadRot = 0F;
            living.yHeadRotO = 0F;
        }
        float width;
        float length;
        float height;
        if (bounds.measure(entities, animal, 0F)) {
            view.centreX = (bounds.minX() + bounds.maxX()) / 2;
            view.centreZ = (bounds.minZ() + bounds.maxZ()) / 2;
            view.floorY = bounds.minY();
            width = bounds.maxX() - bounds.minX();
            length = bounds.maxZ() - bounds.minZ();
            height = bounds.maxY() - bounds.minY();
        } else {
            view.centreX = 0F;
            view.centreZ = 0F;
            view.floorY = 0F;
            width = animal.getBbWidth();
            length = width;
            height = animal.getBbHeight();
        }
        view.scale = fit(width, length, height);
    }

    /**
     * The scale that fits a model of {@code width} by {@code length} by {@code height} blocks in the stall's room: its
     * footprint's circle in {@link #ROOM_RADIUS}, its height in {@link #ROOM_HEIGHT}; never bigger than life.
     */
    static float fit(float width, float length, float height) {
        float radius = (float) Math.sqrt(width * width + length * length) / 2F;
        float scale = 1F;
        if (radius > ROOM_RADIUS) {
            scale = ROOM_RADIUS / radius;
        }
        if (height * scale > ROOM_HEIGHT) {
            scale = ROOM_HEIGHT / height;
        }
        return scale;
    }

    @Override
    public int getViewDistance() {
        return FarmsClientConfig.stallAnimalDistance();
    }

    /** The animal stands in the lower half; the box is the stall's two blocks. */
    @Override
    public AABB getRenderBoundingBox(StallBlockEntity stall) {
        BlockPos pos = stall.getBlockPos();
        return new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 2, pos.getZ() + 1);
    }

    /** Registers the renderer and counts frames for the row cap. Client only. */
    @EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
    static final class Setup {
        private Setup() {
        }

        @SubscribeEvent
        static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(StallContent.STALL_ENTITY.get(), StallRenderer::new);
        }

        /** The level's blocks and block entities draw after this stage, within one frame. */
        @SubscribeEvent
        static void frame(RenderLevelStageEvent event) {
            if (event.getStage().equals(RenderLevelStageEvent.Stage.AFTER_SKY)) {
                frame++;
            }
        }
    }
}
