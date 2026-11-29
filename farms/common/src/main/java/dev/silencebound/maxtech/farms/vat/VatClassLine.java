package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** The danger class line of the gel vat's screen ("Danger class: III"); grey without a specimen. */
public enum VatClassLine implements MenuStatus {
    NONE, I, II, III, IV, V;

    private static final VatClassLine[] BY_LEVEL = values();

    /** The line of {@code danger}, {@link #NONE} for null. */
    public static VatClassLine of(@Nullable DangerClass danger) {
        return danger == null ? NONE : BY_LEVEL[danger.level()];
    }

    @Override
    public String translationKey() {
        return "gui.maxtech_farms.gel_vat.class." + name().toLowerCase(Locale.ROOT);
    }

    @Override
    public Tone tone() {
        return this == NONE ? Tone.OFF : Tone.OK;
    }
}
