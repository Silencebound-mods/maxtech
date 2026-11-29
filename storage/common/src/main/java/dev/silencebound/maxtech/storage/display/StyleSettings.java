package dev.silencebound.maxtech.storage.display;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

/**
 * What the styled faces ({@link DisplayMode#styled()}) compare the value with: a target amount and the thresholds of
 * the status light. Out-of-range numbers are clamped, never refused.
 *
 * @param target
 *            the amount that counts as full for progress, gauge, ring and light; 0 uses the source's maximum, or the
 *            window's peak when it has none
 * @param warn
 *            percent of the target where the light turns amber
 * @param bad
 *            percent of the target where the light turns red
 * @param lowBad
 *            whether a low value is the bad one (power, stock): amber at or below {@code warn}, red at or below
 *            {@code bad}; otherwise amber at or above {@code warn}, red at or above {@code bad} (storage filling up)
 * @param pinIcon
 *            a tag count's icon: false cycles through the tag's items the network holds, true shows the counted item
 *            (the settings' item slot) only
 */
public record StyleSettings(long target, int warn, int bad, boolean lowBad, boolean pinIcon) {
    /** Largest target a screen keeps. */
    public static final long MAX_TARGET = 1_000_000_000_000_000L;
    public static final StyleSettings DEFAULT = new StyleSettings(0, 75, 90, false, false);
    /** The light thresholds the settings GUI cycles through (the target is ignored). */
    private static final StyleSettings[] LIGHTS = {DEFAULT, new StyleSettings(0, 90, 98, false),
            new StyleSettings(0, 25, 10, true), new StyleSettings(0, 50, 25, true)};

    public static final Codec<StyleSettings> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(Codec.LONG.optionalFieldOf("target", 0L).forGetter(StyleSettings::target),
                    Codec.INT.optionalFieldOf("warn", DEFAULT.warn()).forGetter(StyleSettings::warn),
                    Codec.INT.optionalFieldOf("bad", DEFAULT.bad()).forGetter(StyleSettings::bad),
                    Codec.BOOL.optionalFieldOf("low_bad", false).forGetter(StyleSettings::lowBad),
                    Codec.BOOL.optionalFieldOf("pin_icon", false).forGetter(StyleSettings::pinIcon))
            .apply(instance, StyleSettings::new));
    public static final StreamCodec<ByteBuf, StyleSettings> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG,
            StyleSettings::target, ByteBufCodecs.VAR_INT, StyleSettings::warn, ByteBufCodecs.VAR_INT,
            StyleSettings::bad, ByteBufCodecs.BOOL, StyleSettings::lowBad, ByteBufCodecs.BOOL, StyleSettings::pinIcon,
            StyleSettings::new);

    /** Settings that cycle a tag count's icon. */
    public StyleSettings(long target, int warn, int bad, boolean lowBad) {
        this(target, warn, bad, lowBad, false);
    }

    public StyleSettings {
        target = Mth.clamp(target, 0, MAX_TARGET);
        warn = Mth.clamp(warn, 0, 100);
        bad = Mth.clamp(bad, 0, 100);
    }

    public StyleSettings withTarget(long target) {
        return new StyleSettings(target, warn, bad, lowBad, pinIcon);
    }

    public StyleSettings withPinIcon(boolean pinIcon) {
        return new StyleSettings(target, warn, bad, lowBad, pinIcon);
    }

    /** The next offered pair of thresholds, wrapping; the target stays. */
    public StyleSettings nextLight() {
        int next = 0;
        for (int i = 0; i < LIGHTS.length; i++) {
            if (LIGHTS[i].warn == warn && LIGHTS[i].bad == bad && LIGHTS[i].lowBad == lowBad) {
                next = (i + 1) % LIGHTS.length;
                break;
            }
        }
        return new StyleSettings(target, LIGHTS[next].warn, LIGHTS[next].bad, LIGHTS[next].lowBad, pinIcon);
    }

    /** The thresholds in 15 bits, for a menu data slot (which syncs as a short). */
    public int packLight() {
        return warn | bad << 7 | (lowBad ? 1 << 14 : 0);
    }
}
