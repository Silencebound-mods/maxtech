package dev.silencebound.maxtech.lib.api.menu;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/**
 * Handle of a server action that sets an enum value from the screen, declared with
 * {@link MenuDefinition.Builder#cycle}; a {@link Layout#cycleButton} shows it. A click asks the server for the next
 * (left click) or the previous (right click) of {@link #choices()}, counted from the value the client shows. The click
 * names the choice itself, not "next", so a click the server sees twice sets the same choice twice and never skips a
 * step. The server takes it only while the menu is open (vanilla's checks) and only for one of {@link #choices()}
 * (every constant of the enum, or the ones the definition named), then hands it to the definition's setter; the new
 * value reaches the screen with the next values payload. Immutable; any thread.
 *
 * @param <E>
 *            the enum, whose constants are the choices in declaration order
 */
public final class CycleAction<E extends Enum<E> & MenuChoice> {
    /** The most constants an enum may have for a cycle action; the button id carries the ordinal below it. */
    public static final int MAX_CHOICES = 256;

    private final int index;
    private final EnumValue<E> value;
    private final List<E> constants;
    private final List<E> choices;

    CycleAction(int index, EnumValue<E> value, @Nullable List<E> only) {
        E[] all = value.type().getEnumConstants();
        if (all.length > MAX_CHOICES) {
            throw new IllegalArgumentException(
                    value.type().getName() + " has " + all.length + " constants, over " + MAX_CHOICES);
        }
        this.index = index;
        this.value = value;
        this.constants = List.of(all);
        if (only == null) {
            this.choices = constants;
        } else {
            if (only.isEmpty()) {
                throw new IllegalArgumentException("A cycle action needs a choice");
            }
            this.choices = List.copyOf(new ArrayList<>(EnumSet.copyOf(only)));
        }
    }

    /** The synced value the action sets and the button shows. */
    public EnumValue<E> value() {
        return value;
    }

    /**
     * The choices a button steps through, in declaration order: every constant of the enum, or the ones the definition
     * named ({@link MenuDefinition.Builder#cycle(EnumValue, List, java.util.function.BiConsumer)}).
     */
    public List<E> choices() {
        return choices;
    }

    /** Every constant of the enum, in declaration order, also those that are no choice. */
    public List<E> constants() {
        return constants;
    }

    /** Whether {@code choice} is one of {@link #choices()}. */
    public boolean offers(E choice) {
        return choices.size() == constants.size() || choices.contains(choice);
    }

    /** The choice after {@code current}; the first after the last, and the first for a value that is no choice. */
    public E next(E current) {
        int at = choices.indexOf(current);
        return choices.get(at < 0 ? 0 : (at + 1) % choices.size());
    }

    /** The choice before {@code current}; the last before the first, and the last for a value that is no choice. */
    public E previous(E current) {
        int at = choices.indexOf(current);
        return choices.get(at < 0 ? choices.size() - 1 : (at + choices.size() - 1) % choices.size());
    }

    /** The action's position among its definition's cycle actions, for the button id. */
    @ApiStatus.Internal
    public int index() {
        return index;
    }
}
