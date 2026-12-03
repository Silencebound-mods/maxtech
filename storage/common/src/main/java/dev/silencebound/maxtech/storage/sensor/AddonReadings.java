package dev.silencebound.maxtech.storage.sensor;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.SensorReading;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The sensor readings other mods registered with Lib's logic api ({@link SensorReading}) that apply to one sensor's
 * target, and what the last read gave for each ({@code reading.<namespace:path>}, {@link SensorRef.Kind#READING}).
 * Which readings apply is asked only when the target's block state changes. A reading that throws reads 0, logged once
 * per reading per game session. Server thread only.
 */
final class AddonReadings {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Readings that threw once, so each is logged once. */
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

    /** One applying reading with its last value. */
    private static final class Slot {
        final SensorReading reading;
        final String name;
        final String id;
        long value;

        Slot(SensorReading reading) {
            this.reading = reading;
            this.name = reading.id().toString();
            this.id = SensorRef.reading(name).id();
        }
    }

    private static final Slot[] NONE = new Slot[0];

    private Slot[] slots = NONE;
    private @Nullable BlockState state;

    /**
     * Reads every reading that applies to {@code state}, the block at {@code pos}. Looks up the block entity only when
     * a reading applies; allocates only when the block state changed.
     */
    // Block states are interned per block, so identity tells a change.
    @SuppressWarnings("ReferenceEquality")
    void read(ServerLevel level, BlockPos pos, BlockState now) {
        if (now != state) {
            resolve(now);
        }
        if (slots.length == 0) {
            return;
        }
        BlockEntity entity = level.getBlockEntity(pos);
        for (Slot slot : slots) {
            try {
                slot.value = slot.reading.read(level, pos, now, entity);
            } catch (RuntimeException e) {
                slot.value = 0;
                failed(slot.name, e);
            }
        }
    }

    private void resolve(BlockState now) {
        state = now;
        List<SensorReading> all = LogicRegistry.readings();
        List<Slot> applying = new ArrayList<>(0);
        for (SensorReading reading : all) {
            boolean applies;
            try {
                applies = reading.appliesTo(now);
            } catch (RuntimeException e) {
                applies = false;
                failed(reading.id().toString(), e);
            }
            if (applies) {
                applying.add(new Slot(reading));
            }
        }
        slots = applying.isEmpty() ? NONE : applying.toArray(NONE);
    }

    private static void failed(String id, RuntimeException e) {
        if (FAILED.add(id)) {
            LOGGER.warn("Sensor reading {} failed; it reads 0", id, e);
        }
    }

    /** Forgets what applied and was read, as before the first read. */
    void clear() {
        slots = NONE;
        state = null;
    }

    /** The value of reading {@code name} ({@code namespace:path}); 0 when it does not apply to the target. */
    long value(String name) {
        Slot slot = slot(name);
        return slot == null ? 0 : slot.value;
    }

    /** Whether reading {@code name} applies to the target at the last read. */
    boolean found(String name) {
        return slot(name) != null;
    }

    private @Nullable Slot slot(String name) {
        for (Slot slot : slots) {
            if (slot.name.equals(name)) {
                return slot;
            }
        }
        return null;
    }

    /** Adds the readings as the screen lists them, grouped under their mod's namespace. */
    void list(List<SensorValue> values) {
        for (Slot slot : slots) {
            values.add(new SensorValue(slot.id, Component.translatable(slot.reading.nameKey()), slot.value,
                    SensorUnit.CUSTOM, "", slot.reading.id().getNamespace(), true));
        }
    }

    /** Readings that apply; for the list's room. */
    int size() {
        return slots.length;
    }
}
