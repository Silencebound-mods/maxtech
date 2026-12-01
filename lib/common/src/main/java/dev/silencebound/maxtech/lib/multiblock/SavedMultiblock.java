package dev.silencebound.maxtech.lib.multiblock;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.multiblock.FreeForm;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import dev.silencebound.maxtech.lib.api.save.SaveFormat;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongLists;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a core saves for its multiblock: the position it was saved at (data copied to another position, such as an
 * item's, is not a multiblock there), placed time, active members in fill order, dark members, the limit at the last
 * fill and the state when the type saves one, with {@link #FORMAT}'s version. Members are long arrays.
 */
final class SavedMultiblock<S> {
    /** The saved format; add a step when it changes. */
    static final SaveFormat FORMAT = SaveFormat.builder("multiblock").build();

    private static final Codec<LongList> POSITIONS = Codec.LONG_STREAM
            .xmap(stream -> (LongList) LongArrayList.wrap(stream.toArray()), list -> Arrays.stream(list.toLongArray()));
    private static final Map<MultiblockType<?>, Codec<?>> CODECS = new ConcurrentHashMap<>();

    final long core;
    final long placedAt;
    final LongList members;
    final LongList dark;
    final int limit;
    final Optional<S> state;

    SavedMultiblock(long core, long placedAt, LongList members, LongList dark, int limit, Optional<S> state) {
        this.core = core;
        this.placedAt = placedAt;
        this.members = members;
        this.dark = dark;
        this.limit = limit;
        this.state = state;
    }

    /** What the core of {@code view} saves now; members only when its type saves them. */
    static <S> SavedMultiblock<S> of(Multiblock<S> view) {
        MultiblockType<S> type = view.type();
        boolean members = savesMembers(type);
        return new SavedMultiblock<>(view.core(), view.placedAt(),
                members ? new LongArrayList(view.members()) : LongLists.EMPTY_LIST,
                members ? new LongArrayList(view.darkMembers()) : LongLists.EMPTY_LIST, view.limit(),
                type.stateCodec().isPresent() ? Optional.of(view.state()) : Optional.empty());
    }

    static boolean savesMembers(MultiblockType<?> type) {
        return !(type.shape() instanceof FreeForm form) || form.saveMembers();
    }

    /** The versioned codec for {@code type}'s saves, made once per type. */
    @SuppressWarnings("unchecked") // CODECS holds each type's codec under that type.
    static <S> Codec<SavedMultiblock<S>> codec(MultiblockType<S> type) {
        return (Codec<SavedMultiblock<S>>) CODECS.computeIfAbsent(type, SavedMultiblock::build);
    }

    private static <S> Codec<SavedMultiblock<S>> build(MultiblockType<S> type) {
        MapCodec<Optional<S>> state = type.stateCodec().map(codec -> codec.optionalFieldOf("state"))
                .orElseGet(() -> MapCodec.unit(Optional.empty()));
        Codec<SavedMultiblock<S>> record = RecordCodecBuilder
                .create(instance -> instance.group(Codec.LONG.fieldOf("core").forGetter(saved -> saved.core),
                        Codec.LONG.fieldOf("placed_at").forGetter(saved -> saved.placedAt),
                        POSITIONS.optionalFieldOf("members", LongLists.EMPTY_LIST).forGetter(saved -> saved.members),
                        POSITIONS.optionalFieldOf("dark", LongLists.EMPTY_LIST).forGetter(saved -> saved.dark),
                        Codec.INT.fieldOf("limit").forGetter(saved -> saved.limit),
                        state.forGetter(saved -> saved.state)).apply(instance, SavedMultiblock::new));
        return FORMAT.codec(type.id(), record);
    }
}
