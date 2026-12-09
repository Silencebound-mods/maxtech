package dev.silencebound.maxtech.farms.harvest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * A datapack harvest table, read from {@code data/<namespace>/maxtech_farms/harvest/<name>.json}:
 * {@code {"plant": "minecraft:sugar_cane", "drops": [{"item": "minecraft:sugar_cane", "min": 2, "max": 2}]}}.
 * {@code plant} is the crop or sapling block a specimen was sampled from; {@code drops} what one cycle of its plot
 * gives ({@link HarvestDrop}: {@code min}/{@code max} default 1, {@code chance} 0 to 1, default 1). One format for
 * crops and trees: for a sapling the drops are one whole tree. A table wins over the plant's own loot and over a grown
 * tree. Immutable; any thread.
 *
 * @param plant
 *            the block id of the crop or sapling
 * @param drops
 *            what one cycle gives, at least one
 */
public record HarvestTable(ResourceLocation plant, List<HarvestDrop> drops) {
    public static final Codec<HarvestTable> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(ResourceLocation.CODEC.fieldOf("plant").forGetter(HarvestTable::plant),
                    HarvestDrop.CODEC.listOf(1, 32).fieldOf("drops").forGetter(HarvestTable::drops))
            .apply(instance, HarvestTable::new));

    public HarvestTable {
        drops = List.copyOf(drops);
    }
}
