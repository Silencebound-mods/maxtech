package dev.silencebound.maxtech.storage.neoforge.client;

import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.hologram.HologramProjectorBlockEntity;
import dev.silencebound.maxtech.storage.hologram.ProjectionStyle;
import dev.silencebound.maxtech.storage.hologram.ProjectorClicks;
import dev.silencebound.maxtech.storage.hologram.ProjectorContent;
import dev.silencebound.maxtech.storage.hologram.ProjectorGeometry;
import dev.silencebound.maxtech.storage.hologram.client.ProjectionData;
import dev.silencebound.maxtech.storage.terminal.client.TerminalScreen;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The hologram projectors' client glue: registers their renderer, brightens the panel under the cursor, and turns a
 * use-click on a lit panel in reach, nearer than the block or entity looked at, into a click payload naming its lead
 * ({@link ProjectorClicks}; the server finds the spot itself). A click on a panel showing an item puts that item's name
 * in the next terminal's search box. Client thread.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID, value = Dist.CLIENT)
final class HologramClient {
    /** Chunks around the player searched for panels on a click, each way. */
    private static final int CHUNK_RADIUS = 2;
    private static final double REACH_BUFFER = 1.0;
    private static final ProjectorGeometry GEOMETRY = new ProjectorGeometry();
    private static final float[] HIT = new float[2];

    private HologramClient() {
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ProjectorContent.BLOCK_ENTITY.get(), HologramProjectorRenderer::new);
    }

    /**
     * Whether the camera looks at {@code projector}'s lit panel, placed by {@code geometry}, within reach and nearer
     * than what the crosshair hits; render thread, allocates nothing.
     */
    static boolean hovered(HologramProjectorBlockEntity projector, ProjectorGeometry geometry) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || !projector.shown()) {
            return false;
        }
        Camera camera = minecraft.gameRenderer.getMainCamera();
        Vec3 eye = camera.getPosition();
        Vector3f look = camera.getLookVector();
        double distance = geometry.hit(eye.x, eye.y, eye.z, look.x(), look.y(), look.z(), HIT);
        return distance >= 0 && distance <= reach(minecraft, player, eye);
    }

    /** How far a panel may be to take a click: the block reach, and no farther than what the crosshair hits. */
    private static double reach(Minecraft minecraft, LocalPlayer player, Vec3 eye) {
        double reach = player.blockInteractionRange() + REACH_BUFFER;
        HitResult hit = minecraft.hitResult;
        if (hit != null && hit.getType() != HitResult.Type.MISS) {
            reach = Math.min(reach, hit.getLocation().distanceTo(eye));
        }
        return reach;
    }

    @SubscribeEvent
    static void use(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (!event.isUseItem() || player == null || level == null || player.isSpectator()) {
            return;
        }
        HologramProjectorBlockEntity target = target(minecraft, player, level);
        if (target == null) {
            return;
        }
        if (target.projector().style() == ProjectionStyle.BUTTON) {
            target.pressed(level.getGameTime());
        } else if (ProjectorClicks.storage(target.settings().source())) {
            Item item = ProjectionData.item(target.settings(), target.view());
            if (item != null) {
                TerminalScreen.searchNext(item.getDescription().getString());
            }
        }
        ProjectorClicks.send(target.getBlockPos());
        event.setCanceled(true);
        event.setSwingHand(true);
    }

    /** The lead whose lit panel the player looks at, the nearest, within reach; null for none. */
    private static @Nullable HologramProjectorBlockEntity target(Minecraft minecraft, LocalPlayer player,
            ClientLevel level) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        double best = reach(minecraft, player, eye);
        HologramProjectorBlockEntity found = null;
        BlockPos at = player.blockPosition();
        int chunkX = at.getX() >> 4;
        int chunkZ = at.getZ() >> 4;
        for (int dx = -CHUNK_RADIUS; dx <= CHUNK_RADIUS; dx++) {
            for (int dz = -CHUNK_RADIUS; dz <= CHUNK_RADIUS; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(chunkX + dx, chunkZ + dz, false);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    if (entity instanceof HologramProjectorBlockEntity projector && projector.isLead()
                            && projector.shown()) {
                        GEOMETRY.set(projector.getBlockPos(), projector.facing(), projector.groupColumns(),
                                projector.groupRows(), projector.projector());
                        double distance = GEOMETRY.hit(eye.x, eye.y, eye.z, look.x, look.y, look.z, HIT);
                        if (distance >= 0 && distance <= best) {
                            best = distance;
                            found = projector;
                        }
                    }
                }
            }
        }
        return found;
    }
}
