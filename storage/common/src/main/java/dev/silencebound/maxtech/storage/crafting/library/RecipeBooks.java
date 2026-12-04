package dev.silencebound.maxtech.storage.crafting.library;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.save.LegacySavedData;
import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.book.BookPreferences;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import dev.silencebound.maxtech.storage.save.KeptList;
import dev.silencebound.maxtech.storage.save.StorageSaveFormats;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;

/**
 * Every Recipe Library's book, in the Overworld's save data, keyed by the library id the core's item carries, so a book
 * survives its core being broken and placed again anywhere (recipe book design, "Data model and save"). The books are
 * saved in {@link #SHARDS} files, {@code data/maxtech_storage_recipes_<n>.dat}, picked by the id's low bits, so a
 * damaged file takes only its books out and a save writes only the files whose books changed; each file goes through
 * Lib's {@code SavedDataFiles} with its own backup, as the cells' files do. Empty books are not written. Server thread.
 */
public final class RecipeBooks {
    /** How many files the books are saved in. Fixed: a book's file follows from its id. */
    public static final int SHARDS = 16;
    private static final List<SavedDataType<Shard>> TYPES = types();

    private RecipeBooks() {
    }

    private static List<SavedDataType<Shard>> types() {
        List<SavedDataType<Shard>> types = new ArrayList<>(SHARDS);
        for (int i = 0; i < SHARDS; i++) {
            types.add(StorageSaveFormats.savedData(MaxtechStorage.id("recipes/" + i), Shard::new, Shard.CODEC));
        }
        return List.copyOf(types);
    }

    /** The file of the book {@code id}. */
    public static int shardOf(UUID id) {
        return (int) (id.getLeastSignificantBits() & (SHARDS - 1));
    }

    /** The saved data type of shard {@code index}; for tests. */
    public static SavedDataType<Shard> shardType(int index) {
        return TYPES.get(index);
    }

    /** Shard {@code index} of the server's books, from the Overworld's save data; for tests. */
    public static Shard shard(MinecraftServer server, int index) {
        return LegacySavedData.computeIfAbsent(server.overworld(), TYPES.get(index));
    }

    /** The book {@code id}, made empty when there is none yet. */
    public static RecipeBook book(MinecraftServer server, UUID id) {
        return shard(server, shardOf(id)).book(id);
    }

    /** The book {@code id}, if it exists. */
    public static Optional<RecipeBook> existing(MinecraftServer server, UUID id) {
        return Optional.ofNullable(shard(server, shardOf(id)).books.get(id));
    }

    /** One file of books. */
    public static final class Shard extends CodecSavedData {
        /** One book; {@code preferences} is left out while nothing is set, and older saves have none. */
        private record Entry(UUID id, KeptList<Recipe> recipes, BookPreferences preferences) {
            static final Codec<Entry> CODEC = RecordCodecBuilder
                    .create(instance -> instance.group(UUIDUtil.CODEC.fieldOf("id").forGetter(Entry::id),
                            KeptList.codec(RecipeCodecs.RECIPE).fieldOf("recipes").forGetter(Entry::recipes),
                            BookPreferences.CODEC.optionalFieldOf("preferences", BookPreferences.NONE)
                                    .forGetter(Entry::preferences))
                            .apply(instance, Entry::new));
        }

        static final Codec<Shard> CODEC = Entry.CODEC.listOf().xmap(Shard::new, Shard::entries);

        private final LinkedHashMap<UUID, RecipeBook> books = new LinkedHashMap<>();

        Shard() {
        }

        private Shard(List<Entry> entries) {
            for (Entry entry : entries) {
                books.put(entry.id(), new RecipeBook(entry.recipes(), entry.preferences(), this::setDirty));
            }
        }

        private List<Entry> entries() {
            List<Entry> entries = new ArrayList<>(books.size());
            for (Map.Entry<UUID, RecipeBook> book : books.entrySet()) {
                RecipeBook kept = book.getValue();
                if (!kept.isEmpty() || !kept.preferences().isEmpty()) {
                    entries.add(new Entry(book.getKey(), kept.saved(), kept.preferences()));
                }
            }
            return entries;
        }

        RecipeBook book(UUID id) {
            return books.computeIfAbsent(id, key -> new RecipeBook(KeptList.of(List.of()), this::setDirty));
        }

        /** The books this file holds, empty ones included; for tests. */
        public Map<UUID, RecipeBook> books() {
            return Collections.unmodifiableMap(books);
        }
    }
}
