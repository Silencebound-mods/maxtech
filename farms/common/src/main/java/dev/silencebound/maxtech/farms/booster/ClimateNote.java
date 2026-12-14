package dev.silencebound.maxtech.farms.booster;

import dev.silencebound.maxtech.lib.api.menu.MenuStatus;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.tags.TagKey;
import org.jspecify.annotations.Nullable;

/**
 * The climate line of a specimen block's screen: "Climate: Desert" for the card in its climate slot, nothing without
 * one. A status line takes a fixed text per state, so there is a constant per tag in {@link ClimateCardItem#BANDS} and
 * {@link #OTHER} for a tag of a mod. The rack and stall tab shows the same line with the tag's own name instead.
 */
public enum ClimateNote implements MenuStatus {
    NONE(""), OTHER("other"), PLAINS("plains"), DESERT("desert"), NETHER("nether"), OCEAN("ocean"), DEEP_OCEAN(
            "deep_ocean"), RIVER("river"), BEACH("beach"), FOREST("forest"), BIRCH_FOREST(
                    "birch_forest"), FLOWER_FOREST("flower_forest"), TAIGA("taiga"), JUNGLE("jungle"), SAVANNA(
                            "savanna"), BADLANDS("badlands"), SWAMP("swamp"), MUSHROOM("mushroom"), SNOWY(
                                    "snowy"), SNOWY_PLAINS("snowy_plains"), ICY("icy"), MOUNTAIN("mountain"), CAVE(
                                            "cave"), LUSH("lush"), NETHER_FOREST("nether_forest"), END(
                                                    "end"), OUTER_END_ISLAND("outer_end_island"), HOT(
                                                            "hot"), COLD("cold"), WET("wet"), DRY("dry");

    /** Lang key prefix of the lines; each constant adds its name. */
    public static final String KEY = BoosterNote.KEY + "climate.";
    /** Lang key of the tab's line; args: the tag's name. */
    public static final String LINE_KEY = BoosterNote.KEY + "climate";

    private static final Map<String, ClimateNote> BY_TAG = new HashMap<>();

    static {
        for (ClimateNote note : values()) {
            if (note != NONE && note != OTHER) {
                BY_TAG.put("c:is_" + note.name, note);
            }
        }
    }

    private final String name;

    ClimateNote(String name) {
        this.name = name;
    }

    /** The line for the card recording {@code tag}, {@link #NONE} for no card. */
    public static ClimateNote of(@Nullable TagKey<Biome> tag) {
        if (tag == null) {
            return NONE;
        }
        return BY_TAG.getOrDefault(tag.location().toString(), OTHER);
    }

    /** The tag's id this constant stands for, empty for {@link #NONE} and {@link #OTHER}. */
    public String tag() {
        return this == NONE || this == OTHER ? "" : "c:is_" + name;
    }

    /** The English name shown after "Climate: ". */
    public String english() {
        return this == OTHER ? "custom" : ClimateCardItem.fallbackName(name);
    }

    @Override
    public String translationKey() {
        return name.isEmpty() ? "" : KEY + name;
    }

    @Override
    public Tone tone() {
        return this == NONE ? Tone.OFF : Tone.OK;
    }
}
