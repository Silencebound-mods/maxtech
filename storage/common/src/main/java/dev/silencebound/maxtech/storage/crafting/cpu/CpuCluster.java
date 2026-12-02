package dev.silencebound.maxtech.storage.crafting.cpu;

import dev.silencebound.maxtech.lib.api.info.BlockInfoSink;
import dev.silencebound.maxtech.lib.api.multiblock.ConflictRule;
import dev.silencebound.maxtech.lib.api.multiblock.CoreMode;
import dev.silencebound.maxtech.lib.api.multiblock.FreeForm;
import dev.silencebound.maxtech.lib.api.multiblock.FreeFormPreview;
import dev.silencebound.maxtech.lib.api.multiblock.MemberRole;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockLogic;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import dev.silencebound.maxtech.lib.api.multiblock.Need;
import dev.silencebound.maxtech.lib.api.multiblock.PreviewSource;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cluster.ClusterNeeds;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A crafting CPU's cluster (M7 C3) on Lib's {@code lib.api.multiblock}: a designated {@link CpuCoreBlock core} with
 * {@link CpuPartBlock parts} joined face to face in any shape, in loaded chunks. Lib keeps the members on place and
 * break (no tick, nothing saved: a core finds its parts again on the block tick its load schedules), the connected
 * textures and the preview; this class counts the parts per kind and adds the CPU's needs lines. At most
 * {@code crafting.cpu.maxParts} parts join a core; more belong to none. Two cores reaching the same parts are a
 * conflict and both count nothing ({@link ConflictRule#NONE_WORK}). Server thread.
 */
public final class CpuCluster {
    /** The CPU's multiblock type: designated cores, members not saved, connected textures. */
    public static final MultiblockType<State> TYPE = FreeForm
            .<State>builder(MaxtechStorage.id("crafting_cpu"), CpuCluster::role).core(CoreMode.DESIGNATED)
            .conflict(ConflictRule.NONE_WORK).saveMembers(false)
            // The core counts as a member; the part limit does not count it.
            .ceiling(() -> StorageServerConfig.CPU_MAX_PARTS.getAsInt() + 1).logic(new Logic()).connectedTextures()
            .build(State::new);

    /** The preview while a CPU block is held; register it with {@code MultiblockPreviews}. */
    public static final PreviewSource<State> PREVIEW = new Preview();

    /**
     * What a cluster holds: parts per kind (co-processors per tier, research not checked), and whether another core
     * touches the cluster (a conflict).
     */
    public record Scan(int storage, int lanes, int caches, int basic, int advanced, int elite, boolean conflict) {
        /** A cluster with no parts. */
        public static final Scan EMPTY = new Scan(0, 0, 0, 0, 0, 0, false);

        /** Parts of {@code part}. */
        public int count(CpuPart part) {
            return switch (part) {
                case STORAGE -> storage;
                case LANE -> lanes;
                case CACHE -> caches;
                case CO_PROCESSOR_BASIC -> basic;
                case CO_PROCESSOR_ADVANCED -> advanced;
                case CO_PROCESSOR_ELITE -> elite;
            };
        }

        /** Every counted part. */
        public int total() {
            return storage + lanes + caches + basic + advanced + elite;
        }
    }

    private CpuCluster() {
    }

    private static MemberRole role(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CpuCoreBlock) {
            return MemberRole.CORE;
        }
        return block instanceof CpuPartBlock ? MemberRole.MEMBER : MemberRole.NONE;
    }

    /**
     * What a core holds for its cluster: the kind of each part as last read, so parts in unloaded chunks keep counting,
     * and the counts. Counted again only after Lib reported a change ({@link #changed}), when next read. Server thread.
     */
    public static final class State {
        private Long2ObjectOpenHashMap<CpuPart> kinds = new Long2ObjectOpenHashMap<>();
        private Long2ObjectOpenHashMap<CpuPart> spare = new Long2ObjectOpenHashMap<>();
        private Scan scan = Scan.EMPTY;
        private boolean dirty = true;
        private @Nullable Runnable listener;

        /** Runs {@code listener} after every change (the core's task, which may now fit a waiting job). */
        void listen(Runnable listener) {
            this.listener = listener;
        }

        /** The cluster changed: count again at the next read and tell the core. */
        void changed() {
            dirty = true;
            Runnable current = listener;
            if (current != null) {
                current.run();
            }
        }

        /** The counts of {@code multiblock}, whose state this is, read from {@code level} after a change. */
        Scan scan(ServerLevel level, Multiblock<State> multiblock) {
            if (dirty) {
                dirty = false;
                scan = count(level, multiblock);
            }
            return scan;
        }

        private Scan count(ServerLevel level, Multiblock<State> multiblock) {
            Long2ObjectOpenHashMap<CpuPart> next = spare;
            next.clear();
            int storage = 0;
            int lanes = 0;
            int caches = 0;
            int basic = 0;
            int advanced = 0;
            int elite = 0;
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (LongIterator it = multiblock.members().iterator(); it.hasNext();) {
                long pos = it.nextLong();
                CpuPart part = null;
                if (level.isLoaded(at.set(pos))) {
                    // Read again when loaded: a part swapped for another kind stays a member without an event.
                    if (level.getBlockState(at).getBlock() instanceof CpuPartBlock block) {
                        part = block.part();
                    }
                } else {
                    part = kinds.get(pos);
                }
                if (part != null) {
                    next.put(pos, part);
                    switch (part) {
                        case STORAGE -> storage++;
                        case LANE -> lanes++;
                        case CACHE -> caches++;
                        case CO_PROCESSOR_BASIC -> basic++;
                        case CO_PROCESSOR_ADVANCED -> advanced++;
                        case CO_PROCESSOR_ELITE -> elite++;
                    }
                }
            }
            spare = kinds;
            kinds = next;
            return new Scan(storage, lanes, caches, basic, advanced, elite, multiblock.conflict());
        }
    }

    /** Marks the state of every core an event touches changed. */
    private static final class Logic implements MultiblockLogic<State> {
        @Override
        public void formed(Multiblock<State> multiblock) {
            multiblock.state().changed();
        }

        @Override
        public void changed(Multiblock<State> multiblock, LongList added, LongList removed) {
            multiblock.state().changed();
        }

        @Override
        public void split(Multiblock<State> original, List<Multiblock<State>> parts) {
            original.state().changed();
            for (int i = 0; i < parts.size(); i++) {
                parts.get(i).state().changed();
            }
        }

        @Override
        public void unformed(Multiblock<State> multiblock) {
            multiblock.state().changed();
        }

        @Override
        public void limitChanged(Multiblock<State> multiblock, int oldLimit) {
            multiblock.state().changed();
        }
    }

    /** Adds the lines of {@code core}'s cluster to {@code out}: a heading, then what it lacks or wastes. */
    public static void needs(CpuCoreBlockEntity core, List<ClusterNeeds.Need> out) {
        Scan scan = core.cluster();
        ClusterNeeds.cpu(core.getBlockPos().asLong(), core.cpuTier().level(), scan.storage(), scan.lanes(),
                scan.caches(), core.conflict(), StorageServerConfig.CPU_MAX_PARTS.getAsInt(),
                CpuStats.Caps.of(core.cpuTier()), CpuStats.Parts.fromConfig(), coProcessors(core, scan), out);
    }

    /** The co-processor numbers of {@code scan} for the cluster of {@code core}, research checked. Server thread. */
    private static ClusterNeeds.CoProcessors coProcessors(CpuCoreBlockEntity core, Scan scan) {
        CpuStats.CoProcessors config = CpuStats.CoProcessors.fromConfig();
        int basic = core.counted(scan, CpuPart.CO_PROCESSOR_BASIC);
        int advanced = core.counted(scan, CpuPart.CO_PROCESSOR_ADVANCED);
        int elite = core.counted(scan, CpuPart.CO_PROCESSOR_ELITE);
        int blocks = scan.basic() + scan.advanced() + scan.elite();
        return new ClusterNeeds.CoProcessors(blocks, blocks - basic - advanced - elite,
                config.lanes(basic, advanced, elite), config.uncapped(basic, advanced, elite), config.max());
    }

    /** Whether one more {@code part} raises what {@code core}'s cluster can do. Server thread. */
    static boolean helps(CpuCoreBlockEntity core, CpuPart part) {
        Scan scan = core.cluster();
        int maxParts = StorageServerConfig.CPU_MAX_PARTS.getAsInt();
        if (part.coProcessor()) {
            ClusterNeeds.CoProcessors co = coProcessors(core, scan);
            return scan.total() < maxParts && co.lanes() < co.cap() && core.counts(part);
        }
        return ClusterNeeds.helps(scan.count(part), scan.total(), maxParts, CpuStats.Caps.of(core.cpuTier()),
                CpuStats.Parts.fromConfig(), part);
    }

    /** {@code need} as a line of Lib's preview. */
    public static Need line(ClusterNeeds.Need need) {
        BlockPos pos = BlockPos.of(need.pos());
        return Need.of(need.kind().key(), BlockInfoSink.Tone.valueOf(need.kind().tone().name()), need.a(), need.b(),
                need.c(), Component.literal(String.valueOf(pos.getX())), Component.literal(String.valueOf(pos.getY())),
                Component.literal(String.valueOf(pos.getZ())));
    }

    /**
     * The CPU's preview: Lib's growth frontier while a part is held (none for a held core, which would make a
     * conflict), green while one more of the held part raises a cap, and the cluster's lines without the heading.
     */
    private static final class Preview implements PreviewSource<State> {
        /** Only the frontier; helps and lines come from the core. */
        private static final FreeFormPreview<State> GROWTH = FreeFormPreview.<State>builder()
                .helps((multiblock, held) -> false).needs((multiblock, out) -> {
                }).build();

        @Override
        public void preview(ServerLevel level, Multiblock<State> multiblock, LongList members, BlockState held,
                Sink out) {
            if (!(level.getBlockEntity(BlockPos.of(multiblock.core())) instanceof CpuCoreBlockEntity core)) {
                return;
            }
            if (held.getBlock() instanceof CpuPartBlock part) {
                GROWTH.preview(level, multiblock, members, held, out);
                out.helps(helps(core, part.part()));
            }
            List<ClusterNeeds.Need> needs = new ArrayList<>();
            needs(core, needs);
            for (ClusterNeeds.Need need : needs) {
                if (need.kind() != ClusterNeeds.Kind.CPU) {
                    out.need(line(need));
                }
            }
        }
    }
}
