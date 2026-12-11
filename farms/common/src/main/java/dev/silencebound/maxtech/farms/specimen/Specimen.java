package dev.silencebound.maxtech.farms.specimen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.shim.misc.StreamCodecs;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import org.jspecify.annotations.Nullable;

/**
 * The data of a specimen item ({@code maxtech_farms:specimen} component): what it was sampled from, its stability, its
 * values and its traits. Two specimens stack when all of these match (record equality). Immutable; any thread.
 *
 * @param kind
 *            what the specimen was sampled from
 * @param target
 *            the sampled thing's id; for {@link SpecimenKind#MOB} the entity type's id
 * @param stability
 *            the value behind the vat cycle success chance, {@link #MIN_VALUE} to {@link #MAX_STABILITY}
 * @param growth
 *            Growth, {@link #MIN_VALUE} to {@link #MAX_VALUE}
 * @param gain
 *            Gain, {@link #MIN_VALUE} to {@link #MAX_VALUE}
 * @param strength
 *            Strength, {@link #MIN_VALUE} to {@link #MAX_VALUE}
 * @param traits
 *            at most {@link #MAX_TRAITS} traits; kept as an unmodifiable copy
 * @param width
 *            the hitbox width of the sampled mob in blocks, as the sampler saw it (a small slime's is smaller); 0 when
 *            not recorded, and the type's default size applies
 * @param height
 *            the hitbox height of the sampled mob in blocks, as {@code width}
 * @param colour
 *            the sampled animal's colour (a sheep's wool, owner 2026-12-10), or null when it has none or was sampled
 *            before colours were recorded; a stall's sheep without one is white
 */
public record Specimen(SpecimenKind kind, ResourceLocation target, int stability, int growth, int gain, int strength,
        Set<SpecimenTrait> traits, float width, float height, @Nullable DyeColor colour) {
    public static final int MIN_VALUE = 1;
    public static final int MAX_VALUE = 10;
    public static final int MAX_STABILITY = 10;
    public static final int MAX_TRAITS = 2;

    private static final Codec<Integer> VALUE = Codec.intRange(MIN_VALUE, MAX_VALUE);
    private static final Codec<Float> SIZE = Codec.floatRange(0, Float.MAX_VALUE);
    private static final Codec<Set<SpecimenTrait>> TRAITS = SpecimenTrait.CODEC.listOf()
            .comapFlatMap(Specimen::traitSet, Specimen::traitList);

    /** Saved form; stability, values and traits may be left out for a fresh sample's 1, 1, 1, 1 and none. */
    public static final Codec<Specimen> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(SpecimenKind.CODEC.fieldOf("kind").forGetter(Specimen::kind),
                    ResourceLocation.CODEC.fieldOf("target").forGetter(Specimen::target),
                    Codec.intRange(MIN_VALUE, MAX_STABILITY).optionalFieldOf("stability", MIN_VALUE)
                            .forGetter(Specimen::stability),
                    VALUE.optionalFieldOf("growth", MIN_VALUE).forGetter(Specimen::growth),
                    VALUE.optionalFieldOf("gain", MIN_VALUE).forGetter(Specimen::gain),
                    VALUE.optionalFieldOf("strength", MIN_VALUE).forGetter(Specimen::strength),
                    TRAITS.optionalFieldOf("traits", Set.of()).forGetter(Specimen::traits),
                    SIZE.optionalFieldOf("width", 0F).forGetter(Specimen::width),
                    SIZE.optionalFieldOf("height", 0F).forGetter(Specimen::height),
                    DyeColor.CODEC.optionalFieldOf("colour")
                            .forGetter(specimen -> Optional.ofNullable(specimen.colour())))
            .apply(instance,
                    (kind, target, stability, growth, gain, strength, traits, width, height, colour) -> new Specimen(
                            kind, target, stability, growth, gain, strength, traits, width, height,
                            colour.orElse(null))));

    /** Network form; traits travel as a mask of their bits. */
    public static final StreamCodec<ByteBuf, Specimen> STREAM_CODEC = StreamCodecs.composite(SpecimenKind.STREAM_CODEC,
            Specimen::kind, ResourceLocation.STREAM_CODEC, Specimen::target, ByteBufCodecs.VAR_INT, Specimen::stability,
            ByteBufCodecs.VAR_INT, Specimen::growth, ByteBufCodecs.VAR_INT, Specimen::gain, ByteBufCodecs.VAR_INT,
            Specimen::strength, ByteBufCodecs.VAR_INT.map(Specimen::fromMask, Specimen::toMask), Specimen::traits,
            ByteBufCodecs.FLOAT, Specimen::width, ByteBufCodecs.FLOAT, Specimen::height, ByteBufCodecs.VAR_INT,
            Specimen::colourId,
            (kind, target, stability, growth, gain, strength, traits, width, height, colour) -> new Specimen(kind,
                    target, stability, growth, gain, strength, traits, width, height,
                    colour < 0 ? null : DyeColor.byId(colour)));

    /** Checks the bounds; throws {@link IllegalArgumentException} for a value out of range or too many traits. */
    public Specimen {
        checkRange("stability", stability, MAX_STABILITY);
        checkRange("growth", growth, MAX_VALUE);
        checkRange("gain", gain, MAX_VALUE);
        checkRange("strength", strength, MAX_VALUE);
        if (traits.size() > MAX_TRAITS) {
            throw new IllegalArgumentException("A specimen has at most " + MAX_TRAITS + " traits, got " + traits);
        }
        traits = traits.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(traits));
        if (!(width >= 0) || !(height >= 0) || Float.isInfinite(width) || Float.isInfinite(height)) {
            throw new IllegalArgumentException("A specimen's size is 0 or more, got " + width + " x " + height);
        }
    }

    /** A specimen without a recorded colour. */
    public Specimen(SpecimenKind kind, ResourceLocation target, int stability, int growth, int gain, int strength,
            Set<SpecimenTrait> traits, float width, float height) {
        this(kind, target, stability, growth, gain, strength, traits, width, height, null);
    }

    /** A specimen without a recorded size, which takes its type's default size. */
    public Specimen(SpecimenKind kind, ResourceLocation target, int stability, int growth, int gain, int strength,
            Set<SpecimenTrait> traits) {
        this(kind, target, stability, growth, gain, strength, traits, 0F, 0F);
    }

    /** The colour's id for the network, -1 for none. */
    private int colourId() {
        DyeColor value = colour;
        return value == null ? -1 : value.getId();
    }

    /** This specimen with the sampled animal's colour {@code value} (null for none). */
    public Specimen withColour(@Nullable DyeColor value) {
        return new Specimen(kind, target, stability, growth, gain, strength, traits, width, height, value);
    }

    /** The traits as a mask of their {@link SpecimenTrait#bit()}s. */
    public int traitMask() {
        return toMask(traits);
    }

    /** Whether the sampler recorded the mob's size. */
    public boolean hasSize() {
        return width > 0 && height > 0;
    }

    /** This specimen with the sampled mob's hitbox {@code width} x {@code height}. */
    public Specimen withSize(float width, float height) {
        return new Specimen(kind, target, stability, growth, gain, strength, traits, width, height, colour);
    }

    /** A fresh sample of {@code target}: stability 1, every value 1, no traits. */
    public static Specimen fresh(SpecimenKind kind, ResourceLocation target) {
        return new Specimen(kind, target, MIN_VALUE, MIN_VALUE, MIN_VALUE, MIN_VALUE, Set.of());
    }

    private static void checkRange(String name, int value, int max) {
        if (value < MIN_VALUE || value > max) {
            throw new IllegalArgumentException(name + " must be " + MIN_VALUE + " to " + max + ", got " + value);
        }
    }

    private static DataResult<Set<SpecimenTrait>> traitSet(List<SpecimenTrait> list) {
        if (list.isEmpty()) {
            return DataResult.success(Set.of());
        }
        EnumSet<SpecimenTrait> set = EnumSet.copyOf(list);
        return set.size() > MAX_TRAITS
                ? DataResult.error(() -> "A specimen has at most " + MAX_TRAITS + " traits: " + list)
                : DataResult.success(set);
    }

    private static List<SpecimenTrait> traitList(Set<SpecimenTrait> set) {
        // EnumSet order, so the saved list does not depend on how the set was built.
        return new ArrayList<>(set.isEmpty() ? EnumSet.noneOf(SpecimenTrait.class) : EnumSet.copyOf(set));
    }

    private static Set<SpecimenTrait> fromMask(int mask) {
        EnumSet<SpecimenTrait> set = EnumSet.noneOf(SpecimenTrait.class);
        for (SpecimenTrait trait : SpecimenTrait.values()) {
            if ((mask & trait.bit()) != 0) {
                set.add(trait);
            }
        }
        return set;
    }

    private static int toMask(Set<SpecimenTrait> set) {
        int mask = 0;
        for (SpecimenTrait trait : set) {
            mask |= trait.bit();
        }
        return mask;
    }
}
