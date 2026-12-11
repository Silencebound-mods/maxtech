package dev.silencebound.maxtech.farms.mineral;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.LabSpecimen;
import dev.silencebound.maxtech.lib.api.conduit.Conduits;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Mineral vats that touch on a face (Farms PRD 10, FM7 item 6; owner 2026-12-11, open choices 13a and 14a): one cluster
 * with shared upgrade and booster slots, one lab tube for all of them and a yield bonus of
 * {@code clusters.bonusPercentPerBlock} per vat after the first, at most {@code clusters.bonusMaxPercent}.
 * <p>
 * The shared slots are the {@linkplain #holder() holder's} own: the member that held them before, else the first member
 * in the lab's placement order that holds any card or booster, else the first member. Every member reads them from
 * there, its screen shows them, and the holder's block drops them with itself; no other member holds any, so nothing
 * drops twice. A member that brings its own cards (a vat placed from an item that kept them, or two filled clusters
 * joined) hands them to the holder's free slots when the cluster is next built; what does not fit drops as items at
 * that member.
 * <p>
 * The cluster is topology only and nothing ticks: it is built lazily when a member asks after a vat beside it was
 * placed, removed, loaded or unloaded, or a chunk beside it that was away came back, from the vats that are loaded
 * then; a vat in an unloaded chunk is not a member, so a cluster across a chunk border shrinks while that chunk is
 * away. Nothing of it is saved. Server thread only.
 */
public final class MineralCluster {
    private static final Direction[] SIDES = Direction.values();
    private static final Comparator<MineralVatBlockEntity> ORDER = Comparator
            .comparingLong(MineralVatBlockEntity::placedAt).thenComparingLong(MineralVatBlockEntity::anchorPos);

    private final ObjectArrayList<MineralVatBlockEntity> members;
    private final List<MineralVatBlockEntity> view;
    private final MineralVatBlockEntity holder;
    private boolean dirty;
    /** Whether the members' labs were told to look again since the cluster went dirty. */
    private boolean labsTold;
    /**
     * The chunks beside the members that were not loaded at the build, as {@code ChunkPos.asLong}: a chunk that drops
     * just below full status and comes back keeps its block entities and loads none, so no vat in it tells the cluster.
     */
    private final long[] absentChunks;
    /** The chunks the members are in, as {@code ChunkPos.asLong}; one that drops below full status shrinks it. */
    private final long[] memberChunks;
    private long checkedAt = Long.MIN_VALUE;
    private int bonusGeneration = -1;
    private int bonus;

    private MineralCluster(ObjectArrayList<MineralVatBlockEntity> members, MineralVatBlockEntity holder,
            long[] memberChunks, long[] absentChunks) {
        this.members = members;
        this.memberChunks = memberChunks;
        this.absentChunks = absentChunks;
        this.view = Collections.unmodifiableList(members);
        this.holder = holder;
    }

    /** The members, in placement order; live, read only. */
    public List<MineralVatBlockEntity> members() {
        return view;
    }

    /** How many vats the cluster has: 1 for a vat alone. */
    public int size() {
        return members.size();
    }

    /** The member whose upgrade and booster slots the cluster shares. */
    public MineralVatBlockEntity holder() {
        return holder;
    }

    /** The shared slots: the holder's own (upgrades from {@link MineralVatBlockEntity#UPGRADE_FIRST} on). */
    public ItemSlots sharedSlots() {
        return holder.slots();
    }

    /** Whether a member asks for a fresh build at its next look. */
    public boolean isDirty() {
        return dirty;
    }

    /**
     * Whether a chunk that was away at the build is loaded now, or a member's chunk is away, so the cluster may have
     * grown or shrunk: the members' labs look again and the next look builds afresh. Asks at most once per game tick, a
     * few chunk lookups (a cluster spans few chunks); a cluster in one chunk with no unloaded chunk beside it asks only
     * for that chunk.
     *
     * <p>
     * The per-tick recheck is deliberate: it runs only for a cluster that is asked (a busy one, rolling or showing a
     * screen), and nothing tells a vat when its chunk's level drops below full status (the block entities stay and no
     * {@code onLoad} fires; Lib has no event for chunk level changes).
     */
    boolean chunksChanged(Level level) {
        long now = level.getGameTime();
        if (now == checkedAt) {
            return false;
        }
        checkedAt = now;
        for (long chunk : absentChunks) {
            if (present(level, chunk)) {
                invalidate();
                return true;
            }
        }
        for (long chunk : memberChunks) {
            if (!present(level, chunk)) {
                invalidate();
                return true;
            }
        }
        return false;
    }

    private static boolean present(Level level, long chunk) {
        return Conduits.isChunkPresent(level, ChunkPos.getX(chunk) << 4, ChunkPos.getZ(chunk) << 4);
    }

    /** The yield bonus in percent, from the config ({@link #bonusPercent(int, int, int)}). */
    public int bonusPercent() {
        int generation = FarmsServerConfig.generation();
        if (bonusGeneration != generation) {
            bonusGeneration = generation;
            bonus = bonusPercent(members.size(), FarmsServerConfig.clustersBonusPercentPerBlock(),
                    FarmsServerConfig.clustersBonusMaxPercent());
        }
        return bonus;
    }

    /**
     * The B1 bonus (owner 2026-12-11): {@code perBlock} percent per vat after the first, at most {@code max}; 0 for a
     * vat alone.
     */
    public static int bonusPercent(int size, int perBlock, int max) {
        if (size <= 1 || perBlock <= 0 || max <= 0) {
            return 0;
        }
        return (int) Math.min(max, (long) perBlock * (size - 1));
    }

    /** {@code yieldBasisPoints} raised by {@code bonusPercent}. */
    static long withBonus(long yieldBasisPoints, int bonusPercent) {
        return bonusPercent <= 0 ? yieldBasisPoints : yieldBasisPoints * (100 + bonusPercent) / 100;
    }

    /** Adds the live members to {@code out} for the lab's look at its tubes; nothing when one of them is in already. */
    void collect(ObjectArrayList<LabSpecimen> out) {
        if (!out.isEmpty() && out.contains(holder)) {
            return;
        }
        for (int i = 0; i < members.size(); i++) {
            MineralVatBlockEntity member = members.get(i);
            if (member.isAlive()) {
                out.add(member);
            }
        }
    }

    /** A shared slot of the holder changed: every member reads its cards again. */
    void sharedChanged(int slot) {
        for (int i = 0; i < members.size(); i++) {
            members.get(i).sharedSlotsChanged(slot);
        }
    }

    /** The next look builds the cluster afresh; the labs of the members look at their tubes again. */
    void invalidate() {
        dirty = true;
        if (labsTold) {
            return;
        }
        labsTold = true;
        for (int i = 0; i < members.size(); i++) {
            LabNetwork lab = members.get(i).labOrNull();
            if (lab != null && lab.isAlive()) {
                lab.specimensMoved();
            }
        }
    }

    /** The next look builds the cluster afresh, without the labs looking again: the members stay the same. */
    void markDirty() {
        dirty = true;
    }

    /**
     * The vat at {@code pos} came, went, loaded or unloaded: its cluster and those of the vats beside it are built
     * afresh at their next look. Reads only loaded chunks. Block and chunk events only.
     */
    static void blockChanged(Level level, BlockPos pos, @Nullable MineralCluster own) {
        if (own != null) {
            own.invalidate();
        }
        for (Direction side : SIDES) {
            BlockPos next = pos.relative(side);
            if (Conduits.isChunkPresent(level, next.getX(), next.getZ())
                    && level.getBlockEntity(next) instanceof MineralVatBlockEntity vat) {
                MineralCluster cluster = vat.clusterOrNull();
                if (cluster != null) {
                    cluster.invalidate();
                }
            }
        }
    }

    /**
     * Builds the cluster of {@code from} from the loaded, live vats it touches, directly or through others, and gives
     * it to every member; hands cards that members other than the holder brought to the holder.
     */
    static MineralCluster build(MineralVatBlockEntity from) {
        ObjectArrayList<MineralVatBlockEntity> found = new ObjectArrayList<>();
        found.add(from);
        Level level = from.getLevel();
        LongOpenHashSet absent = new LongOpenHashSet();
        if (level != null && from.isAlive()) {
            LongOpenHashSet seen = new LongOpenHashSet();
            seen.add(from.getBlockPos().asLong());
            BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
            for (int i = 0; i < found.size(); i++) {
                BlockPos at = found.get(i).getBlockPos();
                for (Direction side : SIDES) {
                    next.setWithOffset(at, side);
                    if (!seen.add(next.asLong())) {
                        continue;
                    }
                    if (!Conduits.isChunkPresent(level, next.getX(), next.getZ())) {
                        absent.add(ChunkPos.asLong(next.getX() >> 4, next.getZ() >> 4));
                    } else if (level.getBlockEntity(next) instanceof MineralVatBlockEntity vat && vat.isAlive()) {
                        found.add(vat);
                    }
                }
            }
        }
        found.sort(ORDER);
        MineralVatBlockEntity holder = pickHolder(found);
        LongOpenHashSet present = new LongOpenHashSet();
        for (int i = 0; i < found.size(); i++) {
            BlockPos at = found.get(i).getBlockPos();
            // A vat asked while its own chunk is away is watched for nothing, or every look would build again.
            if (level != null && Conduits.isChunkPresent(level, at.getX(), at.getZ())) {
                present.add(ChunkPos.asLong(at.getX() >> 4, at.getZ() >> 4));
            }
        }
        MineralCluster cluster = new MineralCluster(found, holder, present.toLongArray(), absent.toLongArray());
        for (int i = 0; i < found.size(); i++) {
            found.get(i).joinCluster(cluster);
        }
        if (level != null) {
            for (int i = 0; i < found.size(); i++) {
                MineralVatBlockEntity member = found.get(i);
                if (member != holder && member.holdsShared()) {
                    cluster.handOver(level, member);
                }
            }
        }
        for (int i = 0; i < found.size(); i++) {
            found.get(i).clusterChanged();
        }
        return cluster;
    }

    /**
     * The holder of a new build: the first member that held its last cluster's shared slots and still holds something,
     * so the slots stay where a screen has them open; else the first that holds something; else the first.
     */
    private static MineralVatBlockEntity pickHolder(ObjectArrayList<MineralVatBlockEntity> found) {
        @Nullable
        MineralVatBlockEntity holding = null;
        for (int i = 0; i < found.size(); i++) {
            MineralVatBlockEntity member = found.get(i);
            if (!member.holdsShared()) {
                continue;
            }
            MineralCluster last = member.clusterOrNull();
            if (last != null && last.holder == member) {
                return member;
            }
            if (holding == null) {
                holding = member;
            }
        }
        return holding != null ? holding : found.get(0);
    }

    /**
     * Moves {@code member}'s cards and boosters into the holder's free slots that take them; what does not fit drops at
     * {@code member}. Each stack leaves the member before it goes anywhere, so nothing is counted twice.
     */
    private void handOver(Level level, MineralVatBlockEntity member) {
        ItemSlots from = member.slots();
        ItemSlots to = holder.slots();
        BlockPos pos = member.getBlockPos();
        for (int slot = MineralVatBlockEntity.UPGRADE_FIRST; slot < MineralVatBlockEntity.SIZE; slot++) {
            ItemStack stack = from.stack(slot).copy();
            if (stack.isEmpty()) {
                continue;
            }
            from.set(slot, ItemStack.EMPTY);
            for (int target = MineralVatBlockEntity.UPGRADE_FIRST; target < MineralVatBlockEntity.SIZE
                    && !stack.isEmpty(); target++) {
                if (to.stack(target).isEmpty() && !to.unknown(target) && to.accepts(target, stack)) {
                    int moved = to.insert(target, stack, false);
                    stack.shrink(moved);
                }
            }
            if (!stack.isEmpty()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, stack);
            }
        }
    }
}
