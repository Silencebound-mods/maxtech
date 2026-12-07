package dev.silencebound.maxtech.farms.lab;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/**
 * Finds the specimen blocks of kinds other than the gel vat (whose cage blocks the lab finds itself) beside a lab's
 * tubes. A lab asks the finders only for a neighbour that is nothing else it knows, on topology changes, never per
 * tick. Registered at setup (or by a GameTest); read on the server thread.
 */
public final class LabSpecimenFinders {
    /** Finds a specimen block at a position beside a lab tube. */
    @FunctionalInterface
    public interface Finder {
        /** The specimen block at {@code pos}, whose block entity is {@code entity} (null for none); null for none. */
        @Nullable
        LabSpecimen find(ServerLevel level, BlockPos pos, @Nullable BlockEntity entity);
    }

    private static volatile Finder[] finders = new Finder[0];

    private LabSpecimenFinders() {
    }

    /** Adds {@code finder}; a lab asks it from its tubes' next look on. */
    public static synchronized void register(Finder finder) {
        Finder[] current = finders;
        Finder[] next = Arrays.copyOf(current, current.length + 1);
        next[current.length] = finder;
        finders = next;
    }

    /** Removes {@code finder}, for GameTests that add their own kind. */
    public static synchronized void unregister(Finder finder) {
        Finder[] current = finders;
        for (int i = 0; i < current.length; i++) {
            if (current[i].equals(finder)) {
                Finder[] next = new Finder[current.length - 1];
                System.arraycopy(current, 0, next, 0, i);
                System.arraycopy(current, i + 1, next, i, current.length - i - 1);
                finders = next;
                return;
            }
        }
    }

    /** The first specimen block a finder sees at {@code pos} (a {@code BlockPos.asLong()} value), or null. */
    static @Nullable LabSpecimen find(ServerLevel level, long pos, @Nullable BlockEntity entity) {
        Finder[] current = finders;
        if (current.length == 0) {
            return null;
        }
        BlockPos at = BlockPos.of(pos);
        for (int i = 0; i < current.length; i++) {
            LabSpecimen found = current[i].find(level, at, entity);
            if (found != null) {
                return found;
            }
        }
        return null;
    }
}
