package dev.silencebound.maxtech.lib.api.research;

import org.jetbrains.annotations.ApiStatus;

/**
 * A click in a research screen, packed into vanilla's container button id ({@code MultiPlayerGameMode
 * .handleInventoryButtonClick}), so vanilla checks the container id, spectators and {@code stillValid} before the menu
 * sees it: two bits of kind, four of option index, the rest the entry's index in the tree's order. A
 * {@link ResearchMenuSync} decodes and runs it. Immutable; any thread.
 *
 * @param kind
 *            what the click asks for
 * @param entry
 *            the entry's index in {@link ResearchTree#entries()}, the same on both sides since both load the same
 *            synced registry; 0 for {@link Kind#REFRESH}
 * @param option
 *            the option's index in the entry's {@code any_of}, for {@link Kind#OPTION}; else 0
 */
@ApiStatus.Experimental
public record ResearchAction(Kind kind, int entry, int option) {
    private static final int KIND_BITS = 2;
    private static final int OPTION_BITS = 4;
    /** Most options an entry may have and still be addressed: {@link ResearchEntry#MAX_LIST}. */
    public static final int MAX_OPTIONS = 1 << OPTION_BITS;
    /** The highest entry index a button id can carry. */
    public static final int MAX_ENTRY = Integer.MAX_VALUE >>> (KIND_BITS + OPTION_BITS);

    /** What the click asks for. */
    public enum Kind {
        /** Send the view now (the screen asks once it exists, so the first view is not dropped). */
        REFRESH,
        /** Complete the entry with its cheapest points option. */
        SPEND_POINTS,
        /** Complete the entry with a skip token. */
        USE_TOKEN,
        /** Start option {@code option}, a player action the tree's mod runs (a puzzle, an experiment). */
        OPTION;

        /** By packed index, the order {@link #encode} writes. */
        private static final Kind[] VALUES = {REFRESH, SPEND_POINTS, USE_TOKEN, OPTION};
    }

    /** Checks the ranges; throws {@link IllegalArgumentException} outside them. */
    public ResearchAction {
        if (entry < 0 || entry > MAX_ENTRY || option < 0 || option >= MAX_OPTIONS) {
            throw new IllegalArgumentException("Entry or option out of range: " + entry + ", " + option);
        }
    }

    /** The packed button id; never negative. */
    public int encode() {
        int kindIndex = switch (kind) {
            case REFRESH -> 0;
            case SPEND_POINTS -> 1;
            case USE_TOKEN -> 2;
            case OPTION -> 3;
        };
        return kindIndex | option << KIND_BITS | entry << (KIND_BITS + OPTION_BITS);
    }

    /** The action {@code id} names; any non-negative id decodes, the menu checks the entry and option. */
    public static ResearchAction decode(int id) {
        if (id < 0) {
            throw new IllegalArgumentException("Negative button id " + id);
        }
        return new ResearchAction(Kind.VALUES[id & ((1 << KIND_BITS) - 1)], id >>> (KIND_BITS + OPTION_BITS),
                (id >>> KIND_BITS) & (MAX_OPTIONS - 1));
    }
}
