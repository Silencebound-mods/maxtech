package dev.silencebound.maxtech.storage.tool.goggles;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import net.minecraft.util.StringRepresentable;

/**
 * What the network goggles draw around the wearer: the route segments coloured by channel load and the zone marks
 * ({@link #ROUTES}), or a box on every device coloured by its role ({@link #DEVICES}). Saved on the goggles by name.
 */
public enum GogglesMode implements StringRepresentable {
    ROUTES("routes"), DEVICES("devices");

    public static final Codec<GogglesMode> CODEC = StringRepresentable.fromEnum(GogglesMode::values);

    private final String name;

    GogglesMode(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    /** The mode after this one, wrapping round. */
    public GogglesMode next() {
        return this == ROUTES ? DEVICES : ROUTES;
    }

    /** The lang key of the mode's name. */
    public String key() {
        return "info." + MaxtechStorage.MOD_ID + ".goggles.mode." + name;
    }
}
