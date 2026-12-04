package dev.silencebound.maxtech.storage.tool.setup;

import dev.silencebound.maxtech.lib.conduit.ConduitBlockEntity;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cable.StorageCableBlock;
import dev.silencebound.maxtech.storage.network.NetworkAccess;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.part.CablePart;
import dev.silencebound.maxtech.storage.part.CableParts;
import dev.silencebound.maxtech.storage.tool.settings.CardSettings;
import dev.silencebound.maxtech.storage.tool.settings.SettingsCards;
import dev.silencebound.maxtech.storage.tool.settings.SettingsCopyable;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Copies blocks onto a {@link SetupBlueprint}, from a box between two corners or from a whole storage network. A
 * blueprint takes MaxTech blocks (any {@code maxtech_*} namespace) and vanilla blocks, plus other mods' blocks a pack
 * lists in {@link #ALLOWED}; never blocks in {@link #DENIED} (command and structure blocks, spawners and the like),
 * blocks without an item, or air. Only the block state is kept: containers come back empty, and devices get their
 * settings and their parts' settings where the player may configure them, and a conduit its colour. Other blocks are
 * skipped and named in the result; the box shrinks to what was copied. Server thread.
 */
public final class SetupCopy {
    /** Blocks of other mods that blueprints may copy; empty, for packs to fill. */
    public static final TagKey<Block> ALLOWED = TagKey.create(Registries.BLOCK, MaxtechStorage.id("blueprint_allowed"));
    /** Blocks blueprints never copy, even vanilla or MaxTech ones. */
    public static final TagKey<Block> DENIED = TagKey.create(Registries.BLOCK, MaxtechStorage.id("blueprint_denied"));
    /** Most kinds of skipped block named in a result. */
    public static final int SKIPPED_NAMED = 3;

    private SetupCopy() {
    }

    /** Why a copy failed, or that it worked. */
    public enum Status {
        COPIED, TOO_LARGE, UNLOADED, EMPTY, TOO_MANY, TOO_BIG, DENIED
    }

    /**
     * What a copy did.
     *
     * @param blueprint
     *            present only for {@link Status#COPIED}
     * @param withoutSettings
     *            devices and parts copied without settings, because the player may not configure them
     * @param skipped
     *            blocks left out because a blueprint may not hold them, by block, in the order found
     */
    public record Result(Status status, Optional<SetupBlueprint> blueprint, int withoutSettings,
            Map<Block, Integer> skipped) {
        static Result failed(Status status) {
            return new Result(status, Optional.empty(), 0, Map.of());
        }

        /** All skipped blocks together. */
        public int skippedCount() {
            int count = 0;
            for (int value : skipped.values()) {
                count += value;
            }
            return count;
        }
    }

    /** Whether a blueprint may hold {@code state}; see the class comment. */
    public static boolean allowed(BlockState state) {
        if (state.isAir() || state.is(DENIED) || new ItemStack(state.getBlock()).isEmpty()) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String namespace = id.getNamespace();
        return namespace.equals(ResourceLocation.DEFAULT_NAMESPACE) || namespace.startsWith("maxtech_")
                || state.is(ALLOWED);
    }

    /** Copies the box between corners {@code a} and {@code b} (both included) for {@code player}. */
    public static Result copy(Player player, ServerLevel level, BlockPos a, BlockPos b) {
        BlockPos min = BlockPos.min(a, b);
        BlockPos max = BlockPos.max(a, b);
        if (max.getX() - min.getX() >= SetupBlueprint.MAX_SIZE || max.getY() - min.getY() >= SetupBlueprint.MAX_SIZE
                || max.getZ() - min.getZ() >= SetupBlueprint.MAX_SIZE) {
            return Result.failed(Status.TOO_LARGE);
        }
        if (!level.hasChunksAt(min, max)) {
            return Result.failed(Status.UNLOADED);
        }
        List<BlockPos> found = new ArrayList<>();
        Map<Block, Integer> skipped = new LinkedHashMap<>();
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (!take(level, pos, found, skipped)) {
                return Result.failed(Status.TOO_MANY);
            }
        }
        return build(player, level, found, skipped);
    }

    /**
     * Copies the storage network {@code network} for {@code player}: its cables and devices (block devices at their own
     * position, parts with their cable), when they fit in a box of {@link SetupBlueprint#MAX_SIZE} a side. The player
     * needs to be able to see the network.
     */
    public static Result copyNetwork(Player player, ServerLevel level, NetworkState network) {
        if (!network.canAccess(player)) {
            return Result.failed(Status.DENIED);
        }
        // Stops at the first position that breaks a bound, so a huge network is never collected whole.
        LongOpenHashSet positions = new LongOpenHashSet();
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        LongIterator nodes = network.nodes().iterator();
        while (nodes.hasNext()) {
            Status over = add(positions, nodes.nextLong(), low, high);
            if (over != null) {
                return Result.failed(over);
            }
        }
        for (NetworkDevice device : network.devices()) {
            if (device instanceof BlockEntity entity && !device.isRemoved()) {
                Status over = add(positions, entity.getBlockPos().asLong(), low, high);
                if (over != null) {
                    return Result.failed(over);
                }
            }
        }
        if (positions.isEmpty()) {
            return Result.failed(Status.EMPTY);
        }
        long[] sorted = positions.toLongArray();
        BlockPos min = new BlockPos(low[0], low[1], low[2]);
        BlockPos max = new BlockPos(high[0], high[1], high[2]);
        if (!level.hasChunksAt(min, max)) {
            return Result.failed(Status.UNLOADED);
        }
        List<BlockPos> found = new ArrayList<>();
        Map<Block, Integer> skipped = new LinkedHashMap<>();
        // Bottom up, so a block that needs support comes after what holds it.
        sortBottomUp(sorted);
        for (long pos : sorted) {
            if (!take(level, BlockPos.of(pos), found, skipped)) {
                return Result.failed(Status.TOO_MANY);
            }
        }
        return build(player, level, found, skipped);
    }

    /** Adds {@code pos}; returns the failure when that breaks the box or the block bound, else null. */
    private static @Nullable Status add(LongOpenHashSet positions, long pos, int[] low, int[] high) {
        if (!positions.add(pos)) {
            return null;
        }
        int x = BlockPos.getX(pos);
        int y = BlockPos.getY(pos);
        int z = BlockPos.getZ(pos);
        low[0] = Math.min(low[0], x);
        low[1] = Math.min(low[1], y);
        low[2] = Math.min(low[2], z);
        high[0] = Math.max(high[0], x);
        high[1] = Math.max(high[1], y);
        high[2] = Math.max(high[2], z);
        if (high[0] - low[0] >= SetupBlueprint.MAX_SIZE || high[1] - low[1] >= SetupBlueprint.MAX_SIZE
                || high[2] - low[2] >= SetupBlueprint.MAX_SIZE) {
            return Status.TOO_LARGE;
        }
        return positions.size() > SetupBlueprint.MAX_ENTRIES ? Status.TOO_MANY : null;
    }

    private static void sortBottomUp(long[] positions) {
        Long[] boxed = new Long[positions.length];
        for (int i = 0; i < positions.length; i++) {
            boxed[i] = positions[i];
        }
        Arrays.sort(boxed, (a, b) -> {
            int y = Integer.compare(BlockPos.getY(a), BlockPos.getY(b));
            if (y != 0) {
                return y;
            }
            int z = Integer.compare(BlockPos.getZ(a), BlockPos.getZ(b));
            return z != 0 ? z : Integer.compare(BlockPos.getX(a), BlockPos.getX(b));
        });
        for (int i = 0; i < positions.length; i++) {
            positions[i] = boxed[i];
        }
    }

    /** Adds {@code pos} to {@code found} or {@code skipped}; false when that makes too many blocks. */
    private static boolean take(ServerLevel level, BlockPos pos, List<BlockPos> found, Map<Block, Integer> skipped) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return true;
        }
        if (!allowed(state)) {
            skipped.merge(state.getBlock(), 1, Integer::sum);
            return true;
        }
        if (found.size() >= SetupBlueprint.MAX_ENTRIES) {
            return false;
        }
        found.add(pos.immutable());
        return true;
    }

    private static Result build(Player player, ServerLevel level, List<BlockPos> found, Map<Block, Integer> skipped) {
        if (found.isEmpty()) {
            return new Result(Status.EMPTY, Optional.empty(), 0, skipped);
        }
        BlockPos low = found.getFirst();
        BlockPos high = low;
        for (BlockPos pos : found) {
            low = BlockPos.min(low, pos);
            high = BlockPos.max(high, pos);
        }
        int withoutSettings = 0;
        List<SetupBlueprint.Entry> entries = new ArrayList<>(found.size());
        for (BlockPos pos : found) {
            Optional<CardSettings> settings = Optional.empty();
            if (level.getBlockEntity(pos) instanceof SettingsCopyable device) {
                if (NetworkAccess.canConfigure(player, device)) {
                    settings = Optional.of(SettingsCards.copy(device));
                } else {
                    withoutSettings++;
                }
            }
            List<SetupBlueprint.Part> parts = new ArrayList<>();
            CableParts cable = StorageCableBlock.parts(level, pos);
            if (cable != null) {
                for (CablePart part : cable.all()) {
                    Optional<CardSettings> partSettings = Optional.empty();
                    if (part instanceof SettingsCopyable device) {
                        if (NetworkAccess.canConfigure(player, device)) {
                            partSettings = Optional.of(SettingsCards.copy(device));
                        } else {
                            withoutSettings++;
                        }
                    }
                    parts.add(new SetupBlueprint.Part(part.face(), part.type().id(), partSettings));
                }
            }
            Optional<DyeColor> colour = level.getBlockEntity(pos) instanceof ConduitBlockEntity conduit
                    ? Optional.ofNullable(conduit.conduit().colour())
                    : Optional.empty();
            entries.add(new SetupBlueprint.Entry(pos.subtract(low), level.getBlockState(pos), settings, parts, colour));
        }
        Vec3i size = high.subtract(low).offset(1, 1, 1);
        SetupBlueprint blueprint = new SetupBlueprint(size, entries);
        if (blueprint.weight() > SetupBlueprint.MAX_WEIGHT
                || blueprint.encodedSize(level.registryAccess()) > SetupBlueprint.MAX_BYTES) {
            return Result.failed(Status.TOO_BIG);
        }
        return new Result(Status.COPIED, Optional.of(blueprint), withoutSettings, skipped);
    }
}
