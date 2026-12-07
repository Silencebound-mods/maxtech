package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.lib.api.menu.MenuSlotNote;

/**
 * The note of one upgrade slot on the gel vat's screen: a card the owner's team has not researched is dimmed and its
 * tooltip says "Needs research"; the vat ignores such a card. Display only.
 */
public enum VatCardNote implements MenuSlotNote {
    NONE(""), NEEDS_RESEARCH("gui.maxtech_farms.gel_vat.card_needs_research");

    private final String key;

    VatCardNote(String key) {
        this.key = key;
    }

    /** The note of upgrade slot {@code slot} (an inventory slot of the vat) of {@code vat}, from its cached gates. */
    public static VatCardNote of(GelVat vat, int slot) {
        return (vat.lockedCards() >> (slot - GelVat.UPGRADE_FIRST) & 1) != 0 ? NEEDS_RESEARCH : NONE;
    }

    /** The note of the {@code index}th upgrade slot (from 0) of a block whose locked cards are {@code lockedCards}. */
    public static VatCardNote of(int lockedCards, int index) {
        return (lockedCards >> index & 1) != 0 ? NEEDS_RESEARCH : NONE;
    }

    @Override
    public String translationKey() {
        return key;
    }
}
