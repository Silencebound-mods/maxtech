package dev.silencebound.maxtech.lib.client.showcase;

import dev.silencebound.maxtech.lib.api.showcase.PadTemplate;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.showcase.ShowcaseState;
import java.util.List;
import java.util.Objects;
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
 * {@link #tick} keeps them hidden when the server sends a block again or a marker comes into view later;
 * {@link #restore} puts back what is still as it was hidden; a level change drops everything, since the new level came
 * from the server. The work itself is {@link PadHider}'s. Client thread.
 */
final class HiddenSigns {
    private static @Nullable ClientLevel level;
    private static @Nullable ResourceLocation station;
    private static @Nullable PadHider<BlockState, CompoundTag, Display.TextDisplay> hider;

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
        PadHider<BlockState, CompoundTag, Display.TextDisplay> created = new PadHider<>(new LevelView(current, origin));
        created.hide(List.of(origin.offset(PadTemplate.SIGN_X, 0, 0), origin.offset(PadTemplate.POST_X, 0, 0)));
        hider = created;
        level = current;
        station = target.id();
        return true;
    }

    /** Keeps the hidden station hidden; the client tick calls it while screenshot mode is on. */
    static void tick() {
        PadHider<BlockState, CompoundTag, Display.TextDisplay> current = hider;
        if (current != null && Objects.equals(Minecraft.getInstance().level, level)) {
            current.tick();
        }
    }

    /**
     * Puts back what {@link #hide} took away, where the server has not changed it since; drops it all if the player's
     * level changed.
     */
    static void restore() {
        PadHider<BlockState, CompoundTag, Display.TextDisplay> current = hider;
        ClientLevel now = Minecraft.getInstance().level;
        if (current != null && now != null && now.equals(level)) {
            current.restore();
        }
        forget();
    }

    /** Forgets what was hidden without putting it back; on leaving a world. */
    static void forget() {
        hider = null;
        level = null;
        station = null;
    }

    /** The client level around one pad. */
    private record LevelView(ClientLevel level,
            BlockPos origin) implements PadHider.View<BlockState, CompoundTag, Display.TextDisplay> {
        @Override
        public BlockState block(BlockPos pos) {
            return level.getBlockState(pos);
        }

        @Override
        public boolean isAir(BlockState state) {
            return state.isAir();
        }

        @Override
        public @Nullable CompoundTag data(BlockPos pos) {
            BlockEntity entity = level.getBlockEntity(pos);
            return entity == null ? null : entity.saveWithFullMetadata(level.registryAccess());
        }

        @Override
        public void clear(BlockPos pos) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL_IMMEDIATE);
        }

        @Override
        public void put(BlockPos pos, BlockState state, @Nullable CompoundTag data) {
            level.setBlock(pos, state, Block.UPDATE_ALL_IMMEDIATE);
            BlockEntity entity = level.getBlockEntity(pos);
            if (entity != null && data != null) {
                entity.loadWithComponents(data, level.registryAccess());
            }
        }

        @Override
        public List<Display.TextDisplay> markers() {
            AABB bounds = new AABB(origin.getX(), origin.getY() - 1, origin.getZ(), origin.getX() + PadTemplate.SIZE,
                    origin.getY() + PadTemplate.HEIGHT, origin.getZ() + PadTemplate.SIZE);
            return level.getEntitiesOfClass(Display.TextDisplay.class, bounds);
        }

        @Override
        public CompoundTag hideMarker(Display.TextDisplay marker) {
            CompoundTag saved = marker.saveWithoutId(new CompoundTag());
            CompoundTag hidden = saved.copy();
            hidden.putFloat("view_range", 0.0F);
            marker.load(hidden);
            return saved;
        }

        @Override
        public void showMarker(Display.TextDisplay marker, CompoundTag saved) {
            marker.load(saved);
        }

        @Override
        public boolean gone(Display.TextDisplay marker) {
            return marker.isRemoved();
        }
    }
}
