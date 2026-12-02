package dev.silencebound.maxtech.storage.crafting.crafter;

import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.port.PortContent;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

/**
 * A Crafter's speed cards: the ports' speed card as real items, one per slot (owner decision 2026-12-02). It always has
 * {@link #MAX_SLOTS} slots; the screen shows the first {@code crafting.crafterSpeedCards.slots}, and only cards there
 * count, so lowering the config keeps the other cards in the Crafter (and in its item) without letting them work.
 * Server thread for a Crafter's own cards.
 */
public final class CrafterCards extends SimpleContainer {
    /** The most slots {@code crafting.crafterSpeedCards.slots} may give. */
    public static final int MAX_SLOTS = 4;

    private final Runnable onChanged;
    private int held;

    CrafterCards(Runnable onChanged) {
        super(MAX_SLOTS);
        this.onChanged = onChanged;
    }

    /** The slots a Crafter has now ({@code crafting.crafterSpeedCards.slots}). */
    public static int slots() {
        return Math.min(MAX_SLOTS, Math.max(0, StorageServerConfig.CRAFTING_CRAFTER_SPEED_CARD_SLOTS.getAsInt()));
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return stack.is(PortContent.SPEED_CARD.get());
    }

    @Override
    public void setChanged() {
        super.setChanged();
        recount();
        onChanged.run();
    }

    /** Re-reads the card count from the slots; also after loading. */
    void recount() {
        int count = 0;
        for (int i = 0; i < MAX_SLOTS; i++) {
            if (getItem(i).is(PortContent.SPEED_CARD.get())) {
                count++;
            }
        }
        held = count;
    }

    /** Every card the Crafter holds, counted or not; what its item keeps. */
    public int held() {
        return held;
    }

    /** The cards that speed the Crafter up: those in its first {@link #slots()} slots. */
    public int active() {
        int slots = slots();
        if (held == 0 || slots == 0) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < slots; i++) {
            if (getItem(i).is(PortContent.SPEED_CARD.get())) {
                count++;
            }
        }
        return count;
    }

    /** Fills the slots with {@code count} cards, at most {@link #MAX_SLOTS}, without saving or waking. */
    void fill(int count) {
        getItems().clear();
        int cards = Math.clamp(count, 0, MAX_SLOTS);
        for (int i = 0; i < cards; i++) {
            getItems().set(i, new ItemStack(PortContent.SPEED_CARD.get()));
        }
        recount();
    }
}
