package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.rack.SoilRackContent;
import dev.silencebound.maxtech.farms.rack.SoilTrayBlockEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.jspecify.annotations.Nullable;

/**
 * Draws the plant on a soil tray's plot (mockup Z1, FM5 item 3b), growing with the cycle: a crop through its own
 * block's {@code age} states (a plant without ages grows in size), a sapling growing and then standing as a small tree
 * of its wood's log and leaves, or as a bigger sapling when no log and leaves of that name exist. The plant, its kind
 * and the cycle's phase arrive with the block entity's update tag, which the server sends when they change
 * ({@link SoilTrayBlockEntity#refreshLook}); the block states are looked up once per plant and kept in the tray's
 * render data, so a frame is one to three block models and no allocation. Nothing is drawn for an empty tray, and
 * nothing is ticked. Only trays within {@link #getViewDistance()} are drawn. Client render thread only.
 */
final class SoilTrayRenderer implements BlockEntityRenderer<SoilTrayBlockEntity> {
    /** Where the soil's top is: five pixels up. */
    private static final float SOIL = 5F / 16F;
    /** The plot's crop size, a block's width at most (the soil is 16 pixels wide, the rim 2). */
    private static final float CROP_SIZE = 0.8F;
    /** The block light the plant is drawn with at least: the grow light under the shelf above it. */
    private static final int GROW_LIGHT = 11;
    /** A sapling's growth before it stands as a tree, and the tree's trunk and leaf sizes. */
    private static final float SAPLING_PART = 0.5F;
    private static final float TRUNK_WIDTH = 0.18F;
    private static final float TRUNK_START = 0.15F;
    private static final float TRUNK_GROWTH = 0.45F;
    private static final float LEAVES_START = 0.25F;
    private static final float LEAVES_GROWTH = 0.4F;
    private static final int VIEW_DISTANCE = 32;

    private final BlockRenderDispatcher blocks;

    SoilTrayRenderer(BlockEntityRendererProvider.Context context) {
        this.blocks = context.getBlockRenderDispatcher();
    }

    /** The block states of one plant: crop stages, or a sapling with the log and leaves of its tree. */
    private static final class Look {
        final BlockState[] stages;
        final @Nullable BlockState log;
        final @Nullable BlockState leaves;

        Look(BlockState[] stages, @Nullable BlockState log, @Nullable BlockState leaves) {
            this.stages = stages;
            this.log = log;
            this.leaves = leaves;
        }

        /** The look of {@code id}, or null for an id no block has. */
        static @Nullable Look of(ResourceLocation id, boolean sapling) {
            Block plant = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
            if (plant == null) {
                return null;
            }
            BlockState state = plant.defaultBlockState();
            BlockState log = null;
            BlockState leaves = null;
            if (sapling) {
                String path = id.getPath();
                int cut = path.lastIndexOf('_');
                String wood = cut > 0 ? path.substring(0, cut) : path;
                Block trunk = BuiltInRegistries.BLOCK
                        .getOptional(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), wood + "_log"))
                        .orElse(null);
                Block crown = BuiltInRegistries.BLOCK
                        .getOptional(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), wood + "_leaves"))
                        .orElse(null);
                if (trunk != null && crown != null) {
                    log = trunk.defaultBlockState();
                    leaves = crown.defaultBlockState();
                }
                return new Look(new BlockState[]{state}, log, leaves);
            }
            for (Property<?> property : state.getProperties()) {
                if (property instanceof IntegerProperty age && age.getName().equals("age")) {
                    BlockState[] stages = new BlockState[age.getPossibleValues().size()];
                    int i = 0;
                    for (int value : age.getPossibleValues()) {
                        stages[i++] = state.setValue(age, value);
                    }
                    return new Look(stages, null, null);
                }
            }
            return new Look(new BlockState[]{state}, null, null);
        }
    }

    /** One tray's client state, kept in its render data: the plant's look, made again only for a new plant. */
    private static final class View {
        @Nullable
        Look look;
        @Nullable
        ResourceLocation id;
        boolean sapling;
    }

    @Override
    public void render(SoilTrayBlockEntity tray, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int packedLight, int packedOverlay) {
        ResourceLocation id = tray.shownPlant();
        Level level = tray.getLevel();
        if (id == null || level == null) {
            return;
        }
        View view = tray.renderData() instanceof View existing ? existing : new View();
        tray.setRenderData(view);
        boolean sapling = tray.shownSapling();
        if (!id.equals(view.id) || sapling != view.sapling) {
            view.id = id;
            view.sapling = sapling;
            view.look = Look.of(id, sapling);
        }
        Look look = view.look;
        if (look == null) {
            return;
        }
        float progress = tray.shownProgress(level.getGameTime() + partialTick);
        int light = LightTexture.pack(Math.max(LightTexture.block(packedLight), GROW_LIGHT),
                LightTexture.sky(packedLight));
        BlockState log = look.log;
        BlockState leaves = look.leaves;
        if (sapling && log != null && leaves != null) {
            drawTree(look, log, leaves, progress, pose, buffers, light);
        } else if (sapling) {
            draw(look.stages[0], 0.5F + 0.5F * progress, pose, buffers, light);
        } else if (look.stages.length > 1) {
            int stage = Math.min(look.stages.length - 1, (int) (progress * look.stages.length));
            draw(look.stages[stage], CROP_SIZE, pose, buffers, light);
        } else {
            draw(look.stages[0], CROP_SIZE * (0.45F + 0.55F * progress), pose, buffers, light);
        }
    }

    /** The sapling growing, then a trunk and a crown of leaves growing on it. */
    private void drawTree(Look look, BlockState log, BlockState leaves, float progress, PoseStack pose,
            MultiBufferSource buffers, int light) {
        if (progress < SAPLING_PART) {
            draw(look.stages[0], 0.5F + 0.4F * progress / SAPLING_PART, pose, buffers, light);
            return;
        }
        pose.pushPose();
        placeTrunk(pose, progress);
        blocks.renderSingleBlock(log, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        pose.pushPose();
        placeCrown(pose, progress);
        blocks.renderSingleBlock(leaves, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    private void draw(BlockState state, float size, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        placePlant(pose, size);
        blocks.renderSingleBlock(state, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    /** Turns {@code pose} into a plant's block {@code size} wide, standing on the soil in its middle. */
    static void placePlant(PoseStack pose, float size) {
        pose.translate(0.5F - size / 2, SOIL, 0.5F - size / 2);
        pose.scale(size, size, size);
    }

    /** Turns {@code pose} into the trunk's log block at {@code progress} (past the sapling part). */
    static void placeTrunk(PoseStack pose, float progress) {
        float height = TRUNK_START + TRUNK_GROWTH * treeGrowth(progress);
        pose.translate(0.5F - TRUNK_WIDTH / 2, SOIL, 0.5F - TRUNK_WIDTH / 2);
        pose.scale(TRUNK_WIDTH, height, TRUNK_WIDTH);
    }

    /** Turns {@code pose} into the crown's leaves block at {@code progress}, around the trunk's top. */
    static void placeCrown(PoseStack pose, float progress) {
        float grown = treeGrowth(progress);
        float height = TRUNK_START + TRUNK_GROWTH * grown;
        float crown = LEAVES_START + LEAVES_GROWTH * grown;
        pose.translate(0.5F - crown / 2, SOIL + height - crown * 0.25F, 0.5F - crown / 2);
        pose.scale(crown, crown, crown);
    }

    /** How far the tree has grown after the sapling part, 0 to 1. */
    private static float treeGrowth(float progress) {
        return (progress - SAPLING_PART) / (1F - SAPLING_PART);
    }

    @Override
    public int getViewDistance() {
        return VIEW_DISTANCE;
    }

    /** The plant may stand into the cell above the tray, its room. */
    @Override
    public AABB getRenderBoundingBox(SoilTrayBlockEntity tray) {
        BlockPos pos = tray.getBlockPos();
        return new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 2, pos.getZ() + 1);
    }

    /** Registers the renderer. Client only. */
    @EventBusSubscriber(modid = MaxtechFarms.MOD_ID, value = Dist.CLIENT)
    static final class Setup {
        private Setup() {
        }

        @SubscribeEvent
        static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(SoilRackContent.SOIL_TRAY_ENTITY.get(), SoilTrayRenderer::new);
        }
    }
}
