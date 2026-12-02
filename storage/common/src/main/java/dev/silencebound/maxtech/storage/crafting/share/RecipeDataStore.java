package dev.silencebound.maxtech.storage.crafting.share;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.save.LegacySavedData;
import dev.silencebound.maxtech.lib.shim.saving.CodecSavedData;
import dev.silencebound.maxtech.lib.shim.saving.SavedDataType;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import dev.silencebound.maxtech.storage.save.KeptList;
import dev.silencebound.maxtech.storage.save.StorageSaveFormats;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The recipes of every Recipe Data item, in the Overworld's save data ({@code data/maxtech_storage_recipe_data.dat}),
 * keyed by the id the item carries ({@link RecipeDataRef}); the item itself stays small (batch D review). An entry
 * holds at most {@link RecipeData#MAX_RECIPES} recipes, as a full Recipe Book does.
 *
 * <p>
 * An entry is freed only when another takes its place: copying onto an item that has one overwrites it, and when a new
 * entry would make more than {@code crafting.recipeLibrary.recipeDataEntries}, the one used longest ago (written or
 * imported from) is dropped. A destroyed item's entry cannot be found cheaply, so it stays until it is the oldest. An
 * item whose entry was dropped, or that came from another world, holds nothing. Server thread.
 */
public final class RecipeDataStore extends CodecSavedData {
    private static final Logger LOGGER = LogUtils.getLogger();

    private record Entry(UUID id, long used, KeptList<Recipe> recipes) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance
                .group(UUIDUtil.CODEC.fieldOf("id").forGetter(Entry::id),
                        Codec.LONG.fieldOf("used").forGetter(Entry::used),
                        KeptList.codec(RecipeCodecs.RECIPE).fieldOf("recipes").forGetter(Entry::recipes))
                .apply(instance, Entry::new));
    }

    private record Saved(long clock, List<Entry> entries) {
        static final Codec<Saved> CODEC = RecordCodecBuilder
                .create(instance -> instance
                        .group(Codec.LONG.fieldOf("clock").forGetter(Saved::clock),
                                Entry.CODEC.listOf().fieldOf("entries").forGetter(Saved::entries))
                        .apply(instance, Saved::new));
    }

    static final Codec<RecipeDataStore> CODEC = Saved.CODEC.xmap(RecipeDataStore::new, RecipeDataStore::saved);
    private static final SavedDataType<RecipeDataStore> TYPE = StorageSaveFormats
            .savedData(MaxtechStorage.id("recipe_data"), RecipeDataStore::new, CODEC);

    private final LinkedHashMap<UUID, Entry> entries = new LinkedHashMap<>();
    /** Counts writes and imports; an entry's {@code used} is the count at its last one. */
    private long clock;
    private long version;

    RecipeDataStore() {
    }

    private RecipeDataStore(Saved saved) {
        clock = saved.clock();
        for (Entry entry : saved.entries()) {
            entries.put(entry.id(), entry);
        }
    }

    private Saved saved() {
        return new Saved(clock, new ArrayList<>(entries.values()));
    }

    /** The server's store, from the Overworld's save data. */
    public static RecipeDataStore get(MinecraftServer server) {
        return LegacySavedData.computeIfAbsent(server.overworld(), TYPE);
    }

    /** The saved data type; for tests. */
    public static SavedDataType<RecipeDataStore> type() {
        return TYPE;
    }

    /**
     * Writes {@code data} as entry {@code id}, replacing what it held, and drops the oldest other entries past the
     * configured count.
     */
    public void write(UUID id, RecipeData data) {
        write(id, data, StorageServerConfig.RECIPE_DATA_ENTRIES.getAsInt());
    }

    /** {@link #write(UUID, RecipeData)} keeping at most {@code cap} entries; tests pass their own cap. */
    public void write(UUID id, RecipeData data, int cap) {
        entries.remove(id);
        entries.put(id, new Entry(id, ++clock, KeptList.of(data.recipes())));
        while (entries.size() > Math.max(1, cap)) {
            UUID oldest = oldest(id);
            if (oldest == null) {
                break;
            }
            entries.remove(oldest);
        }
        changed();
    }

    private @Nullable UUID oldest(UUID keep) {
        UUID oldest = null;
        long used = Long.MAX_VALUE;
        for (Entry entry : entries.values()) {
            if (entry.used() < used && !entry.id().equals(keep)) {
                oldest = entry.id();
                used = entry.used();
            }
        }
        return oldest;
    }

    /** The recipes of entry {@code id} without counting it as used; empty when there is none or it is broken. */
    public Optional<RecipeData> peek(UUID id) {
        Entry entry = entries.get(id);
        if (entry == null) {
            return Optional.empty();
        }
        List<Recipe> recipes = entry.recipes().known();
        String problem = RecipeData.problem(recipes);
        if (problem != null) {
            LOGGER.warn("Recipe data {} is not used: {}", id, problem);
            return Optional.empty();
        }
        return Optional.of(new RecipeData(recipes));
    }

    /** The recipes of entry {@code id}, counting it as used now; empty when there is none or it is broken. */
    public Optional<RecipeData> use(UUID id) {
        Optional<RecipeData> data = peek(id);
        Entry entry = entries.get(id);
        if (data.isPresent() && entry != null) {
            entries.put(id, new Entry(id, ++clock, entry.recipes()));
            setDirty();
        }
        return data;
    }

    /** Whether entry {@code id} exists. */
    public boolean has(UUID id) {
        return entries.containsKey(id);
    }

    /** How many entries there are. */
    public int size() {
        return entries.size();
    }

    /** Counts changes to the entries' recipes, for menus that show them. */
    public long version() {
        return version;
    }

    /** Drops entry {@code id}; for tests. */
    public void dropForTests(UUID id) {
        entries.remove(id);
        changed();
    }

    private void changed() {
        version++;
        setDirty();
    }

    /** Each entry's last use, as counted by the store; for tests. */
    public Map<UUID, Long> usedForTests() {
        Map<UUID, Long> used = new LinkedHashMap<>();
        for (Entry entry : entries.values()) {
            used.put(entry.id(), entry.used());
        }
        return used;
    }
}
