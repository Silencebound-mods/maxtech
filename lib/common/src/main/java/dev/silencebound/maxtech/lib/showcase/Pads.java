package dev.silencebound.maxtech.lib.showcase;

import com.mojang.math.Transformation;
import dev.silencebound.maxtech.lib.api.showcase.FloorColor;
import dev.silencebound.maxtech.lib.api.showcase.PadTemplate;
import dev.silencebound.maxtech.lib.api.showcase.PadZone;
import dev.silencebound.maxtech.lib.api.showcase.ShowcaseStation;
import dev.silencebound.maxtech.lib.api.showcase.StationPad;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Builds, dresses and clears pads of the template ({@link PadTemplate}): the floor in the area's colour with its light
 * border and the machinery platform, the sign (title, one line, version) and the checklist post on the front edge, and
 * the numbered floor markers (text displays lying on the floor, tagged {@link #TAG}). Server thread.
 */
public final class Pads {
    /** The tag on every entity the showcase places on a pad, so clearing finds them. */
    public static final String TAG = "maxtech_lib_showcase";
    /** The marker's yellow backdrop. */
    private static final int MARKER_BACKGROUND = 0xE0E0B020;
    private static final float MARKER_SCALE = 2.0F;
    /** Sign rotation facing north, toward the walkway in front of the pad. */
    static final int FACING_NORTH = 8;
    private static final int UPDATE = Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS;

    private Pads() {
    }

    /** The block space a pad owns: its floor up to {@link PadTemplate#HEIGHT}. */
    public static AABB bounds(BlockPos origin) {
        return new AABB(origin.getX(), origin.getY() - 1, origin.getZ(), origin.getX() + PadTemplate.SIZE,
                origin.getY() + PadTemplate.HEIGHT, origin.getZ() + PadTemplate.SIZE);
    }

    /**
     * Empties the pad without drops: containers first, then every block above the floor and in it (twice, so blocks
     * that react to their neighbours leaving go too), then the entities on it other than players.
     */
    static void clear(ServerLevel level, BlockPos origin) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int pass = 0; pass < 2; pass++) {
            for (int x = 0; x < PadTemplate.SIZE; x++) {
                for (int z = 0; z < PadTemplate.SIZE; z++) {
                    for (int y = -1; y < PadTemplate.HEIGHT; y++) {
                        pos.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
                        if (level.getBlockEntity(pos) instanceof Container container) {
                            container.clearContent();
                        }
                        if (!level.getBlockState(pos).isAir()) {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), UPDATE);
                        }
                    }
                }
            }
        }
        for (Entity entity : level.getEntities((Entity) null, bounds(origin).inflate(0.5),
                entity -> !(entity instanceof Player))) {
            entity.discard();
        }
    }

    /** Lays the pad's floor in {@code color}: a light border ring, the colour inside, and the machinery platform. */
    static void floor(ServerLevel level, BlockPos origin, FloorColor color) {
        BlockState border = color.border().defaultBlockState();
        BlockState inside = color.floor().defaultBlockState();
        for (int x = 0; x < PadTemplate.SIZE; x++) {
            for (int z = 0; z < PadTemplate.SIZE; z++) {
                boolean edge = x == 0 || z == 0 || x == PadTemplate.SIZE - 1 || z == PadTemplate.SIZE - 1;
                level.setBlock(origin.offset(x, -1, z), edge ? border : inside, Block.UPDATE_CLIENTS);
            }
        }
        PadZone machinery = PadZone.MACHINERY;
        for (int x = 0; x < machinery.width(); x++) {
            for (int z = 0; z < machinery.depth(); z++) {
                level.setBlock(origin.offset(machinery.x() + x, machinery.y() - 1, machinery.z() + z), border,
                        Block.UPDATE_CLIENTS);
            }
        }
    }

    /** Puts up the station's sign and checklist post and its floor markers. */
    static void dress(ServerLevel level, BlockPos origin, ShowcaseStation station, List<HallData.Marker> markers) {
        sign(level, origin.offset(PadTemplate.SIGN_X, 0, 0), station.title(), station.line(),
                Component.translatable(ShowcaseTexts.SIGN_VERSION, station.version()));
        post(level, origin.offset(PadTemplate.POST_X, 0, 0));
        for (HallData.Marker marker : markers) {
            spawnMarker(level, origin.offset(marker.pos()), marker.step());
        }
    }

    /** Takes the sign, the post and the markers away, for screenshots. */
    static void undress(ServerLevel level, BlockPos origin) {
        level.setBlock(origin.offset(PadTemplate.SIGN_X, 0, 0), Blocks.AIR.defaultBlockState(), UPDATE);
        level.setBlock(origin.offset(PadTemplate.POST_X, 0, 0), Blocks.AIR.defaultBlockState(), UPDATE);
        for (Entity entity : level.getEntities((Entity) null, bounds(origin),
                entity -> entity.getTags().contains(TAG) && entity instanceof Display.TextDisplay)) {
            entity.discard();
        }
    }

    /** The lectern a player uses for the checklist (pads) or the menu (hub), facing north. */
    static void post(ServerLevel level, BlockPos pos) {
        level.setBlock(pos, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, Direction.NORTH),
                Block.UPDATE_ALL);
    }

    /** A waxed oak sign facing north with up to four lines. */
    static void sign(ServerLevel level, BlockPos pos, Component... lines) {
        level.setBlock(pos, Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, FACING_NORTH),
                Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
            SignText text = new SignText();
            for (int i = 0; i < lines.length && i < 4; i++) {
                text = text.setMessage(i, lines[i]);
            }
            sign.setText(text, true);
            sign.setWaxed(true);
        }
    }

    /** A step's number as a text display lying on the floor at {@code pos}, readable from the pad's front. */
    static void spawnMarker(ServerLevel level, BlockPos pos, int step) {
        Entity display = EntityType.TEXT_DISPLAY.create(level);
        if (display == null) {
            return;
        }
        display.moveTo(pos.getX() + 0.5, pos.getY() + 0.02, pos.getZ() + 0.5, 180.0F, 0.0F);
        CompoundTag tag = display.saveWithoutId(new CompoundTag());
        tag.putString("text",
                Component.Serializer.toJson(Component.literal(String.valueOf(step)), level.registryAccess()));
        tag.putString("billboard", "fixed");
        tag.putInt("background", MARKER_BACKGROUND);
        // Lying flat, face up; with the entity turned north the number's top points into the pad.
        Transformation flat = new Transformation(new Vector3f(),
                new Quaternionf().rotationX((float) Math.toRadians(-90)), new Vector3f(MARKER_SCALE),
                new Quaternionf());
        Transformation.EXTENDED_CODEC.encodeStart(NbtOps.INSTANCE, flat).result()
                .ifPresent(encoded -> tag.put("transformation", encoded));
        display.load(tag);
        display.addTag(TAG);
        level.addFreshEntity(display);
    }

    /** {@link StationPad} over one pad while a build or check runs; records markers and warnings. */
    static final class Pad implements StationPad {
        private final ServerLevel level;
        private final BlockPos origin;
        private final ShowcaseStation station;
        private final @Nullable ServerPlayer player;
        final List<HallData.Marker> markers = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();

        Pad(ServerLevel level, BlockPos origin, ShowcaseStation station, @Nullable ServerPlayer player) {
            this.level = level;
            this.origin = origin;
            this.station = station;
            this.player = player;
        }

        @Override
        public ServerLevel level() {
            return level;
        }

        @Override
        public BlockPos origin() {
            return origin;
        }

        @Override
        public ShowcaseStation station() {
            return station;
        }

        @Override
        public Optional<ServerPlayer> player() {
            return Optional.ofNullable(player);
        }

        @Override
        public BlockPos pos(PadZone zone, int dx, int dy, int dz) {
            if (!zone.contains(dx, dy, dz)) {
                throw new IllegalArgumentException("(" + dx + ", " + dy + ", " + dz + ") is outside the " + zone
                        + " zone of station " + station.id());
            }
            return origin.offset(zone.x() + dx, zone.y() + dy, zone.z() + dz);
        }

        @Override
        public BlockPos at(int x, int y, int z) {
            return origin.offset(x, y, z);
        }

        @Override
        public BlockPos place(PadZone zone, int dx, int dy, int dz, BlockState state) {
            BlockPos pos = pos(zone, dx, dy, dz);
            level.setBlock(pos, state, Block.UPDATE_ALL);
            return pos;
        }

        @Override
        public <T extends BlockEntity> Optional<T> blockEntity(BlockPos pos, Class<T> type) {
            BlockEntity entity = level.getBlockEntity(pos);
            return type.isInstance(entity) ? Optional.of(type.cast(entity)) : Optional.empty();
        }

        @Override
        public void marker(int step, PadZone zone, int dx, int dz) {
            if (step < 1 || step > station.steps().size()) {
                throw new IllegalArgumentException(
                        "Station " + station.id() + " has no step " + step + " for a floor marker");
            }
            if (zone == PadZone.FLOOR) {
                throw new IllegalArgumentException("Floor markers stand on a zone, not in the floor");
            }
            BlockPos pos = pos(zone, dx, 0, dz);
            markers.add(new HallData.Marker(pos.subtract(origin), step));
            spawnMarker(level, pos, step);
        }

        @Override
        public void itemFrame(PadZone zone, int dx, int dy, int dz, Direction facing, ItemStack item) {
            BlockPos pos = pos(zone, dx, dy, dz);
            ItemFrame frame = new ItemFrame(level, pos, facing);
            if (!frame.survives()) {
                warn("item frame at " + pos.toShortString() + " has nothing to hang on");
                return;
            }
            frame.setItem(item.copy());
            CompoundTag tag = frame.saveWithoutId(new CompoundTag());
            tag.putBoolean("Fixed", true);
            tag.putBoolean("Invulnerable", true);
            frame.load(tag);
            frame.addTag(TAG);
            level.addFreshEntity(frame);
        }

        @Override
        public void warn(String message) {
            warnings.add(message);
        }
    }
}
