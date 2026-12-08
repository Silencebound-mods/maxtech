package dev.silencebound.maxtech.farms.vat;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.machine.MachineLabel;
import dev.silencebound.maxtech.lib.api.machine.PulseOverflow;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import java.util.Locale;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * A gel vat's settings on a cage item: the drop filter, the rate the player chose, how it shows in the world (hologram
 * and inside view), its redstone mode and its label. The block that drops when a vat's last block breaks carries them,
 * and a new vat formed by placing it takes them back; a block placed into a vat that already stands brings nothing.
 * Never the owner, who is whoever places the block. Immutable; any thread.
 *
 * @param filter
 *            the drop filter, of {@link GelVat#FILTER_SLOTS} and {@link GelVat#FILTER_TAGS}
 * @param rate
 *            the rate the player chose, which a pack's locked rate overrides
 * @param display
 *            the hologram and inside view settings
 * @param redstone
 *            the redstone mode
 * @param overflow
 *            what Pulse does with a pulse during a run
 * @param label
 *            the label, {@link MachineLabel#NONE} for none
 */
public record VatSettings(SlotFilter<ItemKey> filter, RateMode rate, MachineDisplay display, RedstoneMode redstone,
        PulseOverflow overflow, MachineLabel label) {
    private static final Codec<RateMode> RATE = Codec.STRING.xmap(VatSettings::parseRate, VatSettings::rateName);

    /** Saved form on the item. */
    public static final Codec<VatSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            SlotFilter.codec(ResourceTypes.ITEM, GelVat.FILTER_SLOTS, GelVat.FILTER_TAGS)
                    .optionalFieldOf("filter", GelVat.NO_FILTER).forGetter(VatSettings::filter),
            RATE.optionalFieldOf("rate", RateMode.NORMAL).forGetter(VatSettings::rate),
            MachineDisplay.CODEC.optionalFieldOf("display", MachineDisplay.DEFAULT).forGetter(VatSettings::display),
            Codec.STRING.xmap(RedstoneMode::byName, RedstoneMode::serializedName)
                    .optionalFieldOf("redstone", RedstoneMode.IGNORE).forGetter(VatSettings::redstone),
            Codec.STRING.xmap(PulseOverflow::byName, PulseOverflow::serializedName)
                    .optionalFieldOf("overflow", PulseOverflow.DROP).forGetter(VatSettings::overflow),
            MachineLabel.CODEC.optionalFieldOf("label", MachineLabel.NONE).forGetter(VatSettings::label))
            .apply(instance, VatSettings::new));

    /** Network form. */
    public static final StreamCodec<RegistryFriendlyByteBuf, VatSettings> STREAM_CODEC = StreamCodec.composite(
            SlotFilter.streamCodec(ResourceTypes.ITEM, GelVat.FILTER_SLOTS, GelVat.FILTER_TAGS), VatSettings::filter,
            ByteBufCodecs.STRING_UTF8.map(VatSettings::parseRate, VatSettings::rateName), VatSettings::rate,
            MachineDisplay.STREAM_CODEC, VatSettings::display,
            ByteBufCodecs.STRING_UTF8.map(RedstoneMode::byName, RedstoneMode::serializedName), VatSettings::redstone,
            ByteBufCodecs.STRING_UTF8.map(PulseOverflow::byName, PulseOverflow::serializedName), VatSettings::overflow,
            MachineLabel.STREAM_CODEC, VatSettings::label, VatSettings::new);

    /** A filter and rate with a new vat's other settings. */
    public VatSettings(SlotFilter<ItemKey> filter, RateMode rate) {
        this(filter, rate, MachineDisplay.DEFAULT, RedstoneMode.IGNORE, PulseOverflow.DROP, MachineLabel.NONE);
    }

    /** Whether these are a new vat's settings, which an item need not carry. */
    public boolean isDefault() {
        return filter.equals(GelVat.NO_FILTER) && rate == RateMode.NORMAL && display.isDefault()
                && redstone == RedstoneMode.IGNORE && overflow == PulseOverflow.DROP && label.isEmpty();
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
