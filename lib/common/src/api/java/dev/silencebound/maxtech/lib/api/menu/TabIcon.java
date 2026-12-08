package dev.silencebound.maxtech.lib.api.menu;

import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ItemLike;
import org.jetbrains.annotations.ApiStatus;

/**
 * What a declared side tab ({@link MenuTab}) shows, as data both sides can hold: a pixel glyph, a tinted GUI sprite or
 * an item. The screen draws it like {@code lib.api.client.gui.Icon}, which is client only. Immutable; any thread.
 */
@ApiStatus.Experimental
public sealed interface TabIcon {
    /**
     * A pixel glyph: one string per row, {@code '#'} draws a pixel in the tab's text colour, anything else leaves it
     * clear.
     */
    static TabIcon glyph(String... rows) {
        if (rows.length == 0) {
            throw new IllegalArgumentException("A glyph needs a row");
        }
        return new Glyph(List.of(rows));
    }

    /** A GUI atlas sprite {@code width} by {@code height}, drawn white and tinted like a glyph. */
    static TabIcon sprite(ResourceLocation sprite, int width, int height) {
        return new Sprite(Objects.requireNonNull(sprite, "sprite"), width, height);
    }

    /** An item drawn 16 x 16 as in a slot; {@code item} is read when the screen opens, so registry entries fit. */
    static TabIcon item(Supplier<? extends ItemLike> item) {
        return new Item(Objects.requireNonNull(item, "item"));
    }

    /**
     * A pixel glyph.
     *
     * @param rows
     *            one string per row, at least one
     */
    record Glyph(List<String> rows) implements TabIcon {
    }

    /**
     * A tinted sprite.
     *
     * @param sprite
     *            the GUI atlas sprite
     * @param width
     *            the drawn width
     * @param height
     *            the drawn height
     */
    record Sprite(ResourceLocation sprite, int width, int height) implements TabIcon {
    }

    /**
     * An item.
     *
     * @param item
     *            gives the item; read on the client thread when the screen opens
     */
    record Item(Supplier<? extends ItemLike> item) implements TabIcon {
    }
}
