package dev.silencebound.maxtech.lib.api.save;

import com.mojang.serialization.Codec;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A read-only view of saved data: an object of named values and children, as a block entity or a saved part reads it.
 * Lib passes one to every api {@code load} method ({@code ConduitState}, {@code ItemSlots}, {@code ResourceTank},
 * {@code TransferPort}, {@code MachineProcess}, {@code RedstoneControl}); {@link SaveViews} makes one over Minecraft's
 * own. It has the shape of Minecraft 26.1's {@code ValueInput}, so code written against it stays the same when Lib
 * moves on; on 1.21.1 it reads a {@code CompoundTag} with the level's registries.
 * <p>
 * Missing or mistyped values read as empty or as the default, never as an error: a mistyped value or a codec that fails
 * is logged with its path. Views are not thread-safe; use one on the thread that loads.
 */
public interface SaveInput {
    /** The keys of this object's own values and children. */
    Set<String> keySet();

    /** The value at {@code key} decoded with {@code codec}; empty when it is missing or does not decode. */
    <T> Optional<T> read(String key, Codec<T> codec);

    /** The child object at {@code key}; empty when it is missing, not an object or an empty object. */
    Optional<SaveInput> child(String key);

    /** The child object at {@code key}, or an empty object that reads every key as missing. */
    SaveInput childOrEmpty(String key);

    /** The list of child objects at {@code key}; empty when it is missing or not a list of objects. */
    Optional<ChildList> childrenList(String key);

    /** The list of child objects at {@code key}, or an empty list. */
    ChildList childrenListOrEmpty(String key);

    /** The list at {@code key}, each element decoded with {@code codec}; elements that fail are skipped. */
    <T> Optional<TypedList<T>> list(String key, Codec<T> codec);

    /** {@link #list}, or an empty list. */
    <T> TypedList<T> listOrEmpty(String key, Codec<T> codec);

    /** The boolean at {@code key}, or {@code fallback}. */
    boolean getBooleanOr(String key, boolean fallback);

    /** The byte at {@code key}, or {@code fallback}. */
    byte getByteOr(String key, byte fallback);

    /** The short at {@code key} (widened), or {@code fallback}. */
    int getShortOr(String key, short fallback);

    /** The int at {@code key}; empty when it is missing or not a number. */
    Optional<Integer> getInt(String key);

    /** The int at {@code key}, or {@code fallback}. */
    int getIntOr(String key, int fallback);

    /** The long at {@code key}; empty when it is missing or not a number. */
    Optional<Long> getLong(String key);

    /** The long at {@code key}, or {@code fallback}. */
    long getLongOr(String key, long fallback);

    /** The float at {@code key}, or {@code fallback}. */
    float getFloatOr(String key, float fallback);

    /** The double at {@code key}, or {@code fallback}. */
    double getDoubleOr(String key, double fallback);

    /** The string at {@code key}; empty when it is missing or not a string. */
    Optional<String> getString(String key);

    /** The string at {@code key}, or {@code fallback}. */
    String getStringOr(String key, String fallback);

    /** The int array at {@code key}; empty when it is missing or not an int array. */
    Optional<int[]> getIntArray(String key);

    /** A list of saved child objects, in saved order. */
    interface ChildList extends Iterable<SaveInput> {
        /** Whether the list has no children. */
        boolean isEmpty();

        /** The children in order. */
        Stream<SaveInput> stream();
    }

    /**
     * A list of decoded values, in saved order.
     *
     * @param <T>
     *            the element type
     */
    interface TypedList<T> extends Iterable<T> {
        /** Whether the list has no elements. */
        boolean isEmpty();

        /** The elements in order. */
        Stream<T> stream();
    }
}
