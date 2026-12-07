package dev.silencebound.maxtech.farms.mineral;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import java.util.List;
import java.util.Locale;
import net.minecraft.resources.ResourceLocation;

/**
 * What a mineral vat makes of one mineral specimen, read from
 * {@code data/<namespace>/maxtech_farms/mineral_cultures/<name>.json}:
 * {@code {"specimen": "maxtech_farms:ember_fungus", "medium": "enriched", "outputs": [...]}}. {@code specimen} is the
 * mineral specimen's target (the living specimen block it was sampled from); {@code medium} the lowest medium tier the
 * culture grows in (FM4 open choice 7: Overworld basic, Nether enriched, End advanced); {@code outputs} what one
 * successful roll gives ({@link MineralOutput}). A crystal table names {@code maxtech_farms:crystal_seed} as its
 * specimen and the one tier it grows in ({@link MineralCultures#crystal}). Immutable apart from the outputs' caches;
 * any thread for reading.
 *
 * @param specimen
 *            the mineral specimen's target id
 * @param medium
 *            the lowest medium tier the culture grows in
 * @param outputs
 *            what a successful roll gives, at least one
 */
public record MineralCulture(ResourceLocation specimen, MediumTier medium, List<MineralOutput> outputs) {
    private static final Codec<MediumTier> TIER = Codec.STRING.comapFlatMap(MineralCulture::parseTier,
            tier -> tier.name().toLowerCase(Locale.ROOT));

    public static final Codec<MineralCulture> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(ResourceLocation.CODEC.fieldOf("specimen").forGetter(MineralCulture::specimen),
                    TIER.fieldOf("medium").forGetter(MineralCulture::medium),
                    MineralOutput.CODEC.listOf(1, 16).fieldOf("outputs").forGetter(MineralCulture::outputs))
            .apply(instance, MineralCulture::new));

    public MineralCulture {
        outputs = List.copyOf(outputs);
    }

    private static DataResult<MediumTier> parseTier(String name) {
        for (MediumTier tier : MediumTier.values()) {
            if (tier.name().toLowerCase(Locale.ROOT).equals(name)) {
                return DataResult.success(tier);
            }
        }
        return DataResult.error(() -> "Unknown medium tier " + name + "; basic, enriched or advanced");
    }
}
