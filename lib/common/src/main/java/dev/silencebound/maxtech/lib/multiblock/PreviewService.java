package dev.silencebound.maxtech.lib.multiblock;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.multiblock.MemberRole;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockPreviews;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import dev.silencebound.maxtech.lib.api.multiblock.Need;
import dev.silencebound.maxtech.lib.api.multiblock.PreviewSource;
import dev.silencebound.maxtech.lib.platform.Platform;
import io.netty.handler.codec.DecoderException;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongCollection;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongList;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The server side and the payloads of {@link MultiblockPreviews}: the client sends a {@link Request} while the player
 * holds a member block of a registered type; the server answers with a {@link Preview} of the nearest such multiblock
 * with a member within {@link MultiblockPreviews#NEAR} blocks, found by reading the level's index around the player
 * (one map read per cell of the cube), or {@link Preview#NONE}. Server thread, apart from the client's received copy.
 */
public final class PreviewService {
    private static final Map<Player, Long> LAST = new WeakHashMap<>();
    private static Preview received = Preview.NONE;
    private static int receivedCount;

    private PreviewService() {
    }

    /** Client to server: preview the multiblock near me for the block I hold. */
    public record Request() implements CustomPacketPayload {
        public static final Request INSTANCE = new Request();
        public static final Type<Request> TYPE = new Type<>(MaxtechLib.id("multiblock_preview_request"));
        public static final StreamCodec<FriendlyByteBuf, Request> STREAM_CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<Request> type() {
            return TYPE;
        }
    }

    /**
     * Server to client: the previewed multiblock, or {@link #NONE}.
     *
     * @param multiblockType
     *            the multiblock type's id; {@link #NO_TYPE} for none
     * @param core
     *            the core's position
     * @param members
     *            members, core first
     * @param growth
     *            cells where the held block would join
     * @param helps
     *            whether one more held block raises what the multiblock can do
     * @param conflict
     *            whether the multiblock does not work (a designated conflict); no growth then
     * @param needs
     *            the multiblock's lines
     */
    public record Preview(ResourceLocation multiblockType, long core, LongList members, LongList growth, boolean helps,
            boolean conflict, List<Need> needs) implements CustomPacketPayload {
        public static final ResourceLocation NO_TYPE = MaxtechLib.id("none");
        public static final Preview NONE = new Preview(NO_TYPE, 0, new LongArrayList(), new LongArrayList(), false,
                false, List.of());
        public static final Type<Preview> TYPE = new Type<>(MaxtechLib.id("multiblock_preview"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Preview> STREAM_CODEC = StreamCodec.of(Preview::write,
                Preview::read);

        @Override
        public Type<Preview> type() {
            return TYPE;
        }

        /** Whether this is {@link #NONE}: no multiblock near. */
        public boolean isNone() {
            return NO_TYPE.equals(multiblockType);
        }

        private static void write(RegistryFriendlyByteBuf buf, Preview preview) {
            buf.writeResourceLocation(preview.multiblockType);
            buf.writeLong(preview.core);
            writeLongs(buf, preview.members);
            writeLongs(buf, preview.growth);
            buf.writeBoolean(preview.helps);
            buf.writeBoolean(preview.conflict);
            buf.writeVarInt(preview.needs.size());
            for (Need need : preview.needs) {
                Need.STREAM_CODEC.encode(buf, need);
            }
        }

        private static Preview read(RegistryFriendlyByteBuf buf) {
            ResourceLocation type = buf.readResourceLocation();
            long core = buf.readLong();
            LongList members = readLongs(buf, MultiblockPreviews.MAX_MEMBERS);
            LongList growth = readLongs(buf, MultiblockPreviews.MAX_GROWTH);
            boolean helps = buf.readBoolean();
            boolean conflict = buf.readBoolean();
            int count = buf.readVarInt();
            if (count < 0 || count > MultiblockPreviews.MAX_NEEDS) {
                throw new DecoderException("Too many lines: " + count);
            }
            List<Need> needs = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                needs.add(Need.STREAM_CODEC.decode(buf));
            }
            return new Preview(type, core, members, growth, helps, conflict, needs);
        }
    }

    /** Registers the payloads; during Lib's construction. */
    public static void register() {
        Platform.get().network().registerToServer(MaxtechLib.MOD_ID, Request.TYPE, Request.STREAM_CODEC,
                (payload, player) -> {
                    if (player instanceof ServerPlayer serverPlayer) {
                        answer(serverPlayer);
                    }
                });
        Platform.get().network().registerToClient(MaxtechLib.MOD_ID, Preview.TYPE, Preview.STREAM_CODEC,
                (payload, player) -> {
                    if (player.level().isClientSide()) {
                        received = payload;
                        receivedCount++;
                    }
                });
    }

    /** Client side: the last preview the server sent. */
    public static Preview received() {
        return received;
    }

    /** Client side: how many previews arrived, so the client glue rebuilds its ghosts only on a new one. */
    public static int receivedCount() {
        return receivedCount;
    }

    /** Client side: forgets the last preview. */
    public static void forget() {
        received = Preview.NONE;
        receivedCount++;
    }

    /** Client side: asks for a preview. */
    public static void request() {
        Platform.get().network().sendToServer(Request.INSTANCE);
    }

    /** Whether {@code stack} is a member block of a registered type; any side. */
    public static boolean isMemberBlock(ItemStack stack) {
        return heldType(stack) != null;
    }

    /** Sends {@code player} the preview for what they hold, at most once per {@code REQUEST_TICKS}. */
    static void answer(ServerPlayer player) {
        long now = Objects.requireNonNull(player.level().getServer()).getTickCount();
        Long last = LAST.get(player);
        // A little slack, so a client asking exactly every REQUEST_TICKS is never turned away.
        if (last != null && now - last < MultiblockPreviews.REQUEST_TICKS / 2) {
            return;
        }
        LAST.put(player, now);
        if (player.connection != null) {
            Platform.get().network().sendToPlayer(player, compute(player));
        }
    }

    /** The preview for the member block {@code player} holds (main hand first), or {@link Preview#NONE}. */
    public static Preview compute(ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        MultiblockPreviews.@Nullable Entry<?> entry = heldType(stack);
        if (entry == null) {
            stack = player.getOffhandItem();
            entry = heldType(stack);
        }
        if (entry == null || !(stack.getItem() instanceof BlockItem item)) {
            return Preview.NONE;
        }
        return compute(entry, (ServerLevel) player.level(), player.position(), item.getBlock().defaultBlockState());
    }

    private static MultiblockPreviews.@Nullable Entry<?> heldType(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) {
            return null;
        }
        BlockState state = item.getBlock().defaultBlockState();
        List<MultiblockPreviews.Entry<?>> entries = MultiblockPreviews.entries();
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).type().members().role(state) != MemberRole.NONE) {
                return entries.get(i);
            }
        }
        return null;
    }

    /** The preview of the nearest multiblock of {@code entry}'s type to {@code at}, for a block in {@code held}. */
    static <S> Preview compute(MultiblockPreviews.Entry<S> entry, ServerLevel level, Vec3 at, BlockState held) {
        MultiblockType<S> type = entry.type();
        LevelMultiblocks multiblocks = LevelMultiblocks.ifPresent(level);
        MultiblockIndex<S> index = multiblocks == null ? null : multiblocks.indexIfPresent(type);
        if (index == null) {
            return Preview.NONE;
        }
        Multiblock<S> best = nearest(index, at);
        if (best == null) {
            return Preview.NONE;
        }
        LongArrayList members = new LongArrayList();
        members.add(best.core());
        addAll(members, best.members(), best.core());
        addAll(members, best.darkMembers(), best.core());
        Collector out = new Collector();
        entry.source().preview(level, best, members, held, out);
        boolean conflict = best.conflict() || !best.formed();
        return new Preview(type.id(), best.core(), members, out.growth, out.helps && !conflict, conflict, out.needs);
    }

    /** The multiblock with the member nearest to {@code at}, within {@code NEAR} blocks of it. */
    private static <S> @Nullable Multiblock<S> nearest(MultiblockIndex<S> index, Vec3 at) {
        int near = MultiblockPreviews.NEAR;
        BlockPos centre = BlockPos.containing(at);
        double bestDistance = (double) near * near;
        Multiblock<S> best = null;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -near; dx <= near; dx++) {
            for (int dy = -near; dy <= near; dy++) {
                for (int dz = -near; dz <= near; dz++) {
                    pos.setWithOffset(centre, dx, dy, dz);
                    Multiblock<S> multiblock = index.at(pos.asLong());
                    if (multiblock == null) {
                        continue;
                    }
                    double distance = pos.distToCenterSqr(at);
                    if (distance <= bestDistance) {
                        bestDistance = distance;
                        best = multiblock;
                    }
                }
            }
        }
        return best;
    }

    private static void addAll(LongArrayList into, LongCollection positions, long core) {
        for (LongIterator it = positions.iterator(); it.hasNext() && into.size() < MultiblockPreviews.MAX_MEMBERS;) {
            long pos = it.nextLong();
            if (pos != core) {
                into.add(pos);
            }
        }
    }

    private static void writeLongs(FriendlyByteBuf buf, LongList values) {
        buf.writeVarInt(values.size());
        for (int i = 0; i < values.size(); i++) {
            buf.writeLong(values.getLong(i));
        }
    }

    private static LongList readLongs(FriendlyByteBuf buf, int max) {
        int count = buf.readVarInt();
        if (count < 0 || count > max) {
            throw new DecoderException("Too many positions: " + count);
        }
        LongArrayList values = new LongArrayList(count);
        for (int i = 0; i < count; i++) {
            values.add(buf.readLong());
        }
        return values;
    }

    /** Collects what a {@link PreviewSource} adds, within the caps. */
    private static final class Collector implements PreviewSource.Sink {
        final LongArrayList growth = new LongArrayList();
        final List<Need> needs = new ArrayList<>();
        boolean helps;

        @Override
        public void growth(long cell) {
            if (growth.size() < MultiblockPreviews.MAX_GROWTH) {
                growth.add(cell);
            }
        }

        @Override
        public boolean growthFull() {
            return growth.size() >= MultiblockPreviews.MAX_GROWTH;
        }

        @Override
        public void helps(boolean helps) {
            this.helps = helps;
        }

        @Override
        public void need(Need need) {
            if (needs.size() < MultiblockPreviews.MAX_NEEDS) {
                needs.add(Objects.requireNonNull(need, "need"));
            }
        }
    }
}
