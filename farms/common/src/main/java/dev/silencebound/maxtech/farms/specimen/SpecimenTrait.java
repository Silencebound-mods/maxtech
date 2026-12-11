package dev.silencebound.maxtech.farms.specimen;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/**
 * A specimen's traits; a specimen carries at most {@link Specimen#MAX_TRAITS}. In every specimen block (Farms PRD 7.1):
 * Lucky rolls drops whose chance is under 10 % at {@code traits.luckyMultiplier} times; Frugal uses no nutrient in one
 * cycle of {@code traits.frugalEvery}; Hardy keeps running while the hub's tank cannot pay its nutrient, at
 * {@code traits.hardySpeedPercent} of its speed, on MU alone ({@code lab.LabRolls}).
 */
public enum SpecimenTrait implements StringRepresentable {
    LUCKY(1), FRUGAL(1 << 1), HARDY(1 << 2);

    public static final Codec<SpecimenTrait> CODEC = StringRepresentable.fromEnum(SpecimenTrait::values);

    private final int bit;

    SpecimenTrait(int bit) {
        this.bit = bit;
    }

    /** The trait's bit in the network form's mask; fixed per trait. */
    public int bit() {
        return bit;
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The lang key of the trait's name. */
    public String translationKey() {
        return "specimen.maxtech_farms.trait." + getSerializedName();
    }
}
