package dev.silencebound.maxtech.farms.harvest;

import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The harvest tables of the loaded datapacks ({@link HarvestTable}), by plant. When two files name the same plant, the
 * one with the greater id wins, as for mineral cultures. Replaced on every datapack load ({@link #load}, which also
 * forgets the made harvests, {@link Harvests#clear}); any thread.
 */
public final class HarvestTables {
    /** Where the files live under {@code data/<namespace>/}. */
    public static final String DIRECTORY = "maxtech_farms/harvest";

    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile Map<ResourceLocation, HarvestTable> byPlant = Map.of();

    private HarvestTables() {
    }

    /** Parses one file; an error names what is wrong. */
    public static DataResult<HarvestTable> parse(JsonElement json) {
        return HarvestTable.CODEC.parse(JsonOps.INSTANCE, json);
    }

    /** The tables of {@code files} (file id to its JSON), by plant; files that do not parse are logged and skipped. */
    public static Map<ResourceLocation, HarvestTable> parseAll(Map<ResourceLocation, JsonElement> files) {
        TreeMap<ResourceLocation, JsonElement> sorted = new TreeMap<>(
                Comparator.comparing(ResourceLocation::getNamespace).thenComparing(ResourceLocation::getPath));
        sorted.putAll(files);
        Map<ResourceLocation, HarvestTable> out = new HashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> file : sorted.entrySet()) {
            DataResult<HarvestTable> result = parse(file.getValue());
            Optional<HarvestTable> table = result.result();
            if (table.isPresent()) {
                out.put(table.get().plant(), table.get());
            } else {
                LOGGER.error("Skipping Farms harvest table {}: {}", file.getKey(),
                        result.error().map(DataResult.Error::message).orElse("unreadable"));
            }
        }
        return Map.copyOf(out);
    }

    /** Replaces the loaded tables with those of {@code files}; called when the datapacks load. */
    public static void load(Map<ResourceLocation, JsonElement> files) {
        set(parseAll(files));
    }

    /** Replaces the loaded tables; for the loader and GameTests. Forgets the made harvests. */
    public static void set(Map<ResourceLocation, HarvestTable> tables) {
        byPlant = Map.copyOf(tables);
        Harvests.clear();
    }

    /** Every loaded table, by plant. */
    public static Map<ResourceLocation, HarvestTable> all() {
        return byPlant;
    }

    /** The table of {@code plant}, or null when no datapack has one. */
    public static @Nullable HarvestTable get(ResourceLocation plant) {
        return byPlant.get(plant);
    }
}
