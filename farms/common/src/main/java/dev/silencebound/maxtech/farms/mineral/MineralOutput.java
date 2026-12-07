package dev.silencebound.maxtech.farms.mineral;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import dev.silencebound.maxtech.farms.material.MaterialMode;
import dev.silencebound.maxtech.farms.material.MaterialSwitch;
import dev.silencebound.maxtech.farms.material.StandIn;
import dev.silencebound.maxtech.farms.material.StandIns;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/**
 * One output of a mineral culture ({@link MineralCulture}): {@code min} to {@code max} of {@code item} at
 * {@code chance} per successful roll. In {@code vanilla} mode an item the material switch turns off gives the stand-in
 * of its material instead ({@code stand_in_for}, a tag of {@link StandIns}): the stand-in's item, or the first item of
 * its tag; without a stand-in the output gives nothing. {@code research} names a Farms unlock id the vat owner's team
 * needs before the output is rolled at all (void salt's vitrium: {@code maxtech_farms:mineral_vitrium}, the Minerals
 * tab's Output III); an id Farms has no gate for gates nothing. The item the output gives is worked out once per
 * stand-in load and mode, so a roll asks two comparisons. Read on the server thread.
 */
public final class MineralOutput {
    /** Most of one item a single roll can give. */
    public static final int MAX_COUNT = 64;

    public static final Codec<MineralOutput> CODEC = RecordCodecBuilder
            .<MineralOutput>create(instance -> instance
                    .group(ResourceLocation.CODEC.fieldOf("item").forGetter(MineralOutput::item),
                            Codec.intRange(1, MAX_COUNT).optionalFieldOf("min", 1).forGetter(MineralOutput::min),
                            Codec.intRange(1, MAX_COUNT).optionalFieldOf("max", 1).forGetter(MineralOutput::max),
                            Codec.floatRange(0.0F, 1.0F).optionalFieldOf("chance", 1.0F)
                                    .forGetter(output -> output.chance / (float) SuccessCurve.CERTAIN),
                            TagKey.codec(Registries.ITEM).optionalFieldOf("stand_in_for")
                                    .forGetter(output -> Optional.ofNullable(output.standInFor)),
                            ResourceLocation.CODEC.optionalFieldOf("research").forGetter(MineralOutput::research))
                    .apply(instance, (item, min, max, chance, standInFor, research) -> new MineralOutput(item, min, max,
                            Math.round(chance * SuccessCurve.CERTAIN), standInFor.orElse(null), research.orElse(null))))
            .validate(output -> output.max < output.min
                    ? DataResult.error(() -> "max " + output.max + " is below min " + output.min)
                    : DataResult.success(output));

    private final ResourceLocation item;
    private final int min;
    private final int max;
    /** The chance per roll in {@link SuccessCurve#CERTAIN} parts. */
    private final int chance;
    private final @Nullable TagKey<Item> standInFor;
    private final @Nullable ResourceLocation research;
    /** What {@link #resolve} last gave, for {@link #resolvedGeneration} and {@link #resolvedMode}; null for nothing. */
    private @Nullable Item resolved;
    private int resolvedGeneration = -1;
    private @Nullable MaterialMode resolvedMode;

    /**
     * {@code min} to {@code max} of {@code item} at {@code chance} in {@link SuccessCurve#CERTAIN} parts per roll,
     * replaced in {@code vanilla} mode by the stand-in of {@code standInFor} (null for none).
     */
    public MineralOutput(ResourceLocation item, int min, int max, int chance, @Nullable TagKey<Item> standInFor) {
        this(item, min, max, chance, standInFor, null);
    }

    /**
     * As {@link #MineralOutput(ResourceLocation, int, int, int, TagKey)}, rolled only with the unlock {@code research}.
     */
    public MineralOutput(ResourceLocation item, int min, int max, int chance, @Nullable TagKey<Item> standInFor,
            @Nullable ResourceLocation research) {
        this.item = item;
        this.research = research;
        this.min = min;
        this.max = max;
        this.chance = Math.clamp(chance, 0, SuccessCurve.CERTAIN);
        this.standInFor = standInFor;
    }

    /** The item's id. */
    public ResourceLocation item() {
        return item;
    }

    /** Fewest items a roll that hits gives. */
    public int min() {
        return min;
    }

    /** Most items a roll that hits gives. */
    public int max() {
        return max;
    }

    /** The chance a roll gives anything, in {@link SuccessCurve#CERTAIN} parts. */
    public int chance() {
        return chance;
    }

    /** The material tag whose stand-in replaces a turned-off item in {@code vanilla} mode, if any. */
    public Optional<TagKey<Item>> standInFor() {
        return Optional.ofNullable(standInFor);
    }

    /** The unlock id the owner's team needs before this output is rolled, if any. */
    public Optional<ResourceLocation> research() {
        return Optional.ofNullable(research);
    }

    /**
     * The item a roll gives in the material mode in effect: the item, or its stand-in when the mode turns it off; null
     * for nothing (an unknown item, or a turned-off one without a stand-in). Worked out again after a stand-in load or
     * a mode change only.
     */
    public @Nullable Item resolve() {
        MaterialMode mode = MaterialSwitch.mode();
        int generation = StandIns.generation();
        if (generation != resolvedGeneration || mode != resolvedMode) {
            resolvedGeneration = generation;
            resolvedMode = mode;
            resolved = resolve(mode);
        }
        return resolved;
    }

    private @Nullable Item resolve(MaterialMode mode) {
        Item own = BuiltInRegistries.ITEM.getOptional(item).orElse(null);
        if (own == null) {
            return null;
        }
        if (!MaterialSwitch.turnedOff(own, mode)) {
            return own;
        }
        TagKey<Item> material = standInFor;
        StandIn standIn = material == null ? null : StandIns.get(material).orElse(null);
        if (standIn == null) {
            return null;
        }
        if (!standIn.tag()) {
            return BuiltInRegistries.ITEM.getOptional(standIn.standIn()).orElse(null);
        }
        for (Holder<Item> member : BuiltInRegistries.ITEM
                .getTagOrEmpty(TagKey.create(Registries.ITEM, standIn.standIn()))) {
            return member.value();
        }
        return null;
    }
}
