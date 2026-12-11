package dev.silencebound.maxtech.farms.lab;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.farms.MaxtechFarms;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The gel vat's view of each mob loot table, split into drop tiers ({@link LootTiers}) once per table and kept until
 * the table changes (a reload makes new table objects) or the tags change ({@link #clear}). Each player-kill chance (0
 * to {@link CycleNumbers#PLAYER_KILL_CAP} percent) gets its own decoded table, made the first time a vat rolls with it,
 * so a roll looks up a ready table and rolls it once per kill; a Lucky specimen's chances ({@link LootTiers#lucky}) get
 * tables of their own the same way, made again when {@code traits.luckyMultiplier} changes, and so does each catalyst
 * chance ({@link LootTiers#withCatalyst}) a block rolls with, by chance and player-kill chance. A table that cannot be
 * written as JSON (a mod's loot type without an encoder) is rolled as it is, without a player and without Lucky, and
 * logged once. Server thread only.
 */
// Tables are compared by identity on purpose: a reload makes new table objects, and EMPTY is one instance.
@SuppressWarnings("ReferenceEquality")
public final class DropTiers {
    /** Drops that need the player-kill card; skulls and heads by default. */
    public static final TagKey<Item> PLAYER_KILL_DROPS = TagKey.create(Registries.ITEM,
            MaxtechFarms.id("player_kill_drops"));
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Reference2ObjectOpenHashMap<ResourceKey<LootTable>, Tables> CACHE = new Reference2ObjectOpenHashMap<>();

    private DropTiers() {
    }

    /** One table's tiers and its decoded tables by player-kill chance. */
    public static final class Tables {
        private final LootTable source;
        private final LootTiers.@Nullable Split split;
        private final @Nullable LootTable[] byPercent = new LootTable[CycleNumbers.PLAYER_KILL_CAP + 1];
        /** The Lucky tables by player-kill chance, for {@link #luckyMultiplier}. */
        private final @Nullable LootTable[] luckyByPercent = new LootTable[CycleNumbers.PLAYER_KILL_CAP + 1];
        private double luckyMultiplier = Double.NaN;
        private LootTiers.@Nullable Split luckySplit;
        /** The catalyst tables by {@link #catalystKey}, without and with Lucky. */
        private final Int2ObjectOpenHashMap<LootTable> byCatalyst = new Int2ObjectOpenHashMap<>();
        private final Int2ObjectOpenHashMap<LootTable> luckyByCatalyst = new Int2ObjectOpenHashMap<>();

        private Tables(LootTable source, LootTiers.@Nullable Split split) {
            this.source = source;
            this.split = split;
        }

        /** Whether the table has no pools (or is missing), so the vat falls back to a virtual kill. */
        public boolean isEmpty() {
            return split == null ? source == LootTable.EMPTY : split.empty();
        }

        /** The common tier's JSON (what a vat without a player-kill card rolls), null when it could not be split. */
        public @Nullable JsonObject commonJson() {
            return split == null ? null : split.common();
        }

        /** Every entry's tier, empty for a table that could not be split. */
        public List<LootTiers.Classified> entries() {
            return split == null ? List.of() : split.entries();
        }

        /** Whether a catalyst opens anything in the table ({@link LootTiers.Split#opens()}); false when unsplit. */
        public boolean opensWithCatalyst() {
            return split != null && split.opens();
        }

        /**
         * The table to roll for a block whose player-kill chance is {@code percent}, Lucky multiplier {@code lucky} (1
         * for none) and catalyst chance {@code catalystPercent} (0 for none, clamped to 100). The same as
         * {@link #table(ServerLevel, int, double)} without a catalyst or when the catalyst opens nothing.
         */
        public LootTable table(ServerLevel level, int percent, double lucky, int catalystPercent) {
            if (catalystPercent <= 0 || !opensWithCatalyst() || source == LootTable.EMPTY) {
                return table(level, percent, lucky);
            }
            int index = Math.clamp(percent, 0, CycleNumbers.PLAYER_KILL_CAP);
            int key = catalystKey(Math.min(catalystPercent, 100), index);
            LootTiers.@Nullable Split from;
            Int2ObjectOpenHashMap<LootTable> cache;
            if (lucky == 1.0) {
                from = split;
                cache = byCatalyst;
            } else {
                // Brings the Lucky split up to date, and forgets the Lucky catalyst tables of an older multiplier.
                table(level, percent, lucky);
                from = luckySplit;
                cache = luckyByCatalyst;
            }
            LootTable made = cache.get(key);
            if (made != null) {
                return made;
            }
            made = from == null
                    ? source
                    : DropTiers.decode(level, source,
                            LootTiers.withCatalyst(from, Math.min(catalystPercent, 100), index));
            cache.put(key, made);
            return made;
        }

        private static int catalystKey(int catalystPercent, int playerKillIndex) {
            return catalystPercent * (CycleNumbers.PLAYER_KILL_CAP + 1) + playerKillIndex;
        }

        /** The table to roll for a vat whose player-kill chance is {@code percent} (clamped to 0 to the cap). */
        public LootTable table(ServerLevel level, int percent) {
            int index = Math.clamp(percent, 0, CycleNumbers.PLAYER_KILL_CAP);
            LootTable made = byPercent[index];
            if (made != null) {
                return made;
            }
            made = decode(level, index);
            byPercent[index] = made;
            return made;
        }

        /**
         * The table to roll for a vat whose player-kill chance is {@code percent} (clamped to 0 to the cap), with a
         * Lucky specimen's chances at {@code luckyMultiplier} times (1 for a specimen that is not Lucky).
         */
        public LootTable table(ServerLevel level, int percent, double lucky) {
            if (lucky == 1.0) {
                return table(level, percent);
            }
            if (lucky != luckyMultiplier) {
                Arrays.fill(luckyByPercent, null);
                luckyByCatalyst.clear();
                luckyMultiplier = lucky;
                LootTiers.Split current = split;
                luckySplit = current == null ? null : LootTiers.lucky(current, lucky);
            }
            int index = Math.clamp(percent, 0, CycleNumbers.PLAYER_KILL_CAP);
            LootTable made = luckyByPercent[index];
            if (made != null) {
                return made;
            }
            LootTiers.Split current = luckySplit;
            made = current == null || source == LootTable.EMPTY
                    ? source
                    : DropTiers.decode(level, source, LootTiers.withPlayerKill(current, index));
            luckyByPercent[index] = made;
            return made;
        }

        private LootTable decode(ServerLevel level, int percent) {
            LootTiers.Split current = split;
            if (current == null || source == LootTable.EMPTY) {
                return source;
            }
            return DropTiers.decode(level, source, LootTiers.withPlayerKill(current, percent));
        }
    }

    /**
     * {@code json} decoded as a table standing in for {@code source}, with its id for global loot modifiers; just
     * {@code source} when it does not decode.
     */
    private static LootTable decode(ServerLevel level, LootTable source, JsonObject json) {
        RegistryOps<JsonElement> ops = level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        LootTable decoded = LootTable.DIRECT_CODEC
                .parse(ops, json).resultOrPartial(error -> LOGGER
                        .warn("Specimen blocks roll loot table {} unchanged: {}", source.getLootTableId(), error))
                .orElse(source);
        ResourceLocation id = source.getLootTableId();
        if (decoded != source && id != null) {
            // Global loot modifiers match the table's id; the split table keeps the original's.
            decoded.setLootTableId(id);
        }
        return decoded;
    }

    /**
     * {@code source} with a Lucky specimen's chances at {@code multiplier} times ({@link LootTiers#lucky}), for tables
     * that are not split into tiers (a crop's block loot); {@code source} itself when it cannot be written as JSON.
     * Decodes every call: the caller keeps the result.
     */
    public static LootTable lucky(ServerLevel level, LootTable source, double multiplier) {
        if (source == LootTable.EMPTY) {
            return source;
        }
        JsonObject json = json(level, source);
        return json == null ? source : decode(level, source, LootTiers.lucky(json, multiplier).getAsJsonObject());
    }

    /**
     * The tiers of {@code source}, the table {@code key} names now; split on first use and again after the table
     * changed.
     */
    public static Tables of(ServerLevel level, ResourceKey<LootTable> key, LootTable source) {
        Tables cached = CACHE.get(key);
        if (cached != null && cached.source == source) {
            return cached;
        }
        Tables made = new Tables(source, split(level, source));
        CACHE.put(key, made);
        return made;
    }

    /** Forgets every split; the tags or the tables changed. */
    public static void clear() {
        CACHE.clear();
    }

    /** The tiers of {@code source}, or null when it cannot be written as JSON. */
    @VisibleForTesting
    static LootTiers.@Nullable Split split(ServerLevel level, LootTable source) {
        if (source == LootTable.EMPTY) {
            return new LootTiers.Split(new JsonObject(), List.of(), List.of(), true);
        }
        JsonObject json = json(level, source);
        return json == null ? null : LootTiers.split(json, DropTiers::isPlayerKillDrop);
    }

    /** {@code table} as JSON, or null when it cannot be written (a mod's loot type without an encoder). */
    static @Nullable JsonObject json(ServerLevel level, LootTable table) {
        RegistryOps<JsonElement> ops = level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        JsonElement json = LootTable.DIRECT_CODEC.encodeStart(ops, table).resultOrPartial(
                error -> LOGGER.warn("Gel vats roll loot table {} unchanged: {}", table.getLootTableId(), error))
                .orElse(null);
        return json != null && json.isJsonObject() ? json.getAsJsonObject() : null;
    }

    private static boolean isPlayerKillDrop(String itemId) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        return id != null && BuiltInRegistries.ITEM.getOptional(id)
                .map(item -> item.builtInRegistryHolder().is(PLAYER_KILL_DROPS)).orElse(false);
    }
}
