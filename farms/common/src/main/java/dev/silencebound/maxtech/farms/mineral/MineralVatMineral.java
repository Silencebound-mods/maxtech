package dev.silencebound.maxtech.farms.mineral;

import dev.silencebound.maxtech.farms.material.BedContent;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;
import net.minecraft.resources.ResourceLocation;

/** The "Mineral: Cinderite" line of the mineral vat's screen (FM4 mockup 5A): which bed's specimen the vat holds. */
public enum MineralVatMineral implements MenuStatus {
    NONE("none", Tone.OFF), PHOSPHORITE("phosphorite", Tone.OK), CINDERITE("cinderite", Tone.OK), VOID_SALT("void_salt",
            Tone.OK), CRYSTAL_SEED("crystal_seed", Tone.OK), OTHER("other", Tone.WARN);

    private final String key;
    private final Tone tone;

    MineralVatMineral(String name, Tone tone) {
        this.key = "gui.maxtech_farms.mineral_vat.mineral." + name;
        this.tone = tone;
    }

    /** The line for {@code vat}'s specimen. Server thread. */
    public static MineralVatMineral of(MineralVatBlockEntity vat) {
        ResourceLocation id = vat.mineral().orElse(null);
        if (id == null) {
            return NONE;
        }
        if (id.equals(MineralCultures.CRYSTAL_SEED)) {
            return CRYSTAL_SEED;
        }
        for (MineralBed bed : MineralBed.values()) {
            if (BedContent.specimen(bed).id().equals(id)) {
                return switch (bed) {
                    case PHOSPHORITE -> PHOSPHORITE;
                    case CINDERITE -> CINDERITE;
                    case VOID_SALT -> VOID_SALT;
                };
            }
        }
        return OTHER;
    }

    @Override
    public String translationKey() {
        return key;
    }

    @Override
    public Tone tone() {
        return tone;
    }
}
