package dev.silencebound.maxtech.storage.terminal.encoding;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.storage.api.StorageNetwork;
import dev.silencebound.maxtech.storage.network.StorageDeviceBlockEntity;
import dev.silencebound.maxtech.storage.terminal.NetworkTerminal;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.level.block.entity.BlockEntity;
import dev.silencebound.maxtech.lib.shim.misc.ComponentInputs;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
// PLATFORM-LEAK: player transfers run in NeoForge transactions, like every Storage transfer (PRD 7.2).
import dev.silencebound.maxtech.lib.shim.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/**
 * The encoding terminal block's block entity: the item terminal ({@link NetworkTerminal}) plus the recipe being written
 * ({@link EncodingState}), which it saves and keeps on its dropped item. The recipe's cells are ghosts, so no item
 * drops from them. Links on every side but its screen; never ticks.
 */
public final class EncodingTerminalBlockEntity extends StorageDeviceBlockEntity implements EncodingTerminal {
    /** How far beyond block reach the menu stays usable, as for vanilla containers. */
    static final double RANGE_BUFFER = 4.0;

    private final NetworkTerminal terminal = new NetworkTerminal(this,
            player -> !isRemoved() && player.canInteractWithBlock(getBlockPos(), RANGE_BUFFER));
    private final EncodingState encoding = new EncodingState(this::setChanged);

    public EncodingTerminalBlockEntity(BlockPos pos, BlockState state) {
        super(EncodingTerminalContent.BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    public Role role() {
        return Role.ACCESS;
    }

    @Override
    public EncodingState encoding() {
        return encoding;
    }

    /** Every side but the screen links to the network. */
    @Override
    public boolean linksOn(Direction side) {
        return side != getBlockState().getValue(EncodingTerminalBlock.FACING);
    }

    @Override
    public void networkChanged(@Nullable StorageNetwork network) {
        terminal.networkChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return terminal.stillValid(player);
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

    /** The recipe being written travels in the dropped block's item and comes back when it is placed. */
    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (!encoding.recipe().isEmpty()) {
            components.set(EncodingTerminalContent.RECIPE.get(), encoding.recipe());
        }
    }

    @Override
    protected void applyImplicitComponents(BlockEntity.DataComponentInput portInput) {
        DataComponentHolder components = ComponentInputs.holder(portInput::get);
        super.applyImplicitComponents(portInput);
        EncodingRecipe recipe = components.get(EncodingTerminalContent.RECIPE.get());
        if (recipe != null) {
            encoding.set(recipe);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        ValueOutput output = TagValueOutput.wrap(PortSaving.reporter(this), registries, tag);
        super.saveAdditional(tag, registries);
        encoding.save(output);
    }

    @Override
    protected void loadSaved(ValueInput input) {
        super.loadSaved(input);
        encoding.load(input);
    }
}
