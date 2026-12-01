package dev.silencebound.maxtech.lib.api.research;

import com.mojang.serialization.MapCodec;
import org.jetbrains.annotations.ApiStatus;

/**
 * A kind of {@link ResearchOption}: the {@code type} name it is written under in an entry's {@code any_of} and the
 * codec of its other fields. A tree registers its types with {@link TreeSpec.Builder#option}; names are per tree, so
 * two trees may each have a {@code task}. Immutable; any thread.
 *
 * @param name
 *            the {@code type} value, unique within a tree; {@code points} is taken by {@link PointsOption}
 * @param codec
 *            reads and writes the option's fields next to {@code type}
 */
@ApiStatus.Experimental
public record ResearchOptionType<T extends ResearchOption>(String name, MapCodec<T> codec) {
}
