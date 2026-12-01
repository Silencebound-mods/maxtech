package dev.silencebound.maxtech.lib.api.save;

import com.mojang.serialization.Codec;
import org.jspecify.annotations.Nullable;

/**
 * A write-only view of data being saved: an object of named values and children. Lib passes one to every api
 * {@code save} method ({@code ConduitState}, {@code ItemSlots}, {@code ResourceTank}, {@code TransferPort},
 * {@code MachineProcess}, {@code RedstoneControl}); {@link SaveViews} makes one over Minecraft's own. It has the shape
 * of Minecraft 26.1's {@code ValueOutput}, so code written against it stays the same when Lib moves on; on 1.21.1 it
 * writes into a {@code CompoundTag} with the level's registries.
 * <p>
 * A value that fails to encode is logged with its path and left out. Writing a key again replaces it. Views are not
 * thread-safe; use one on the thread that saves.
 */
public interface SaveOutput {
    /** Stores {@code value} at {@code key}, encoded with {@code codec}. */
    <T> void store(String key, Codec<T> codec, T value);

    /** Stores {@code value} at {@code key}, or nothing when it is {@code null}. */
    <T> void storeNullable(String key, Codec<T> codec, @Nullable T value);

    /** Stores a boolean. */
    void putBoolean(String key, boolean value);

    /** Stores a byte. */
    void putByte(String key, byte value);

    /** Stores a short. */
    void putShort(String key, short value);

    /** Stores an int. */
    void putInt(String key, int value);

    /** Stores a long. */
    void putLong(String key, long value);

    /** Stores a float. */
    void putFloat(String key, float value);

    /** Stores a double. */
    void putDouble(String key, double value);

    /** Stores a string. */
    void putString(String key, String value);

    /** Stores an int array; later changes to {@code value} are not seen. */
    void putIntArray(String key, int[] value);

    /** A new, empty child object at {@code key}; an empty child is left out of the save. */
    SaveOutput child(String key);

    /** A new, empty list of child objects at {@code key}; an empty list is left out of the save. */
    ChildList childrenList(String key);

    /** A new, empty list at {@code key} whose elements are encoded with {@code codec}. */
    <T> TypedList<T> list(String key, Codec<T> codec);

    /** Removes whatever is stored at {@code key}. */
    void discard(String key);

    /** Whether nothing is stored yet. */
    boolean isEmpty();

    /** A list of child objects being saved. */
    interface ChildList {
        /** Appends a new, empty child and returns it. */
        SaveOutput addChild();

        /** Removes the last child added, for a child that turned out to have nothing to save. */
        void discardLast();

        /** Whether the list has no children. */
        boolean isEmpty();
    }

    /**
     * A list of values being saved.
     *
     * @param <T>
     *            the element type
     */
    interface TypedList<T> {
        /** Appends {@code value}; a value that fails to encode is logged and left out. */
        void add(T value);

        /** Whether the list has no elements. */
        boolean isEmpty();
    }
}
