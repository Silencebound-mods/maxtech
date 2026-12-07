package dev.silencebound.maxtech.farms.mineral;

import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.farms.lab.DropSummary;
import dev.silencebound.maxtech.farms.lab.LabNetwork;
import dev.silencebound.maxtech.farms.lab.MobDrops;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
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
        for (Map.Entry<ResourceLocation, JsonElement> file : sorted(files).entrySet()) {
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

    private static Map<ResourceLocation, JsonElement> sorted(Map<ResourceLocation, JsonElement> files) {
        TreeMap<ResourceLocation, JsonElement> sorted = new TreeMap<>(
                Comparator.comparing(ResourceLocation::getNamespace).thenComparing(ResourceLocation::getPath));
        sorted.putAll(files);
        return sorted;
    }

    /**
     * Replaces the loaded cultures with those of {@code files}; called when the datapacks load. Wakes every live lab: a
     * vat whose culture was missing or not ready sleeps without a timer, and nothing else would tell it.
     */
    public static void load(Map<ResourceLocation, JsonElement> files) {
        bySpecimen = parseAll(files);
        GENERATION.incrementAndGet();
        LabNetwork.wakeAll();
    }

    /** The culture of the mineral specimen {@code specimen} (its target id), or null when no datapack has one. */
    public static @Nullable MineralCulture get(ResourceLocation specimen) {
        return bySpecimen.get(specimen);
    }

    /**
     * Every culture's outputs as the tooltip's drops, under the specimen's id: the items in the material mode in effect
     * (a turned-off item shows its stand-in), outputs that give nothing left out. Server thread.
     */
    public static List<MobDrops.Mob> summary() {
        List<MobDrops.Mob> out = new ArrayList<>(bySpecimen.size());
        for (MineralCulture culture : bySpecimen.values()) {
            List<DropSummary.Drop> drops = new ArrayList<>(culture.outputs().size());
            for (MineralOutput output : culture.outputs()) {
                Item item = output.resolve();
                if (item != null) {
                    drops.add(new DropSummary.Drop(BuiltInRegistries.ITEM.getKey(item).toString(), output.min(),
                            output.max(), output.chance() / (float) SuccessCurve.CERTAIN));
                }
            }
            if (!drops.isEmpty()) {
                out.add(new MobDrops.Mob(culture.specimen(), drops));
            }
        }
        return out;
    }

    /** Goes up with every load. */
    public static int generation() {
        return GENERATION.get();
    }
}
