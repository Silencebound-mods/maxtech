package dev.silencebound.maxtech.storage.controller;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.multiblock.CoreMode;
import dev.silencebound.maxtech.lib.api.multiblock.FreeForm;
import dev.silencebound.maxtech.lib.api.multiblock.FreeFormPreview;
import dev.silencebound.maxtech.lib.api.multiblock.MemberRole;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockCore;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockLogic;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.multiblock.PreviewSource;
import dev.silencebound.maxtech.lib.multiblock.LevelMultiblocks;
import dev.silencebound.maxtech.lib.multiblock.MultiblockIndex;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cluster.ClusterLines;
import dev.silencebound.maxtech.storage.cluster.ClusterNeeds;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongLists;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

/**
 * The storage controller's multiblock (M7R item 1) on Lib's {@code lib.api.multiblock}: controller blocks joined face
 * to face in any shape, the core elected (any block can hold the network's state; two multiblocks that touch merge into
 * the one placed first; a broken core hands over to the first loaded member). Lib keeps the members on place and break,
 * saves them with the core, keeps the connected textures and shows the preview. Of the members the first
 * {@link State#cap()} (the research size cap, {@code controller.size.*}) are active and the rest dark; a fill takes at
 * most {@code controller.size.max} blocks, more belong to no controller. What a controller holds (FE, cards, records,
 * name, settings) stays in its {@link ControllerBlockEntity}; this class's {@link MultiblockLogic} moves it on a merge
 * and a hand-over and has the core settle the rest on its next block tick. Server thread.
 */
public final class ControllerMultiblock {
    /** The controller's multiblock type: elected cores, members and the size cap saved, connected textures. */
    public static final MultiblockType<State> TYPE = FreeForm
            .<State>builder(MaxtechStorage.id("storage_controller"), ControllerMultiblock::role).core(CoreMode.ELECTED)
            .ceiling(StorageServerConfig.SIZE_MAX).limit(multiblock -> multiblock.state().cap()).saveState(State.CODEC)
            .logic(new Logic()).connectedTextures().build(State::new);

    /**
     * The preview while a controller block is held: Lib's growth frontier, green while one more block would be active,
     * and the controller's size line.
     */
    public static final PreviewSource<State> PREVIEW = FreeFormPreview.<State>builder()
            .needs(ControllerMultiblock::needs).build();

    /**
     * Lib's saved record as the core writes it ({@code multiblock}: core, placed time, members, dark, limit, state).
     */
    static final String SAVED_KEY = "multiblock";

    /** The level Lib's events for this type are about, set around every call into Lib. */
    private static @Nullable ServerLevel acting;

    private ControllerMultiblock() {
    }

    private static MemberRole role(BlockState state) {
        return state.getBlock() instanceof ControllerBlock ? MemberRole.MEMBER : MemberRole.NONE;
    }

    /**
     * What the core holds for Lib: the size cap its owner's research allows, as of its last settle; saved with the
     * members. Server thread.
     */
    public static final class State {
        static final Codec<State> CODEC = Codec.INT.fieldOf("cap").codec().xmap(State::new, State::cap);

        private int cap;

        State() {
            this(StorageServerConfig.SIZE_BASE.getAsInt());
        }

        State(int cap) {
            this.cap = cap;
        }

        /** How many blocks may be active. */
        public int cap() {
            return cap;
        }

        void setCap(int cap) {
            this.cap = cap;
        }
    }

    /** The multiblock the block at {@code pos} belongs to, or null; one index lookup, no allocation. */
    static @Nullable Multiblock<State> find(ServerLevel level, long pos) {
        LevelMultiblocks multiblocks = LevelMultiblocks.ifPresent(level);
        MultiblockIndex<State> index = multiblocks == null ? null : multiblocks.indexIfPresent(TYPE);
        return index == null ? null : index.at(pos);
    }

    /** The multiblock whose core stands at {@code pos}, or null. */
    static @Nullable Multiblock<State> core(ServerLevel level, long pos) {
        LevelMultiblocks multiblocks = LevelMultiblocks.ifPresent(level);
        MultiblockIndex<State> index = multiblocks == null ? null : multiblocks.indexIfPresent(TYPE);
        return index == null ? null : index.coreAt(pos);
    }

    /** {@link Multiblocks#onPlace}, with the events about {@code level}. */
    static void onPlace(ServerLevel level, BlockPos pos) {
        ServerLevel previous = enter(level);
        try {
            Multiblocks.onPlace(TYPE, level, pos);
        } finally {
            acting = previous;
        }
    }

    /** {@link Multiblocks#onRemove}, with the events about {@code level}. */
    static void onRemove(ServerLevel level, BlockPos pos) {
        ServerLevel previous = enter(level);
        try {
            Multiblocks.onRemove(TYPE, level, pos);
        } finally {
            acting = previous;
        }
    }

    /** {@link Multiblocks#tick}: the waiting fill, if any, and the connections. */
    static void tick(ServerLevel level, BlockPos pos) {
        ServerLevel previous = enter(level);
        try {
            Multiblocks.tick(TYPE, level, pos);
        } finally {
            acting = previous;
        }
    }

    /** Fills the multiblock of {@code pos} again now, waiting or not (tests and diagnostics), then its connections. */
    static void refill(ServerLevel level, BlockPos pos) {
        ServerLevel previous = enter(level);
        try {
            LevelMultiblocks multiblocks = LevelMultiblocks.of(level);
            MultiblockIndex<State> index = multiblocks.index(TYPE);
            index.refill(pos.asLong(), level.getGameTime());
            multiblocks.scheduleRefills(index);
            Multiblocks.tick(TYPE, level, pos);
        } finally {
            acting = previous;
        }
    }

    /** {@link Multiblocks#updateLimit}, with the events about {@code level}. */
    static void updateLimit(ServerLevel level, BlockPos pos) {
        ServerLevel previous = enter(level);
        try {
            Multiblocks.updateLimit(TYPE, level, pos);
        } finally {
            acting = previous;
        }
    }

    /** {@link MultiblockCore#onLoad}: a loaded core puts its saved multiblock back, which may merge. */
    static void load(ServerLevel level, BlockPos pos, MultiblockCore<State> core) {
        ServerLevel previous = enter(level);
        try {
            core.onLoad(level, pos);
        } finally {
            acting = previous;
        }
    }

    private static @Nullable ServerLevel enter(ServerLevel level) {
        ServerLevel previous = acting;
        acting = level;
        return previous;
    }

    /**
     * The controller block entity at {@code pos} if its chunk is loaded and it exists; never makes one (a block placed
     * right now gets its block entity only after its {@code onPlace}).
     */
    static @Nullable ControllerBlockEntity entity(ServerLevel level, long pos) {
        BlockPos at = BlockPos.of(pos);
        if (!level.isLoaded(at)) {
            return null;
        }
        return level.getChunkAt(at).getBlockEntity(at,
                LevelChunk.EntityCreationType.CHECK) instanceof ControllerBlockEntity entity ? entity : null;
    }

    private static void needs(Multiblock<State> multiblock, PreviewSource.Sink out) {
        List<ClusterNeeds.Need> lines = new ArrayList<>(1);
        ClusterNeeds.controller(multiblock.core(), multiblock.members().size(), multiblock.limit(),
                StorageServerConfig.SIZE_MAX.getAsInt(), !multiblock.darkMembers().isEmpty(), false, lines);
        for (ClusterNeeds.Need need : lines) {
            out.need(ClusterLines.line(need));
        }
    }

    /**
     * The member lists of a core's saved record ({@link #SAVED_KEY}, Lib's format: active members core first, dark
     * members, the limit at the last fill), for a block entity read outside a level, which Lib does not restore.
     */
    record Saved(long core, LongList members, LongList dark, int limit) {
        private static final Codec<LongList> POSITIONS = Codec.LONG_STREAM.xmap(
                stream -> (LongList) LongArrayList.wrap(stream.toArray()), list -> Arrays.stream(list.toLongArray()));
        static final Codec<Saved> CODEC = RecordCodecBuilder
                .create(instance -> instance.group(Codec.LONG.fieldOf("core").forGetter(Saved::core),
                        POSITIONS.optionalFieldOf("members", LongLists.EMPTY_LIST).forGetter(Saved::members),
                        POSITIONS.optionalFieldOf("dark", LongLists.EMPTY_LIST).forGetter(Saved::dark),
                        Codec.INT.fieldOf("limit").forGetter(Saved::limit)).apply(instance, Saved::new));
    }

    /**
     * Storage's side of Lib's events: a merge moves the absorbed controller's cards, records and recovery rows into the
     * survivor; a hand-over moves the broken core's whole state to the new core; a split-off part becomes a controller
     * of its own; every change has the core settle on its next block tick (counts, FE, card slots, member status).
     */
    private static final class Logic implements MultiblockLogic<State> {
        @Override
        public void formed(Multiblock<State> multiblock) {
            ServerLevel level = acting;
            ControllerBlockEntity core = level == null ? null : entity(level, multiblock.core());
            if (level != null && core != null && !core.isRemoved()) {
                // A part split off, or a block that rejoined alone; a placed block has no block entity yet.
                core.formedByLib(level);
            }
        }

        @Override
        public void changed(Multiblock<State> multiblock, LongList added, LongList removed) {
            ServerLevel level = acting;
            if (level == null) {
                return;
            }
            settle(level, multiblock.core());
            for (int i = 0; i < removed.size(); i++) {
                long pos = removed.getLong(i);
                ControllerBlockEntity left = entity(level, pos);
                if (left != null && !left.isRemoved()
                        && level.getBlockState(BlockPos.of(pos)).getBlock() instanceof ControllerBlock
                        && find(level, pos) == null) {
                    // Over the size maximum: it belongs to no controller until there is room.
                    left.leftByLib(level);
                }
            }
        }

        @Override
        public void merged(Multiblock<State> survivor, Multiblock<State> absorbed) {
            ServerLevel level = acting;
            if (level == null) {
                return;
            }
            ControllerBlockEntity winner = entity(level, survivor.core());
            ControllerBlockEntity loser = entity(level, absorbed.core());
            if (loser != null && loser != winner) {
                loser.mergedByLib(level, winner, survivor);
            }
            settle(level, survivor.core());
        }

        @Override
        public void split(Multiblock<State> original, List<Multiblock<State>> parts) {
            // A part keeps the cap until its own core settles.
            for (int i = 0; i < parts.size(); i++) {
                parts.get(i).state().setCap(original.state().cap());
            }
        }

        @Override
        public void coreMoved(Multiblock<State> multiblock, long oldCore) {
            ServerLevel level = acting;
            if (level == null) {
                return;
            }
            ControllerBlockEntity old = entity(level, oldCore);
            ControllerBlockEntity successor = entity(level, multiblock.core());
            if (old != null && successor != null && old != successor) {
                old.handOverByLib(level, successor, multiblock);
            }
        }

        @Override
        public void limitChanged(Multiblock<State> multiblock, int oldLimit) {
            ServerLevel level = acting;
            if (level != null) {
                settle(level, multiblock.core());
            }
        }

        private static void settle(ServerLevel level, long core) {
            ControllerBlockEntity entity = entity(level, core);
            if (entity != null) {
                entity.requestSettle();
            }
        }
    }
}
