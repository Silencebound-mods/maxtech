package dev.silencebound.maxtech.lib.multiblock;

import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockCore;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import dev.silencebound.maxtech.lib.api.save.SaveInput;
import dev.silencebound.maxtech.lib.api.save.SaveOutput;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Lib's {@link MultiblockCore}: keeps what was loaded until the block entity is in a level, then restores it into the
 * level's index; saves the multiblock while its block is a core. Server thread.
 */
final class CoreHolder<S> implements MultiblockCore<S> {
    static final String KEY = "multiblock";

    private final MultiblockType<S> type;
    /** Loaded and not yet restored; saved again as it is if the block entity saves before it is in a level. */
    private @Nullable SavedMultiblock<S> pending;
    private @Nullable ServerLevel level;
    private long pos;
    /** The core's view at its last restore or lookup, so a save after the chunk left the index still writes it. */
    private @Nullable Multiblock<S> bound;

    CoreHolder(MultiblockType<S> type) {
        this.type = type;
    }

    @Override
    public void load(SaveInput input) {
        pending = input.read(KEY, SavedMultiblock.codec(type)).orElse(null);
    }

    @Override
    public void save(SaveOutput output) {
        Multiblock<S> view = current();
        if (view != null) {
            output.store(KEY, SavedMultiblock.codec(type), SavedMultiblock.of(view));
        } else if (pending != null) {
            output.store(KEY, SavedMultiblock.codec(type), pending);
        }
    }

    @Override
    public void onLoad(Level level, BlockPos at) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        this.level = server;
        this.pos = at.asLong();
        SavedMultiblock<S> saved = pending;
        pending = null;
        LevelMultiblocks multiblocks = LevelMultiblocks.of(server);
        MultiblockIndex<S> index = multiblocks.index(type);
        if (saved == null || saved.core != pos) {
            // Placed in this session (the place hook indexed it), a member, or data copied from another position.
            bound = index.coreAt(pos);
            return;
        }
        S state = saved.state.isPresent() ? saved.state.get() : type.newState();
        bound = index.restore(pos, saved.placedAt, state, saved.members, saved.dark, saved.limit,
                SavedMultiblock.savesMembers(type));
        multiblocks.scheduleRefills(index);
        multiblocks.connectionsLater(type, pos);
    }

    @Override
    public void onChunkUnloaded() {
        ServerLevel server = level;
        if (server == null) {
            return;
        }
        LevelMultiblocks multiblocks = LevelMultiblocks.ifPresent(server);
        MultiblockIndex<S> index = multiblocks == null ? null : multiblocks.indexIfPresent(type);
        if (index != null) {
            index.unload(pos);
        }
    }

    @Override
    public Optional<Multiblock<S>> multiblock() {
        ServerLevel server = level;
        if (server == null) {
            return Optional.empty();
        }
        LevelMultiblocks multiblocks = LevelMultiblocks.ifPresent(server);
        MultiblockIndex<S> index = multiblocks == null ? null : multiblocks.indexIfPresent(type);
        return index == null ? Optional.empty() : index.core(pos);
    }

    /** The view to save: the index's core here, else the bound one while it is still this position's live core. */
    private @Nullable Multiblock<S> current() {
        ServerLevel server = level;
        if (server == null) {
            return null;
        }
        LevelMultiblocks multiblocks = LevelMultiblocks.ifPresent(server);
        MultiblockIndex<S> index = multiblocks == null ? null : multiblocks.indexIfPresent(type);
        Multiblock<S> view = index == null ? null : index.coreAt(pos);
        if (view != null) {
            bound = view;
            return view;
        }
        Multiblock<S> last = bound;
        return last != null && last.core() == pos && last.size() > 0 ? last : null;
    }
}
