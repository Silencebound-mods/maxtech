package dev.silencebound.maxtech.lib.api.menu;

import java.util.List;
import org.jetbrains.annotations.ApiStatus;

/**
 * Why a menu slot is shown dimmed, for {@link MenuDefinition.Builder#slotNotes}: an enum implements it, one constant
 * per reason plus one that leaves the slot as it is (an empty {@link #translationKey()}). A dimmed slot is drawn under
 * a dark shade, and the tooltip of its item gets one more line in the warn colour, such as "Needs research: Output II".
 * Display only: the slot takes and gives items as before.
 * <p>
 * Implementations are enum constants, so immutable; any thread.
 */
@ApiStatus.Experimental
public interface MenuSlotNote {
    /**
     * The lang key of the tooltip line; empty for the constant that leaves the slot plain (not dimmed, no line). Never
     * null.
     */
    String translationKey();

    /**
     * Lang keys translated and passed as the line's arguments ({@code %s} in the text, in order), such as the name of
     * the research entry a card needs; empty by default. Never null.
     */
    default List<String> argumentKeys() {
        return List.of();
    }

    /** True if the slot is dimmed: the {@link #translationKey()} is not empty. */
    default boolean dimmed() {
        return !translationKey().isEmpty();
    }
}
