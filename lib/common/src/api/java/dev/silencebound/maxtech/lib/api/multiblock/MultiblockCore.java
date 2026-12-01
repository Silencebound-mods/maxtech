package dev.silencebound.maxtech.lib.api.multiblock;

import dev.silencebound.maxtech.lib.api.save.SaveInput;
import dev.silencebound.maxtech.lib.api.save.SaveOutput;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus;

/**
 * What a core's block entity holds for its multiblock: it saves the multiblock while the block is its core (members,
 * dark members, placed time, the limit at the last fill and the state, with a format version) and puts it back into the
 * level's index when the chunk loads, so loading searches nothing. Make one per block entity with
 * {@link Multiblocks#newCore}; in {@link CoreMode#ELECTED} mode every member's block entity holds one, since any member
 * can become the core, and in {@link CoreMode#DESIGNATED} mode the core blocks' do.
 *
 * <p>
 * Wire it to the block entity: {@link #load} from {@code loadAdditional}, {@link #save} from {@code saveAdditional},
 * {@link #onLoad} from NeoForge's {@code onLoad} and {@link #onChunkUnloaded} from {@code onChunkUnloaded}. While the
 * core's chunk is unloaded its multiblock is inactive: it is out of the index and its members find none. Server thread;
 * on a client every call does nothing.
 */
@ApiStatus.Experimental
public interface MultiblockCore<S> {
    /** Reads what {@link #save} wrote; the multiblock goes into the index at {@link #onLoad}. */
    void load(SaveInput input);

    /** Writes the multiblock while this block is its core; writes nothing for a member that is not one. */
    void save(SaveOutput output);

    /**
     * The block entity is in the level: a loaded core puts its saved multiblock into the index, dropping members that
     * were broken while it was unloaded and merging with multiblocks that took members meanwhile; a type that saves no
     * members finds them again on the core's next block tick.
     */
    void onLoad(Level level, BlockPos pos);

    /** The chunk unloads: a core takes its multiblock out of the index, without events. */
    void onChunkUnloaded();

    /** The multiblock whose core is this block, while it is loaded; empty for other members and on a client. */
    Optional<Multiblock<S>> multiblock();
}
