package dev.silencebound.maxtech.farms.mineral;

import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The mineral cultures of the loaded datapacks ({@link MineralCulture}), by the specimen they grow. A pack changes a
 * culture's outputs or medium by overriding its file, or adds one for another specimen; when two files name the same
 * specimen, the one with the greater id wins. Replaced on every datapack load; any thread.
 */
public final class MineralCultures {
    /** Where the files live under {@code data/<namespace>/}. */
    public static final String DIRECTORY = "maxtech_farms/mineral_cultures";

    private static final Logger LOGGER = LogUtils.getLogger();

    private static volatile Map<ResourceLocation, MineralCulture> bySpecimen = Map.of();
    /** Counts loads, so vats know when to look their culture up again. */
    private static final AtomicInteger GENERATION = new AtomicInteger();

    private MineralCultures() {
    }

    /** Parses one file; an error names what is wrong. */
    public static DataResult<MineralCulture> parse(JsonElement json) {
        return MineralCulture.CODEC.parse(JsonOps.INSTANCE, json);
    }

    /**
     * The cultures of {@code files} (file id to its JSON), by specimen; files that do not parse are logged and skipped.
     */
    public static Map<ResourceLocation, MineralCulture> parseAll(Map<ResourceLocation, JsonElement> files) {
        Map<ResourceLocation, MineralCulture> parsed = new HashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> file : new TreeMap<>(files).entrySet()) {
            DataResult<MineralCulture> result = parse(file.getValue());
            Optional<MineralCulture> culture = result.result();
            if (culture.isPresent()) {
                parsed.put(culture.get().specimen(), culture.get());
            } else {
                LOGGER.error("Skipping Farms mineral culture {}: {}", file.getKey(),
                        result.error().map(DataResult.Error::message).orElse("unreadable"));
            }
        }
        return Map.copyOf(parsed);
    }

    /** Replaces the loaded cultures with those of {@code files}; called when the datapacks load. */
    public static void load(Map<ResourceLocation, JsonElement> files) {
        bySpecimen = parseAll(files);
        GENERATION.incrementAndGet();
    }

    /** The culture of the mineral specimen {@code specimen} (its target id), or null when no datapack has one. */
    public static @Nullable MineralCulture get(ResourceLocation specimen) {
        return bySpecimen.get(specimen);
    }

    /** Goes up with every load. */
    public static int generation() {
        return GENERATION.get();
    }
}
