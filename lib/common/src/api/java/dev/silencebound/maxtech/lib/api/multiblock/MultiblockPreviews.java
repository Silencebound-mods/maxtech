package dev.silencebound.maxtech.lib.api.multiblock;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.ApiStatus;

/**
 * The in-world multiblock preview: while a player holds a block that is a member of a registered type (by the type's
 * {@link MemberRule} on the block's default state), the client asks every {@link #REQUEST_TICKS} ticks and the server
 * answers with the nearest multiblock of that type that has a member within {@link #NEAR} blocks of the player: its
 * members outlined (red in a conflict), the cells its {@link PreviewSource} adds as ghost cubes (green when one more
 * block helps, amber when not) and its first {@link Need} in the action bar. Nothing runs while no such block is held,
 * and the server answers each player at most once per {@link #REQUEST_TICKS}.
 *
 * <p>
 * Register on both sides during mod construction, after the type exists; any thread, though registering after the game
 * has started is not supported.
 */
@ApiStatus.Experimental
public final class MultiblockPreviews {
    /** How close (blocks, to a member's centre) a multiblock must be to the player to be previewed. */
    public static final int NEAR = 8;
    /** Most members one preview carries. */
    public static final int MAX_MEMBERS = 1024;
    /** Most growth cells one preview carries. */
    public static final int MAX_GROWTH = 512;
    /** Most lines one preview carries. */
    public static final int MAX_NEEDS = 64;
    /** How often the client asks while a member block is held, and how often the server answers one player. */
    public static final int REQUEST_TICKS = 10;

    private static volatile List<Entry<?>> entries = List.of();

    private MultiblockPreviews() {
    }

    /** Previews {@code type} with {@code source}; one source per type, a second registration replaces the first. */
    public static synchronized <S> void register(MultiblockType<S> type, PreviewSource<S> source) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(source, "source");
        List<Entry<?>> next = new ArrayList<>(entries.size() + 1);
        for (Entry<?> entry : entries) {
            if (entry.type() != type) {
                next.add(entry);
            }
        }
        next.add(new Entry<>(type, source));
        entries = List.copyOf(next);
    }

    /** Every registered type with its source, in registration order. */
    @ApiStatus.Internal
    public static List<Entry<?>> entries() {
        return entries;
    }

    /**
     * A registered type and its source.
     *
     * @param type
     *            the type
     * @param source
     *            what its preview shows
     */
    @ApiStatus.Internal
    public record Entry<S>(MultiblockType<S> type, PreviewSource<S> source) {
    }
}
