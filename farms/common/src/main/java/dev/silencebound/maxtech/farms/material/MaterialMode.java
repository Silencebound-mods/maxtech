package dev.silencebound.maxtech.farms.material;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/**
 * The material switch ({@code materials.mode} in Farms' common config, PRD 11): how much of Farms' own materials a pack
 * uses.
 */
public enum MaterialMode implements StringRepresentable {
    /** World generation, Farms' own materials and every recipe; the default. */
    FULL,
    /** Farms' own materials from recipes, but no ores, mineral beds or crystals in the world. */
    LIGHT,
    /**
     * No world generation and none of Farms' minerals and alloys: recipes that make them do not load, and recipes that
     * stay take a vanilla stand-in for them ({@link StandIns}).
     */
    VANILLA;

    public static final Codec<MaterialMode> CODEC = StringRepresentable.fromEnum(MaterialMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
