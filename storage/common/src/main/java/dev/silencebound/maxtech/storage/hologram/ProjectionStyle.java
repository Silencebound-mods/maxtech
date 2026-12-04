package dev.silencebound.maxtech.storage.hologram;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import net.minecraft.util.StringRepresentable;

/**
 * How a projector shows its display content (owner 2026-12-03): a flat panel, a spinning render of the item it shows
 * with its value below, or 3D bar columns of its values. Saved by name.
 */
public enum ProjectionStyle implements StringRepresentable {
    PANEL("panel"), ITEM("item"), CHART("chart");

    public static final Codec<ProjectionStyle> CODEC = StringRepresentable.fromEnum(ProjectionStyle::values);
    private static final ProjectionStyle[] VALUES = values();

    private final String name;

    ProjectionStyle(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    /** The style after this one, the first after the last. */
    public ProjectionStyle next() {
        return VALUES[(id() + 1) % VALUES.length];
    }

    /** A fixed id for the menu's data slot. */
    public int id() {
        return switch (this) {
            case PANEL -> 0;
            case ITEM -> 1;
            case CHART -> 2;
        };
    }

    /** The style with {@code id}, the panel for an unknown one. */
    public static ProjectionStyle byId(int id) {
        for (ProjectionStyle style : VALUES) {
            if (style.id() == id) {
                return style;
            }
        }
        return PANEL;
    }

    public String translationKey() {
        return "gui." + MaxtechStorage.MOD_ID + ".hologram.style." + name;
    }
}
