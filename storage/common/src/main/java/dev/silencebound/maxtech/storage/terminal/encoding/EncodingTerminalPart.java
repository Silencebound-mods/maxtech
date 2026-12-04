package dev.silencebound.maxtech.storage.terminal.encoding;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.storage.api.StorageNetwork;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.part.CablePart;
import dev.silencebound.maxtech.storage.part.CableParts;
import dev.silencebound.maxtech.storage.part.PartType;
import dev.silencebound.maxtech.storage.terminal.NetworkTerminal;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
// PLATFORM-LEAK: player transfers run in NeoForge transactions, like every Storage transfer (PRD 7.2).
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/**
 * The encoding terminal as a part on a storage cable's face: the same terminal and recipe as the block, saved with the
 * cable and kept on its dropped item. The recipe's cells are ghosts, so no item drops from them. Never ticks.
 */
public final class EncodingTerminalPart extends CablePart implements EncodingTerminal {
    private final NetworkTerminal terminal = new NetworkTerminal(this,
            player -> !isRemoved() && player.canInteractWithBlock(pos(), EncodingTerminalBlockEntity.RANGE_BUFFER));
    private final EncodingState encoding = new EncodingState(host()::changed);

    public EncodingTerminalPart(PartType type, CableParts host, Direction face) {
        super(type, host, face);
    }

    @Override
    public Role role() {
        return Role.ACCESS;
    }

    @Override
    public EncodingState encoding() {
        return encoding;
    }

    @Override
    public void networkChanged(@Nullable StorageNetwork network) {
        terminal.networkChanged();
    }

    /** Opens the terminal GUI, or says why not; both sides report success so the client swings the arm. */
    @Override
    public InteractionResult use(Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            if (canAccess(serverPlayer)) {
                TerminalMenu.open(serverPlayer, this, pos(), type().item().getName(toItem()));
            } else {
                serverPlayer.displayClientMessage(Component.translatable(TerminalContent.DENIED_KEY), true);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean stillValid(Player player) {
        return terminal.stillValid(player);
    }

    @Override
    public @Nullable NetworkState network() {
        return terminal.network();
    }

    @Override
    public boolean canAccess(Player player) {
        return terminal.canAccess(player);
    }

    @Override
    public boolean canDeposit(Player player) {
        return terminal.canDeposit(player);
    }

    @Override
    public boolean canTake(Player player) {
        return terminal.canTake(player);
    }

    @Override
    public Int2LongMap contents() {
        return terminal.contents();
    }

    @Override
    public @Nullable StoredKey<?> key(int id) {
        return terminal.key(id);
    }

    @Override
    public long amount(int id) {
        return terminal.amount(id);
    }

    @Override
    public long insert(StoredKey<?> key, long amount, TransactionContext transaction) {
        return terminal.insert(key, amount, transaction);
    }

    @Override
    public long extract(StoredKey<?> key, long amount, TransactionContext transaction) {
        return terminal.extract(key, amount, transaction);
    }

    @Override
    public void watch(TerminalMenu menu) {
        terminal.watch(menu);
    }

    @Override
    public void unwatch(TerminalMenu menu) {
        terminal.unwatch(menu);
    }

    @Override
    public int status(int field) {
        return terminal.status(field);
    }

    /** The recipe being written travels in the part's item, as the block's does. */
    @Override
    public ItemStack toItem() {
        ItemStack stack = super.toItem();
        if (!encoding.recipe().isEmpty()) {
            stack.set(EncodingTerminalContent.RECIPE.get(), encoding.recipe());
        }
        return stack;
    }

    @Override
    protected void readItem(ItemStack stack) {
        EncodingRecipe recipe = stack.get(EncodingTerminalContent.RECIPE.get());
        if (recipe != null) {
            encoding.set(recipe);
        }
    }

    @Override
    protected void save(ValueOutput output) {
        super.save(output);
        encoding.save(output);
    }

    @Override
    protected void load(ValueInput input) {
        super.load(input);
        encoding.load(input);
    }
}
