package dev.silencebound.maxtech.lib.api.logic;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * One number a sensor can read from the block it faces, which the block's mod knows how to get (a machine's progress,
 * say). It needs nothing but the block: no network, so a mod registers readings for its own blocks whatever mod hosts
 * the sensor. Registered once with {@link LogicRegistry#register(SensorReading)}; the id is saved in rules and must not
 * change. Immutable and safe on any thread; {@link #read} runs on the server thread.
 *
 * @param id
 *            the saved id, {@code namespace:path}
 * @param nameKey
 *            the lang key of the reading's player-facing name
 * @param appliesTo
 *            whether a block in this state has the reading; asked when the sensor's target changes, not per read
 * @param reader
 *            reads the value
 */
@ApiStatus.Experimental
public record SensorReading(ResourceLocation id, String nameKey, Predicate<BlockState> appliesTo, Reader reader) {
    /** Throws {@link IllegalArgumentException} for an empty lang key. */
    public SensorReading {
        if (nameKey.isEmpty()) {
            throw new IllegalArgumentException("Sensor reading " + id + " has no lang key");
        }
    }

    /** Whether a block in {@code state} has this reading. */
    public boolean appliesTo(BlockState state) {
        return appliesTo.test(state);
    }

    /** The value now; see {@link Reader#read}. */
    public long read(ServerLevel level, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity) {
        return reader.read(level, pos, state, blockEntity);
    }

    /**
     * Reads one value. Called on the server thread when a sensor reads its target (after a block update, or on the
     * sensor's poll interval), only for a loaded block whose state {@link SensorReading#appliesTo} accepts. It must
     * only read, return quickly and allocate nothing; a value the block does not have now reads 0. Throwing counts as 0
     * and is logged once by the host.
     */
    @FunctionalInterface
    public interface Reader {
        /**
         * The value of the block at {@code pos} now.
         *
         * @param blockEntity
         *            the block entity at {@code pos}, or null when the block has none
         */
        long read(ServerLevel level, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity);
    }
}
