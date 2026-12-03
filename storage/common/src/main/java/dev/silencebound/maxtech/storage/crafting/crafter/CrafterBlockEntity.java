package dev.silencebound.maxtech.storage.crafting.crafter;

import dev.silencebound.maxtech.lib.api.info.BlockInfoRequest;
import dev.silencebound.maxtech.lib.api.info.BlockInfoSink;
import dev.silencebound.maxtech.lib.shim.misc.ComponentInputs;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.ProblemReporter;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.crafting.worker.StuckReason;
import dev.silencebound.maxtech.storage.crafting.worker.WorkerHost;
import dev.silencebound.maxtech.storage.network.StorageDeviceBlockEntity;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * The Crafter's block entity (recipe book PR 6): one {@link CrafterWorker} for the network's Recipe Book, with no
 * pattern slots. Jobs hand it batches of crafting-table, smithing and stonecutting recipes, which its
 * {@link CrafterCore} crafts on the spot; the results still in its buffer and its speed cards drop with the block, in
 * its item, and the jobs whose batches were in it send them again. Its device label is its group label. Never ticks.
 */
public final class CrafterBlockEntity extends StorageDeviceBlockEntity implements WorkerHost, CraftingDisplay {
    /** How far beyond block reach the menu stays usable, as for vanilla containers. */
    private static final double RANGE_BUFFER = 4.0;
    private static final String RUN = "craft";

    private final CrafterCore core = new CrafterCore(this::setChanged, this::displayChanged,
            StorageServerConfig.CRAFTING_CRAFTER_ENERGY_PER_CRAFT);
    private final CrafterWorker worker = new CrafterWorker(this, this::getBlockPos, this::facing, core,
            this::setChanged);
    private final List<CrafterWorker> self = List.of(worker);
    private boolean unloading;

    public CrafterBlockEntity(BlockPos pos, BlockState state) {
        super(CrafterContent.BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    public Role role() {
        return Role.TRANSFER;
    }

    /** Logic can turn it off (M7L): it takes no batch until it is turned on again. */
    @Override
    public boolean switchable() {
        return true;
    }

    /** One operation a second at rest; results come in bursts when a batch is crafted. */
    @Override
    public int operationsPerSecond() {
        return 1;
    }

    /** The side of the window. */
    public Direction facing() {
        return getBlockState().getValue(CrafterBlock.FACING);
    }

    /** Its one worker, registered while its owner's team has the Interface research. */
    @Override
    public List<CrafterWorker> workers() {
        return worker.available() ? self : List.of();
    }

    /** The worker, registered or not; tests and the screen read it. */
    public CrafterWorker worker() {
        return worker;
    }

    /** The crafting part: the buffer, the crafts and the display. */
    public CrafterCore core() {
        return core;
    }

    /** Whether {@code player} may still use its screen. */
    public boolean stillValid(Player player) {
        return !isRemoved() && player.canInteractWithBlock(getBlockPos(), RANGE_BUFFER);
    }

    @Override
    public ItemStack craftingItem() {
        return level == null ? ItemStack.EMPTY : core.craftingItem(level.getGameTime());
    }

    @Override
    public int windowMask() {
        return CraftingDisplay.bit(facing());
    }

    /** At a glance: what it crafts now, and how many crafts it runs of how many at once. */
    @Override
    public void addGlance(BlockInfoRequest request, BlockInfoSink sink) {
        ItemStack crafting = craftingItem();
        if (!crafting.isEmpty()) {
            sink.line(Component.translatable(CrafterContent.INFO_CRAFTING, crafting.getHoverName()));
        }
        sink.line(Component.translatable(CrafterContent.INFO_AT_ONCE, worker.inFlight(), worker.parallel()));
    }

    /** Why it holds crafts up, if it does. */
    @Override
    public void addDetails(BlockInfoRequest request, BlockInfoSink sink) {
        StuckReason stuck = worker.stuck();
        if (stuck != null) {
            sink.line(
                    Component.translatable(CrafterContent.INFO_STUCK, Component.translatable(stuck.translationKey())));
        }
    }

    private void displayChanged() {
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
        core.saveDisplay(output, level == null ? 0 : level.getGameTime());
        return output.buildResult();
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            worker.start(server);
        }
    }

    // PLATFORM-LEAK: NeoForge's IBlockEntityExtension hook; it runs before setRemoved when the chunk unloads, never
    // when the block is broken.
    @Override
    public void onChunkUnloaded() {
        unloading = true;
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        if (!unloading && !isRemoved() && !PortSaving.skippingSideEffects() && level instanceof ServerLevel) {
            // Broken or replaced: the batches in flight drop with the block, so their jobs send them again.
            worker.broken();
        }
        super.setRemoved();
        worker.removed();
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        core.write(components, ModDataComponents.CRAFTER_BUFFER.get());
        if (worker.cards().held() > 0) {
            components.set(ModDataComponents.CRAFTER_SPEED_CARDS.get(), worker.cards().held());
        }
    }

    @Override
    protected void applyImplicitComponents(BlockEntity.DataComponentInput portInput) {
        DataComponentHolder components = ComponentInputs.holder(portInput::get);
        super.applyImplicitComponents(portInput);
        core.read(components, ModDataComponents.CRAFTER_BUFFER.get());
        worker.cards().fill(components.getOrDefault(ModDataComponents.CRAFTER_SPEED_CARDS.get(), 0));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider portRegistries) {
        ValueOutput output = TagValueOutput.wrap(PortSaving.reporter(this), portRegistries, tag);
        super.saveAdditional(tag, portRegistries);
        worker.save(output.child(RUN));
        core.save(output);
    }

    @Override
    protected void loadSaved(ValueInput input) {
        super.loadSaved(input);
        input.child(RUN).ifPresent(worker::load);
        // A mover may load saved data into a Crafter that is already in a level; onLoad checks the others.
        worker.dropIfMoved(level);
        core.load(input);
        // A client's update carries the display; a save never does, so a loaded crafter shows nothing.
        core.loadDisplay(input);
    }
}
