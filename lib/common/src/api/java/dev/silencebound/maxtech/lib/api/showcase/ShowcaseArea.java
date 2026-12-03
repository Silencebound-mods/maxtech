package dev.silencebound.maxtech.lib.api.showcase;

import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * A group of stations of one mod, such as Storage's crafting stations: the menu lists stations under their area, and
 * the hall gives each area its own rows of pads in the area's floor colour, with a header sign at the start of each
 * row. The id's namespace is the mod; areas list in registration order. Immutable; any thread.
 *
 * @param id
 *            the area's id, namespaced by its mod ({@code maxtech_storage:crafting})
 * @param title
 *            the area's name in the menu and on the row header sign, usually a translatable component
 * @param color
 *            the floor colour of the area's pads
 */
@ApiStatus.Experimental
public record ShowcaseArea(ResourceLocation id, Component title, FloorColor color) {
    /** Checks that no part is null. */
    public ShowcaseArea {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(color, "color");
    }

    /** The mod the area belongs to: its id's namespace. */
    public String mod() {
        return id.getNamespace();
    }
}
