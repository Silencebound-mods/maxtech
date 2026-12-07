package dev.silencebound.maxtech.farms.material;

import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import java.util.HashMap;
import java.util.Map;
import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import org.slf4j.Logger;

/**
 * The vanilla stand-ins of the loaded datapacks ({@link StandIn}), by the tag they replace. A recipe input that asks
 * for a Farms material by tag (the {@code maxtech_farms:material} ingredient) matches that tag in {@code full} and
 * {@code light} and the stand-in in {@code vanilla}; without a stand-in it keeps the tag. A pack changes a stand-in by
 * overriding its file; when two files replace the same tag, the one with the greater id wins. Replaced on every
 * datapack load; any thread.
 */
public final class StandIns {
    /** Where the files live under {@code data/<namespace>/}. */
    public static final String DIRECTORY = "maxtech_farms/stand_ins";

    private static final Logger LOGGER = LogUtils.getLogger();

    private static volatile Map<TagKey<Item>, StandIn> byTag = Map.of();
    /** Counts loads, so ingredients know when to resolve again. */
    private static final AtomicInteger GENERATION = new AtomicInteger();

    private StandIns() {
    }

    /** Parses one file; an error names what is wrong. */
    public static DataResult<StandIn> parse(JsonElement json) {
        return StandIn.CODEC.parse(JsonOps.INSTANCE, json);
    }

    /**
     * The stand-ins of {@code files} (file id to its JSON), by the tag they replace; files that do not parse are logged
     * and skipped.
     */
    public static Map<TagKey<Item>, StandIn> parseAll(Map<ResourceLocation, JsonElement> files) {
        Map<TagKey<Item>, StandIn> parsed = new HashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> file : new TreeMap<>(files).entrySet()) {
            DataResult<StandIn> result = parse(file.getValue());
            Optional<StandIn> standIn = result.result();
            if (standIn.isPresent()) {
                parsed.put(standIn.get().replaces(), standIn.get());
            } else {
                LOGGER.error("Skipping Farms stand-in {}: {}", file.getKey(),
                        result.error().map(DataResult.Error::message).orElse("unreadable"));
            }
        }
        return Map.copyOf(parsed);
    }

    /** Replaces the loaded stand-ins with those of {@code files}; called when the datapacks load. */
    public static void load(Map<ResourceLocation, JsonElement> files) {
        byTag = parseAll(files);
        GENERATION.incrementAndGet();
    }

    /** The stand-in for {@code material}, if a datapack has one. */
    public static Optional<StandIn> get(TagKey<Item> material) {
        return Optional.ofNullable(byTag.get(material));
    }

    /** Goes up with every load. */
    public static int generation() {
        return GENERATION.get();
    }

    /**
     * What a recipe asking for {@code material} takes in {@code mode}: the tag itself in {@code full}; the stand-in in
     * {@code vanilla}; either in {@code light}, which generates no ores, so recipes can be made before a mineral vat
     * makes the material. Just the tag when there is no stand-in or its item does not exist.
     */
    public static Ingredient ingredient(TagKey<Item> material, MaterialMode mode) {
        if (mode != MaterialMode.FULL) {
            Optional<StandIn> standIn = get(material);
            if (standIn.isPresent()) {
                Optional<Ingredient> ingredient = standIn.get().ingredient();
                if (ingredient.isPresent()) {
                    if (mode == MaterialMode.VANILLA) {
                        return ingredient.get();
                    }
                    return Ingredient.fromValues(Stream.concat(Stream.of(new Ingredient.TagValue(material)),
                            Arrays.stream(ingredient.get().getValues())));
                }
            }
        }
        return Ingredient.of(material);
    }
}
