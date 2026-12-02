package dev.silencebound.maxtech.storage.crafting.record;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.crafting.worker.MachineRun;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.Direction;
// PLATFORM-LEAK: a recording reads the machine's NeoForge transfer handlers (amounts and which slots take inserts); it
// never inserts or extracts.
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
// PLATFORM-LEAK: see above.
import dev.silencebound.maxtech.lib.shim.transfer.resource.Resource;
import org.jspecify.annotations.Nullable;

/**
 * One look at a machine's contents through a {@link MachineRun}'s cached handlers (batch D): items and fluids on every
 * face, a slot counted as an input slot when it would take what it holds ({@code isValid}), else as an output slot. A
 * sided machine shows other slots on other faces (a furnace: input on top, fuel on the sides, result below), so every
 * face is read and a key counts with its largest amount on any one face, not the sum, as most machines show the same
 * slot on several faces. Reads only; server thread.
 */
final class MachineLook {
    final Map<StoredKey<?>, Long> inputs = new HashMap<>();
    final Map<StoredKey<?>, Long> outputs = new HashMap<>();
    private final Map<StoredKey<?>, Long> faceIn = new HashMap<>();
    private final Map<StoredKey<?>, Long> faceOut = new HashMap<>();

    /** Reads {@code run}'s machine now. */
    void read(MachineRun run) {
        inputs.clear();
        outputs.clear();
        for (Direction face : Direction.values()) {
            faceIn.clear();
            faceOut.clear();
            add(run.items(face));
            add(run.fluids(face));
            merge(faceIn, inputs);
            merge(faceOut, outputs);
        }
    }

    private <T extends Resource> void add(@Nullable ResourceHandler<T> handler) {
        if (handler == null) {
            return;
        }
        for (int i = 0; i < handler.size(); i++) {
            T resource = handler.getResource(i);
            long amount = handler.getAmountAsLong(i);
            if (resource.isEmpty() || amount <= 0) {
                continue;
            }
            StoredKey<?> key = StorageKeys.of(resource);
            (handler.isValid(i, resource) ? faceIn : faceOut).merge(key, amount, Long::sum);
        }
    }

    private static void merge(Map<StoredKey<?>, Long> face, Map<StoredKey<?>, Long> into) {
        for (Map.Entry<StoredKey<?>, Long> entry : face.entrySet()) {
            into.merge(entry.getKey(), entry.getValue(), Math::max);
        }
    }
}
