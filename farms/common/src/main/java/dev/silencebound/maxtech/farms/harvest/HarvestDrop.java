package dev.silencebound.maxtech.farms.harvest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.farms.lab.SuccessCurve;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * One drop of a harvest table ({@link HarvestTable}): {@code min} to {@code max} of {@code item} at {@code chance} per
 * cycle, as a mineral culture's outputs. Immutable; any thread.
 *
 * @param item
 *            the item's id; an id no item has gives nothing
 * @param min
 *            the least count of a hit, 1 to {@link #MAX_COUNT}
 * @param max
 *            the greatest count of a hit, at least {@code min}
 * @param chance
 *            the chance per cycle in {@link SuccessCurve#CERTAIN} parts
 */
public record HarvestDrop(ResourceLocation item, int min, int max, int chance) {
    /** Most of one item a single cycle can give, enough for a large tree's logs. */
    public static final int MAX_COUNT = 1024;

    public static final Codec<HarvestDrop> CODEC = RecordCodecBuilder
            .<HarvestDrop>create(instance -> instance
                    .group(ResourceLocation.CODEC.fieldOf("item").forGetter(HarvestDrop::item),
                            Codec.intRange(1, MAX_COUNT).optionalFieldOf("min", 1).forGetter(HarvestDrop::min),
                            Codec.intRange(1, MAX_COUNT).optionalFieldOf("max", 1).forGetter(HarvestDrop::max),
                            Codec.floatRange(0.0F, 1.0F).optionalFieldOf("chance", 1.0F)
                                    .forGetter(drop -> drop.chance / (float) SuccessCurve.CERTAIN))
                    .apply(instance,
                            (item, min, max, chance) -> new HarvestDrop(item, min, max,
                                    Math.round(chance * SuccessCurve.CERTAIN))))
            .validate(drop -> drop.max < drop.min
                    ? DataResult.error(() -> "max " + drop.max + " is below min " + drop.min)
                    : DataResult.success(drop));

    public HarvestDrop {
        chance = Math.clamp(chance, 0, SuccessCurve.CERTAIN);
    }

    /** The item, or null when no item has the id. */
    public @Nullable Item resolve() {
        Item resolved = BuiltInRegistries.ITEM.get(item);
        return resolved.equals(Items.AIR) ? null : resolved;
    }
}
