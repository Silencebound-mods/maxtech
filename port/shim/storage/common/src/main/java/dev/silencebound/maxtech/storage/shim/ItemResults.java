package dev.silencebound.maxtech.storage.shim;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;

/**
 * Port only: 26.1 has one {@link InteractionResult} for item use on blocks; 1.21.1's {@code useItemOn} returns an
 * {@link ItemInteractionResult}. Storage's helpers that main shares between {@code useItemOn} and other callers keep
 * returning an {@code InteractionResult}; this turns it into {@code useItemOn}'s kind as 26.1 reads it there.
 */
public final class ItemResults {
    private ItemResults() {
    }

    /**
     * {@code result} as a {@code useItemOn} result: 26.1's {@code PASS} from {@code useItemOn} skips the block's own
     * use ({@code SKIP_DEFAULT_BLOCK_INTERACTION}), the rest keep their meaning. Any thread.
     */
    public static ItemInteractionResult item(InteractionResult result) {
        return switch (result) {
            case SUCCESS, SUCCESS_NO_ITEM_USED -> ItemInteractionResult.SUCCESS;
            case CONSUME -> ItemInteractionResult.CONSUME;
            case CONSUME_PARTIAL -> ItemInteractionResult.CONSUME_PARTIAL;
            case PASS -> ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
            case FAIL -> ItemInteractionResult.FAIL;
        };
    }
}
