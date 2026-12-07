package dev.silencebound.maxtech.farms.neoforge.material;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.farms.material.MaterialMode;
import dev.silencebound.maxtech.farms.material.MaterialSwitch;
import java.util.List;
import net.neoforged.neoforge.common.conditions.ICondition;

/**
 * The load condition {@code maxtech_farms:material_mode} ({@code {"type": "maxtech_farms:material_mode", "modes":
 * ["full", "light"]}}): true while the material switch ({@link MaterialSwitch#mode()}) is one of {@code modes}. Recipes
 * whose result {@code vanilla} turns off carry {@link #FARMS_MATERIALS}; the biome modifiers carry {@link #WORLDGEN}.
 * The switch is common config, so it is known when the datapacks load.
 */
public record MaterialModeCondition(List<MaterialMode> modes) implements ICondition {
    public static final MapCodec<MaterialModeCondition> CODEC = RecordCodecBuilder.mapCodec(instance -> instance
            .group(MaterialMode.CODEC.listOf().fieldOf("modes").forGetter(MaterialModeCondition::modes))
            .apply(instance, MaterialModeCondition::new));

    /** While Farms' own minerals and alloys are on: {@code full} and {@code light}. */
    public static final MaterialModeCondition FARMS_MATERIALS = new MaterialModeCondition(
            List.of(MaterialMode.FULL, MaterialMode.LIGHT));
    /** While Farms' ores and beds generate: {@code full}. */
    public static final MaterialModeCondition WORLDGEN = new MaterialModeCondition(List.of(MaterialMode.FULL));
    /** While Farms' ores and beds do not generate: {@code light} and {@code vanilla} (starter mineral specimens). */
    public static final MaterialModeCondition NO_WORLDGEN = new MaterialModeCondition(
            List.of(MaterialMode.LIGHT, MaterialMode.VANILLA));

    public MaterialModeCondition {
        modes = List.copyOf(modes);
    }

    /** Whether the condition holds in {@code mode}. */
    public boolean matches(MaterialMode mode) {
        return modes.contains(mode);
    }

    @Override
    public boolean test(IContext context) {
        return matches(MaterialSwitch.mode());
    }

    @Override
    public MapCodec<? extends ICondition> codec() {
        return CODEC;
    }
}
