package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.PanelLook;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.mineral.MineralPanel;
import dev.silencebound.maxtech.farms.mineral.MineralPanelLines;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.lib.api.client.hologram.HologramPainter;
import dev.silencebound.maxtech.lib.api.client.hologram.HologramPanel;
import dev.silencebound.maxtech.lib.api.client.hologram.Holograms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Draws the culture inside a mineral vat (mockup FM4 5A): the bed's ore with its living specimen on top, small and
 * still, in the gel. A crystal seed (mockup FM4 6A) shows the crystal the tank grows, getting bigger over the cycle, or
 * the seed while it grows none; none of it with the vat's inside view off. Nothing is drawn for an empty vat, and
 * nothing is ticked: it is two block models or one item a frame. With its hologram on, the panel stands above the block
 * over the side the settings name, relative to the vat's front, never turned to the player, lit while the player looks
 * at the vat and a moment after, or always ({@link MachineDisplay}). Client render thread only.
 */
final class MineralVatRenderer
        implements
            BlockEntityRenderer<MineralVatBlockEntity>,
            HologramPainter<MineralVatRenderer.MineralView> {
    /** How far the panel stands in front of the face it turns to, and above the block, as the gel vat's. */
    private static final float PANEL_FRONT = 0.1F;
    private static final float PANEL_RISE = 0.1F;

    /** Where the ore stands: on the vat's floor, which is three pixels up. */
    private static final float FLOOR = 3.2F / 16F;
    private static final float ORE_SIZE = 0.3F;
    private static final float SPECIMEN_SIZE = 0.42F;
    /** A growing crystal's size at the start of a cycle and what it adds by the end; a seed's size. */
    private static final float CRYSTAL_START = 0.3F;
    private static final float CRYSTAL_GROWTH = 0.3F;
    private static final float SEED_SIZE = 0.3F;

    private final BlockRenderDispatcher blocks;
    private final ItemRenderer items;
    private final VatHologram hologram;
    /** The mineral {@link #ore} and {@link #specimen} were looked up for. */
    private @Nullable ResourceLocation known;
    private @Nullable BlockState ore;
    private @Nullable BlockState specimen;
    /** The crystal or seed for {@link #known} when it is an item, else empty. */
    private ItemStack grown = ItemStack.EMPTY;
    private boolean grownIsSeed;
    private final Map<ResourceLocation, ItemStack> stacks = new HashMap<>();

    MineralVatRenderer(BlockEntityRendererProvider.Context context) {
        this.blocks = context.getBlockRenderDispatcher();
        this.items = context.getItemRenderer();
        this.hologram = new VatHologram(context.getFont());
    }

    /**
     * One mineral vat's client state, kept in its render data until the block is removed or unloaded: the hologram
     * panel with its laid-out lines, made again only when the vat sends new values.
     */
    static final class MineralView {
        final HologramPanel hologram = new HologramPanel().colour(VatView.MINT).scanlines(true);
        final PanelLook look = new PanelLook();
        @Nullable
        MineralPanel source;
        VatHologram.Layout layout = VatHologram.Layout.NONE;
    }

    @Override
    public void render(MineralVatBlockEntity vat, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int packedLight, int packedOverlay) {
        ResourceLocation mineral = vat.shownMineral().orElse(null);
        if (mineral == null) {
            return;
        }
        MineralPanel panel = vat.shownPanel();
        if (vat.display().drawsInside()) {
            drawCulture(vat, mineral, panel, partialTick, pose, buffers, packedLight);
        }
        if (panel != null) {
            drawPanel(vat, panel, partialTick, pose, buffers);
        }
    }

    // Identity says whether the block entity received new values since the last frame.
    @SuppressWarnings("ReferenceEquality")
    private void drawPanel(MineralVatBlockEntity vat, MineralPanel panel, float partialTick, PoseStack pose,
            MultiBufferSource buffers) {
        Level level = vat.getLevel();
        if (level == null) {
            return;
        }
        MineralView view = vat.renderData() instanceof MineralView existing ? existing : new MineralView();
        vat.setRenderData(view);
        if (panel != view.source) {
            view.source = panel;
            ResourceLocation id = panel.mineral();
            view.layout = hologram
                    .layout(MineralPanelLines.of(panel, id == null ? Component.empty() : SpecimenItem.mineralName(id)));
        }
        BlockPos pos = vat.getBlockPos();
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double cx = camera.x - pos.getX();
        double cy = camera.y - pos.getY();
        double cz = camera.z - pos.getZ();
        // Above the block over the chosen side, as over a gel vat's box.
        MachineDisplay display = vat.display();
        Direction side = display.side().facing(vat.front());
        float y = 1F + PANEL_RISE;
        switch (side) {
            case EAST -> view.hologram.anchor(1F + PANEL_FRONT, y, 0.5F);
            case NORTH -> view.hologram.anchor(0.5F, y, -PANEL_FRONT);
            case WEST -> view.hologram.anchor(-PANEL_FRONT, y, 0.5F);
            default -> view.hologram.anchor(0.5F, y, 1F + PANEL_FRONT);
        }
        view.hologram.size(VatHologram.WIDTH, view.layout.height()).angles(PanelSide.yaw(side), 0F);
        long gameTime = level.getGameTime();
        boolean looked = Minecraft.getInstance().hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos);
        view.hologram.power(view.look.lit(display, looked, gameTime), gameTime);
        Holograms.draw(pose, buffers, view.hologram, cx, cy, cz, ChunkPos.asLong(pos), gameTime + partialTick, this,
                view);
    }

    /** The panel's content: the lines of the vat being drawn. */
    @Override
    public void paint(MineralView view, PoseStack pose, MultiBufferSource buffers, float width, float height,
            float time) {
        MineralPanel panel = view.source;
        long tick = (long) Math.floor(time);
        hologram.paint(view.layout, panel == null ? 0F : panel.progress(tick, time - tick), pose, buffers, height);
    }

    @Override
    public AABB getRenderBoundingBox(MineralVatBlockEntity vat) {
        // The panel stands above the block, up to its width wide around the block's middle.
        BlockPos pos = vat.getBlockPos();
        double reach = VatHologram.WIDTH / 2 + PANEL_FRONT;
        return new AABB(pos.getX() + 0.5 - reach, pos.getY(), pos.getZ() + 0.5 - reach, pos.getX() + 0.5 + reach,
                pos.getY() + 1 + PANEL_RISE + VatHologram.MAX_HEIGHT, pos.getZ() + 0.5 + reach);
    }

    private void drawCulture(MineralVatBlockEntity vat, ResourceLocation mineral, @Nullable MineralPanel panel,
            float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight) {
        if (!mineral.equals(known)) {
            known = mineral;
            ore = null;
            specimen = null;
            grown = ItemStack.EMPTY;
            for (MineralBed bed : MineralBed.values()) {
                if (BedContent.specimen(bed).id().equals(mineral)) {
                    ore = bed.oreBlock().defaultBlockState();
                    specimen = BedContent.specimen(bed).get().defaultBlockState();
                }
            }
            if (ore == null) {
                // Vats that show different things flip this each frame: their stacks are kept.
                grown = stacks.computeIfAbsent(mineral, MineralVatRenderer::stackOf);
                grownIsSeed = grown.is(BedContent.CRYSTAL_SEED.get());
            }
        }
        if (!grown.isEmpty()) {
            drawCrystal(vat, panel, partialTick, pose, buffers, packedLight);
            return;
        }
        if (ore == null || specimen == null) {
            return;
        }
        pose.pushPose();
        placeOre(pose);
        blocks.renderSingleBlock(ore, pose, buffers, packedLight, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        pose.pushPose();
        placeSpecimen(pose);
        blocks.renderSingleBlock(specimen, pose, buffers, packedLight, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    /** Turns {@code pose} into the ore block's: a small block on the vat's floor, in its middle. */
    static void placeOre(PoseStack pose) {
        pose.translate(0.5F - ORE_SIZE / 2, FLOOR, 0.5F - ORE_SIZE / 2);
        pose.scale(ORE_SIZE, ORE_SIZE, ORE_SIZE);
    }

    /** Turns {@code pose} into the specimen block's: a bigger block standing on the ore. */
    static void placeSpecimen(PoseStack pose) {
        pose.translate(0.5F - SPECIMEN_SIZE / 2, FLOOR + ORE_SIZE, 0.5F - SPECIMEN_SIZE / 2);
        pose.scale(SPECIMEN_SIZE, SPECIMEN_SIZE, SPECIMEN_SIZE);
    }

    private static ItemStack stackOf(ResourceLocation id) {
        return BuiltInRegistries.ITEM.containsKey(id) ? new ItemStack(BuiltInRegistries.ITEM.get(id)) : ItemStack.EMPTY;
    }

    /** The crystal standing on the vat's floor, growing with the cycle's progress; the seed at a fixed size. */
    private void drawCrystal(MineralVatBlockEntity vat, @Nullable MineralPanel panel, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int packedLight) {
        Level level = vat.getLevel();
        float size = SEED_SIZE;
        if (!grownIsSeed && panel != null && level != null) {
            size = CRYSTAL_START + CRYSTAL_GROWTH * panel.progress(level.getGameTime(), partialTick);
        }
        pose.pushPose();
        // A FIXED item is centred on its origin: half its size up from the floor.
        pose.translate(0.5F, FLOOR + size / 2, 0.5F);
        pose.scale(size, size, size);
        items.renderStatic(grown, ItemDisplayContext.FIXED, packedLight, OverlayTexture.NO_OVERLAY, pose, buffers,
                level, 0);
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
