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
import dev.silencebound.maxtech.farms.stall.StallBounds;
import dev.silencebound.maxtech.farms.stall.StallLook;
import dev.silencebound.maxtech.farms.stall.StallSize;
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
 * and never added to the level, standing in the stall facing the aisle, its front behind the gate, at its own size (a
 * big animal stands in the big stall, {@link StallSize}), in the middle of the stall and idling: now and then it turns
 * its head or lowers it ({@link StallIdle}); it never sways or bobs. A sheep is drawn in its specimen's colour. Stalls
 * further than {@code stalls.animalDistance} draw nothing, and a row draws at most {@code stalls.animalsPerRow}
 * animals, the nearest ({@link StallCrowd}). Nothing is ticked and nothing allocates per frame. Client render thread
 * only.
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
        float centreX;
        float centreZ;
        float floorY;
        int seed;
        boolean pecking;
        float spotZ;
        @Nullable
        AABB box;
        @Nullable
        Direction boxFacing;
        @Nullable
        StallSize boxSize;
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
            made(view, id, colour, level, pos, stall.size());
        }
        Entity animal = view.animal;
        if (animal == null || view.failed) {
            return;
        }
        float time = level.getGameTime() + partialTick;
        animal.tickCount = (int) level.getGameTime();
        StallIdle.apply(animal, time, view.seed, view.pecking);
        int light = LightTexture.pack(Math.max(LightTexture.block(packedLight), MIN_LIGHT),
                LightTexture.sky(packedLight));
        EntityRenderer<? super Entity> renderer = entities.getRenderer(animal);
        pose.pushPose();
        try {
            placeAnimal(pose, facing, stall.size(), view.spotZ, view.centreX, view.floorY, view.centreZ);
            renderer.render(animal, 0F, partialTick, pose, buffers, light);
        } catch (RuntimeException e) {
            // A modded renderer that needs more than a still entity: show no animal instead of crashing the frame.
            view.failed = true;
        } finally {
            pose.popPose();
        }
    }

    /**
     * Turns {@code pose} into the animal's model space: the model's middle ({@code centreX}, {@code centreZ}) and
     * lowest point ({@code floorY}) at {@code spotZ} along the stall of {@code size} facing {@code facing}, on the
     * bedding.
     */
    static void placeAnimal(PoseStack pose, Direction facing, StallSize size, float spotZ, float centreX, float floorY,
            float centreZ) {
        // The block's model turns clockwise by the facing's angle (north is the unturned open side).
        pose.translate(0.5F, FEET, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(-((facing.toYRot() + 180F) % 360F)));
        // A wide stall's middle is the seam between its columns: the second column is at -x of the unturned stall.
        pose.translate(StallLook.originX(size), 0F, spotZ);
        // The animal faces the aisle (north of the unturned stall), its front behind the gate.
        pose.mulPose(Axis.YP.rotationDegrees(180F));
        pose.translate(-centreX, -floorY, -centreZ);
    }

    /** Makes the animal copy for {@code id}, measures its model and places it in the stall of {@code size}. */
    private void made(View view, ResourceLocation id, @Nullable DyeColor colour, Level level, BlockPos pos,
            StallSize size) {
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
        float length;
        if (bounds.measure(entities, animal, 0F, StallBounds.ignoreLayers(animal.getType()))) {
            view.centreX = (bounds.minX() + bounds.maxX()) / 2;
            view.centreZ = (bounds.minZ() + bounds.maxZ()) / 2;
            view.floorY = bounds.minY();
            length = bounds.maxZ() - bounds.minZ();
        } else {
            view.centreX = 0F;
            view.centreZ = 0F;
            view.floorY = 0F;
            length = animal.getBbWidth();
        }
        view.spotZ = StallLook.standZ(size, length);
    }

    @Override
    public int getViewDistance() {
        return FarmsClientConfig.stallAnimalDistance();
    }

    /**
     * The animal stands in the floor blocks; the box is the whole stall: its columns, the blocks behind and above. Kept
     * in the stall's render data and made again only when its facing or size changes.
     */
    @Override
    public AABB getRenderBoundingBox(StallBlockEntity stall) {
        View view = stall.renderData() instanceof View existing ? existing : new View();
        stall.setRenderData(view);
        Direction facing = stall.getBlockState().getValue(StallBlock.FACING);
        StallSize size = stall.size();
        AABB box = view.box;
        if (box == null || facing != view.boxFacing || size != view.boxSize) {
            BlockPos pos = stall.getBlockPos();
            BlockPos far = pos.relative(facing.getOpposite(), size.length() - 1).relative(StallBlock.sideStep(facing),
                    size.width() - 1);
            box = new AABB(Math.min(pos.getX(), far.getX()), pos.getY(), Math.min(pos.getZ(), far.getZ()),
                    Math.max(pos.getX(), far.getX()) + 1, pos.getY() + size.height(),
                    Math.max(pos.getZ(), far.getZ()) + 1);
            view.box = box;
            view.boxFacing = facing;
            view.boxSize = size;
        }
        return box;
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
