package dev.silencebound.maxtech.farms.vat;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import java.util.Locale;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * A gel vat's settings on a cage item: the drop filter and the rate the player chose. The block that drops when a vat's
 * last block breaks carries them, and a new vat formed by placing it takes them back; a block placed into a vat that
 * already stands brings nothing. Never the owner, who is whoever places the block. Immutable; any thread.
 *
 * @param filter
 *            the drop filter, of {@link GelVat#FILTER_SLOTS} and {@link GelVat#FILTER_TAGS}
 * @param rate
 *            the rate the player chose, which a pack's locked rate overrides
 */
public record VatSettings(SlotFilter<ItemKey> filter, RateMode rate) {
    private static final Codec<RateMode> RATE = Codec.STRING.xmap(VatSettings::parseRate, VatSettings::rateName);

    /** Saved form on the item. */
    public static final Codec<VatSettings> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(SlotFilter.codec(ResourceTypes.ITEM, GelVat.FILTER_SLOTS, GelVat.FILTER_TAGS)
                    .optionalFieldOf("filter", GelVat.NO_FILTER).forGetter(VatSettings::filter),
                    RATE.optionalFieldOf("rate", RateMode.NORMAL).forGetter(VatSettings::rate))
            .apply(instance, VatSettings::new));

    /** Network form. */
    public static final StreamCodec<RegistryFriendlyByteBuf, VatSettings> STREAM_CODEC = StreamCodec.composite(
            SlotFilter.streamCodec(ResourceTypes.ITEM, GelVat.FILTER_SLOTS, GelVat.FILTER_TAGS), VatSettings::filter,
            ByteBufCodecs.STRING_UTF8.map(VatSettings::parseRate, VatSettings::rateName), VatSettings::rate,
            VatSettings::new);

    /** Whether these are a new vat's settings, which an item need not carry. */
    public boolean isDefault() {
        return filter.equals(GelVat.NO_FILTER) && rate == RateMode.NORMAL;
    }

    private static RateMode parseRate(String name) {
        for (RateMode mode : RateMode.values()) {
            if (mode.name().toLowerCase(Locale.ROOT).equals(name)) {
                return mode;
            }
        }
        return RateMode.NORMAL;
    }

    private static String rateName(RateMode mode) {
        return mode.name().toLowerCase(Locale.ROOT);
    }
}
