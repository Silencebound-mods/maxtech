package dev.silencebound.maxtech.storage.terminal;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.mojang.serialization.DynamicOps;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.List;

/**
 * The pins of the terminal prefs file as JSON, read with {@link StorageKeys#CODEC}: pins saved before kind keys (stack
 * keys) load as their kind keys, and one of a kind no loaded mod has loads as an unknown resource and is written back
 * unchanged. Item and fluid pins are written in the stack key format ({@link StorageKeys#STACK_FORMAT}), so a build
 * from before kind keys keeps them. Uses no client-only types, so the GameTests can load an old file. Pure; any thread.
 */
public final class TerminalPins {
    private TerminalPins() {
    }

    /** {@code pins} as a JSON array, in their order; a key that does not encode is left out. */
    public static JsonArray write(Iterable<KindKey<?>> pins, DynamicOps<JsonElement> ops) {
        JsonArray array = new JsonArray();
        for (KindKey<?> key : pins) {
            (StorageKeys.movable(key) ? StorageKeys.STACK_FORMAT : StorageKeys.CODEC).encodeStart(ops, key)
                    .ifSuccess(array::add);
        }
        return array;
    }

    /** The pins in {@code array}; one that does not decode (an item that left the game) costs only itself. */
    public static List<KindKey<?>> read(JsonArray array, DynamicOps<JsonElement> ops) {
        List<KindKey<?>> pins = new ArrayList<>(array.size());
        for (JsonElement element : array) {
            StorageKeys.CODEC.parse(ops, element).ifSuccess(pins::add);
        }
        return pins;
    }
}
