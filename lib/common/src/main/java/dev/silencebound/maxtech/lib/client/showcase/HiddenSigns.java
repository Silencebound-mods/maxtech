package dev.silencebound.maxtech.lib.client.showcase;

import dev.silencebound.maxtech.lib.api.showcase.PadTemplate;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.showcase.ShowcaseState;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Hides one station's sign, checklist post and floor markers for screenshots, in this client's level only: the two
 * blocks become air locally and the markers' view range drops to zero, so other players in the hall still see them.
 * {@link #restore} puts back what is still as it was hidden; a level change drops everything, since the new level came
 * from the server. Client thread.
 */
final class HiddenSigns {
    private record HiddenBlock(BlockPos pos, BlockState state, @Nullable CompoundTag data) {
    }

    private record HiddenMarker(Display.TextDisplay display, CompoundTag saved) {
    }

    private static @Nullable ClientLevel level;
    private static @Nullable ResourceLocation station;
    private static final List<HiddenBlock> BLOCKS = new ArrayList<>();
    private static final List<HiddenMarker> MARKERS = new ArrayList<>();

    private HiddenSigns() {
    }

    /** The station whose signs are hidden, if any. */
    static Optional<ResourceLocation> station() {
        return Optional.ofNullable(station);
    }

    /**
     * Hides {@code target}'s sign, post and markers, putting back another station's first. Does nothing and returns
     * false while the pad is unknown or not loaded here, so the caller can try again.
     */
    static boolean hide(ShowcaseStation target) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel current = minecraft.level;
        if (current == null || (target.id().equals(station) && current.equals(level))) {
            return current != null;
        }
        Optional<BlockPos> pad = ShowcaseClient.state().flatMap(state -> state.entry(target.id()))
                .filter(entry -> entry.built() > 0).map(ShowcaseState.Entry::pad);
        if (pad.isEmpty() || !ShowcaseClient.inHall() || !current.isLoaded(pad.get())) {
            return false;
        }
        restore();
        BlockPos origin = pad.get();
        hideBlock(current, origin.offset(PadTemplate.SIGN_X, 0, 0));
        hideBlock(current, origin.offset(PadTemplate.POST_X, 0, 0));
        AABB bounds = new AABB(origin.getX(), origin.getY() - 1, origin.getZ(), origin.getX() + PadTemplate.SIZE,
                origin.getY() + PadTemplate.HEIGHT, origin.getZ() + PadTemplate.SIZE);
        for (Display.TextDisplay display : current.getEntitiesOfClass(Display.TextDisplay.class, bounds)) {
            CompoundTag saved = display.saveWithoutId(new CompoundTag());
            CompoundTag hidden = saved.copy();
            hidden.putFloat("view_range", 0.0F);
            display.load(hidden);
            MARKERS.add(new HiddenMarker(display, saved));
        }
        level = current;
        station = target.id();
        return true;
    }

    private static void hideBlock(ClientLevel current, BlockPos pos) {
        BlockState state = current.getBlockState(pos);
        if (state.isAir()) {
            return;
        }
        BlockEntity entity = current.getBlockEntity(pos);
        CompoundTag data = entity == null ? null : entity.saveWithFullMetadata(current.registryAccess());
        BLOCKS.add(new HiddenBlock(pos.immutable(), state, data));
        current.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL_IMMEDIATE);
    }

    /**
     * Puts back what {@link #hide} took away, where the server has not changed it since; drops it all if the player's
     * level changed.
     */
    static void restore() {
        ClientLevel current = Minecraft.getInstance().level;
        if (current != null && current.equals(level)) {
            for (HiddenBlock block : BLOCKS) {
                if (!current.getBlockState(block.pos()).isAir()) {
                    continue;
                }
                current.setBlock(block.pos(), block.state(), Block.UPDATE_ALL_IMMEDIATE);
                BlockEntity entity = current.getBlockEntity(block.pos());
                CompoundTag data = block.data();
                if (entity != null && data != null) {
                    entity.loadWithComponents(data, current.registryAccess());
                }
            }
            for (HiddenMarker marker : MARKERS) {
                if (!marker.display().isRemoved()) {
                    marker.display().load(marker.saved());
                }
            }
        }
        forget();
    }

    /** Forgets what was hidden without putting it back; on leaving a world. */
    static void forget() {
        BLOCKS.clear();
        MARKERS.clear();
        level = null;
        station = null;
    }
}
