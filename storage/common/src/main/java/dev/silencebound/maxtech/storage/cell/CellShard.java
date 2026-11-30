package dev.silencebound.maxtech.storage.cell;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapLike;
import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.save.StorageSaveFormats;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One of the {@link CellStorage#SHARDS} files the cells are saved in, {@code data/maxtech_storage_cells_<n>.dat}: the
 * cells whose id falls in it ({@link CellStorage#shardOf}), in the format the single {@code cells.dat} had
 * ({@code next_id} and the cell list). Each file is its own saved data, so it is written only when one of its cells
 * changed and gets Lib's backup and broken-file handling on its own.
 *
 * <p>
 * The codec cannot reach the cells' key registry, so a loaded shard holds its entries undecoded until its
 * {@link CellStorage} takes them in. Server thread only.
 */
final class CellShard extends CodecSavedData {
    final int index;
    final Long2ObjectOpenHashMap<CellStorage.StoredCell> cells = new Long2ObjectOpenHashMap<>();
    /** The storage the cells belong to; set when it makes or takes in the shard. */
    @Nullable
    CellStorage owner;
    /** Whether the shard was read from a file (or its backup); false for one made empty. */
    boolean decoded;
    /** Entries read from the file, until the owner loads them; with their ids, or {@code CellData.NO_ID}. */
    @Nullable
    List<Dynamic<?>> loaded;
    long @Nullable [] loadedIds;
    long loadedNextId = 1;

    CellShard(int index) {
        this.index = index;
    }

    /** The saved data type of shard {@code index}: {@code maxtech_storage:cells/<index>}. */
    static SavedDataType<CellShard> type(int index) {
        return StorageSaveFormats.savedData(MaxtechStorage.id("cells/" + index), () -> new CellShard(index),
                codec(index));
    }

    private static Codec<CellShard> codec(int index) {
        return new Codec<>() {
            @Override
            public <T> DataResult<T> encode(CellShard shard, DynamicOps<T> ops, T prefix) {
                CellStorage owner = shard.owner;
                if (owner == null) {
                    return DataResult.error(() -> "Cell shard " + index + " saved without its storage");
                }
                return owner.encodeShard(shard, ops, prefix);
            }

            @Override
            public <T> DataResult<Pair<CellShard, T>> decode(DynamicOps<T> ops, T input) {
                return CellShard.decode(index, ops, input).map(shard -> Pair.of(shard, input));
            }
        };
    }

    private static <T> DataResult<CellShard> decode(int index, DynamicOps<T> ops, T input) {
        DataResult<MapLike<T>> map = ops.getMap(input);
        if (map.isError()) {
            return DataResult.error(() -> "Cell shard " + index + " is no map");
        }
        MapLike<T> fields = map.getOrThrow();
        CellShard shard = new CellShard(index);
        T next = fields.get(CellStorage.NEXT_ID);
        shard.loadedNextId = next == null ? 1 : ops.getNumberValue(next).result().map(Number::longValue).orElse(1L);
        List<Dynamic<?>> entries = new ArrayList<>();
        T list = fields.get(CellStorage.CELLS);
        if (list != null) {
            DataResult<?> read = ops.getList(list).map(consumer -> {
                consumer.accept(entry -> entries.add(new Dynamic<>(ops, entry)));
                return entries;
            });
            if (read.isError()) {
                return DataResult.error(() -> "Cell list of shard " + index + " unreadable: " + read);
            }
        }
        long[] ids = new long[entries.size()];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = entries.get(i).get(CellStorage.ID).asNumber().result().map(Number::longValue)
                    .orElse(CellData.NO_ID);
        }
        shard.loaded = entries;
        shard.loadedIds = ids;
        shard.decoded = true;
        return DataResult.success(shard);
    }
}
