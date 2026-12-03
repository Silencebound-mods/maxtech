package dev.silencebound.maxtech.storage.neoforge.client;

import dev.silencebound.maxtech.lib.client.ghost.GhostBlocks;
import dev.silencebound.maxtech.lib.client.ghost.GhostSet;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.lib.api.client.gui.StatusPalette;
import dev.silencebound.maxtech.storage.tool.wand.BuildersWandItem;
import dev.silencebound.maxtech.storage.tool.wand.WandActions;
import dev.silencebound.maxtech.storage.tool.wand.WandContent;
import dev.silencebound.maxtech.storage.tool.wand.WandMode;
import dev.silencebound.maxtech.storage.tool.wand.WandShapes;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * The network builder's wand's preview through Lib's {@link GhostBlocks}: while the wand is in the main hand, the
 * positions the next use acts on are outlined, cyan for a build and amber for a replace; with no first corner set only
 * the corner a click would set, and a shape over {@code tools.wand.maxBlocks} only its two corners, in red. The cells
 * are rebuilt only when the mode, the corner or the looked-at block face changes, and for extend once a second as well
 * (the surface can change under the cursor). Without the wand held the tick reads the main hand and does nothing else.
 * Client thread.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID, value = Dist.CLIENT)
final class WandPreviewClient {
    static final ResourceLocation CHANNEL = MaxtechStorage.id("wand_preview");
    private static final int BUILD_COLOUR = 0xFF40E0FF;
    private static final int REFRESH_TICKS = 20;
    private static boolean showing;
    private static @Nullable WandMode lastMode;
    private static @Nullable GlobalPos lastCorner;
    private static @Nullable BlockPos lastTarget;
    private static @Nullable Direction lastFace;
    private static int countdown;

    private WandPreviewClient() {
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null || !(player.getMainHandItem().getItem() instanceof BuildersWandItem)) {
            if (showing) {
                stop();
            }
            return;
        }
        ItemStack wand = player.getMainHandItem();
        WandMode mode = BuildersWandItem.mode(wand);
        GlobalPos corner = wand.get(WandContent.CORNER.get());
        if (corner != null && !corner.dimension().equals(level.dimension())) {
            corner = null;
        }
        BlockPos target = null;
        Direction face = null;
        if (minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            target = hit.getBlockPos();
            face = hit.getDirection();
        }
        boolean changed = mode != lastMode || !Objects.equals(corner, lastCorner) || !Objects.equals(target, lastTarget)
                || face != lastFace;
        if (!changed && !(mode == WandMode.EXTEND && --countdown <= 0)) {
            return;
        }
        countdown = REFRESH_TICKS;
        lastMode = mode;
        lastCorner = corner;
        lastTarget = target;
        lastFace = face;
        showing = true;
        GhostBlocks.client().show(CHANNEL, cells(level, mode, corner, target, face));
    }

    private static GhostSet cells(ClientLevel level, WandMode mode, @Nullable GlobalPos corner,
            @Nullable BlockPos target, @Nullable Direction face) {
        if (target == null || face == null) {
            return GhostSet.EMPTY;
        }
        int max = WandActions.maxBlocks();
        GhostSet.Builder builder = GhostSet.builder();
        if (mode == WandMode.EXTEND) {
            for (BlockPos pos : WandShapes.surface(level, target, face, max)) {
                builder.add(pos, BUILD_COLOUR, GhostSet.Style.OUTLINE);
            }
            return builder.build();
        }
        int colour = mode == WandMode.REPLACE ? StatusPalette.warn() : BUILD_COLOUR;
        BlockPos second = BuildersWandItem.corner(mode, level, target, face);
        if (corner == null) {
            return builder.add(second, colour, GhostSet.Style.OUTLINE).build();
        }
        if (WandShapes.size(mode, corner.pos(), second) > max) {
            return builder.add(corner.pos(), StatusPalette.bad(), GhostSet.Style.OUTLINE)
                    .add(second, StatusPalette.bad(), GhostSet.Style.OUTLINE).build();
        }
        List<BlockPos> positions = WandShapes.positions(mode, corner.pos(), second);
        for (BlockPos pos : positions) {
            if (mode != WandMode.REPLACE || !level.getBlockState(pos).isAir()) {
                builder.add(pos, colour, GhostSet.Style.OUTLINE);
            }
        }
        return builder.build();
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        stop();
    }

    private static void stop() {
        showing = false;
        lastMode = null;
        lastCorner = null;
        lastTarget = null;
        lastFace = null;
        GhostBlocks.client().clear(CHANNEL);
    }
}
