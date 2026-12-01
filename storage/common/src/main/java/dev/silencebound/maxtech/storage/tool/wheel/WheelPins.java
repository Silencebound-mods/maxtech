package dev.silencebound.maxtech.storage.tool.wheel;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The pinned items of one wheel: {@link #SLOTS} slots, each empty or one {@link ItemKey}. Saved as the filled slots
 * only; a pin of an item that left the game (or a slot outside the wheel) costs only itself when it loads. Pure; any
 * thread, but not thread-safe.
 */
public final class WheelPins {
    /** Slots on the wheel (owner decision 2026-12-01: 8, so a slot is a 45 degree sector). */
    public static final int SLOTS = 8;

    private record Entry(int slot, Optional<ItemKey> key) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance
                .group(Codec.INT.fieldOf("slot").forGetter(Entry::slot),
                        // Lenient: an item that no longer exists reads as nothing instead of failing the save.
                        ItemKey.MAP_CODEC.codec().lenientOptionalFieldOf("key").forGetter(Entry::key))
                .apply(instance, Entry::new));
    }

    /** How the pins are saved: the filled slots. */
    public static final Codec<WheelPins> CODEC = Entry.CODEC.listOf().xmap(WheelPins::fromEntries,
            WheelPins::toEntries);

    private final @Nullable ItemKey[] keys = new ItemKey[SLOTS];

    /** The pin in {@code slot}; null when the slot is empty or outside the wheel. */
    public @Nullable ItemKey get(int slot) {
        return slot >= 0 && slot < SLOTS ? keys[slot] : null;
    }

    /** Pins {@code key} in {@code slot}, or empties it for null; returns false (nothing changes) for a bad slot. */
    public boolean set(int slot, @Nullable ItemKey key) {
        if (slot < 0 || slot >= SLOTS) {
            return false;
        }
        keys[slot] = key;
        return true;
    }

    /** Whether no slot is pinned. */
    public boolean isEmpty() {
        for (ItemKey key : keys) {
            if (key != null) {
                return false;
            }
        }
        return true;
    }

    /** The slots in order, empty ones as empty optionals; for sending to the client. */
    public List<Optional<ItemKey>> asList() {
        List<Optional<ItemKey>> list = new ArrayList<>(SLOTS);
        for (ItemKey key : keys) {
            list.add(Optional.ofNullable(key));
        }
        return list;
    }

    /** Pins read from {@code list} (the slots in order); extra entries are ignored. */
    public static WheelPins ofList(List<Optional<ItemKey>> list) {
        WheelPins pins = new WheelPins();
        for (int i = 0; i < list.size() && i < SLOTS; i++) {
            pins.keys[i] = list.get(i).orElse(null);
        }
        return pins;
    }

    private static WheelPins fromEntries(List<Entry> entries) {
        WheelPins pins = new WheelPins();
        for (Entry entry : entries) {
            if (entry.key().isPresent()) {
                pins.set(entry.slot(), entry.key().get());
            }
        }
        return pins;
    }

    private List<Entry> toEntries() {
        List<Entry> entries = new ArrayList<>(SLOTS);
        for (int i = 0; i < SLOTS; i++) {
            ItemKey key = keys[i];
            if (key != null) {
                entries.add(new Entry(i, Optional.of(key)));
            }
        }
        return entries;
    }
}
