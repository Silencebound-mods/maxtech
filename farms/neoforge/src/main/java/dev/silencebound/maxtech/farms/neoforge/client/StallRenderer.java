package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsClientConfig;
import dev.silencebound.maxtech.farms.stall.StallBlock;
import dev.silencebound.maxtech.farms.stall.StallBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallContent;
import dev.silencebound.maxtech.farms.stall.StallCrowd;
import dev.silencebound.maxtech.farms.stall.StallIdle;
import dev.silencebound.maxtech.farms.stall.StallLook;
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
 * and never added to the level, standing in the stall facing the aisle, its front behind the gate, scaled to the cell
 * by {@link StallLook#fit} (it may overlap the half walls a little) and idling: now and then it turns its head or
 * lowers it ({@link StallIdle}); it never sways or bobs. A sheep is drawn in its specimen's colour. Stalls further than
 * {@code stalls.animalDistance} draw nothing, and a row draws at most {@code stalls.animalsPerRow} animals, the nearest
 * ({@link StallCrowd}). Nothing is ticked and nothing allocates per frame. Client render thread only.
 */
final class StallRenderer implements BlockEntityRenderer<StallBlockEntity> {
    /** The animal's feet stand on the hay bedding. */
    private static final float FEET = StallLook.FEET / 16F;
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
        int seed;
        boolean pecking;
        float spotZ;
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
        float time = level.getGameTime() + partialTick;
        animal.tickCount = (int) level.getGameTime();
        idle(animal, time, view);
        int light = LightTexture.pack(Math.max(LightTexture.block(packedLight), MIN_LIGHT),
                LightTexture.sky(packedLight));
        EntityRenderer<? super Entity> renderer = entities.getRenderer(animal);
        pose.pushPose();
        try {
            // The block's model turns clockwise by the facing's angle (north is the unturned open side).
            pose.translate(0.5F, FEET, 0.5F);
            pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180F) % 360F)));
            pose.translate(0F, 0F, view.spotZ);
            // The animal faces the aisle (north of the unturned stall), its front behind the gate.
            pose.mulPose(Axis.YP.rotationDegrees(180F));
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

    /**
     * Sets the copy's head for the stall's idle move ({@link StallIdle}): a turn or a lowered head, through the vanilla
     * model's own head yaw and pitch, so every animal's model follows without any entity AI.
     */
    private static void idle(Entity animal, float time, View view) {
        float yaw = StallIdle.headYaw(time, view.seed);
        float pitch = StallIdle.headPitch(time, view.seed, view.pecking);
        animal.setXRot(pitch);
        animal.xRotO = pitch;
        if (animal instanceof LivingEntity living) {
            living.yHeadRot = living.yBodyRot + yaw;
            living.yHeadRotO = living.yHeadRot;
        }
    }

    /** Makes the animal copy for {@code id}, measures its model and fits it to the stall. */
    private void made(View view, ResourceLocation id, @Nullable DyeColor colour, Level level, BlockPos pos) {
        view.id = id;
        view.colour = colour;
        view.failed = false;
        view.seed = pos.getX() * 31 + pos.getZ() * 17 + pos.getY();
        view.pecking = id.equals(BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.CHICKEN));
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
        view.scale = StallLook.fit(width, length, height);
        view.spotZ = StallLook.standZ(view.scale, length);
    }

    @Override
    public int getViewDistance() {
        return FarmsClientConfig.stallAnimalDistance();
    }

    /** The animal stands in the lower blocks; the box is the stall's four, the front and the back behind it. */
    @Override
    public AABB getRenderBoundingBox(StallBlockEntity stall) {
        BlockPos pos = stall.getBlockPos();
        BlockPos back = pos.relative(stall.getBlockState().getValue(StallBlock.FACING).getOpposite());
        return new AABB(Math.min(pos.getX(), back.getX()), pos.getY(), Math.min(pos.getZ(), back.getZ()),
                Math.max(pos.getX(), back.getX()) + 1, pos.getY() + 2, Math.max(pos.getZ(), back.getZ()) + 1);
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
