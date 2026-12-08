package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockCore;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * The gel vat's controller (owner 2026-12-06): its vat's core under Lib's designated cores, so it holds the
 * {@link MultiblockCore} that saves the vat ({@link GelVat}). It sends the vat's look to clients (the collar's tone,
 * the gel, the cage's bounds) with the hologram panel's values, which the client draws over the whole cage. Keeps the
 * placer and the settings the placed item carried until its vat takes them ({@link #claim}), and a broken vat's
 * settings for the block's drop. Never ticks.
 */
public final class VatControllerBlockEntity extends BlockEntity {
    /** The look on the wire: look bits, then the lowest corner relative to this block, then the size. */
    private static final String LOOK = "look";
    private static final int LOOK_LENGTH = 7;
    /** The hologram panel's values on the wire ({@link VatPanel}), beside the look. */
    private static final String PANEL = "panel";
    /** The vat's {@link MachineDisplay} on the wire, beside the look; left out for the defaults. */
    private static final String DISPLAY = "display";

    private final MultiblockCore<GelVat> core = Multiblocks.newCore(VatCage.TYPE);
    /** The look this core shows ({@link VatLook}, offset, size); null while it shows none. */
    private int @Nullable [] look;
    /** The player who placed this block, until its vat has taken them as owner; never saved. */
    private @Nullable UUID placer;
    /** The settings the placed item carried, until this block's vat takes them; never saved. */
    private @Nullable VatSettings placedSettings;
    /** The settings of this block's vat, kept as the block broke, for its drop after the vat is gone; never saved. */
    private @Nullable VatSettings keptSettings;
    /** The panel a client draws, as last received; null on the server and while the block shows no look. */
    private @Nullable VatPanel panel;
    /** How the vat shows itself, as last received; the defaults on the server. */
    private MachineDisplay display = MachineDisplay.DEFAULT;
    /** The client renderer's state for this vat (model and panel); never on a dedicated server, never saved. */
    private @Nullable Object renderData;
    /** How many updates this block sent to clients; for tests. */
    private int updatesSent;

    public VatControllerBlockEntity(BlockPos pos, BlockState state) {
        super(FarmsContent.VAT_CONTROLLER_ENTITY.get(), pos, state);
    }

    /**
     * The vat this block is the core of; empty on a client and while Lib does not hold the block as a core. Asked of
     * the level's index, not of the {@link MultiblockCore}, which learns its multiblock only at the block entity's
     * first tick: a controller placed and broken in one tick still drops its vat's contents.
     */
    public Optional<GelVat> coreVat() {
        if (level == null || level.isClientSide()) {
            return Optional.empty();
        }
        return Multiblocks.core(VatCage.TYPE, level, worldPosition).map(Multiblock::state);
    }

    /**
     * The look a client draws, or null: {@link VatLook} bits, the lowest corner relative to this block (x, y, z) and
     * the size (x, y, z). Live; client thread.
     */
    public int @Nullable [] look() {
        return look;
    }

    /** The hologram panel's values a client draws, or null: none received yet, or the block shows no look. */
    public @Nullable VatPanel panel() {
        return panel;
    }

    /** The vat's hologram and inside view settings a client draws by, as last received. */
    public MachineDisplay display() {
        return display;
    }

    /** The client renderer's state for this vat; null until the renderer sets it. Client render thread. */
    public @Nullable Object renderData() {
        return renderData;
    }

    /** Keeps the client renderer's state for this vat until the block is removed or unloaded. */
    public void setRenderData(@Nullable Object data) {
        renderData = data;
    }

    /** How many updates this block has sent to clients since it was made; for tests. */
    public int updatesSent() {
        return updatesSent;
    }

    /** Shows {@code vat}'s look, or none for null, and sends it to clients. Server thread. */
    void showLook(@Nullable GelVat vat) {
        showLook(vat, false);
    }

    /**
     * Shows {@code vat}'s look, or none for null, and sends it to clients when it changed or when {@code panelChanged}
     * (the vat's {@link VatPanel} travels with it). Server thread.
     */
    void showLook(@Nullable GelVat vat, boolean panelChanged) {
        int[] next = null;
        if (vat != null && vat.isAlive()) {
            BlockPos min = vat.minCorner();
            next = new int[]{vat.shownLook(), min.getX() - worldPosition.getX(), min.getY() - worldPosition.getY(),
                    min.getZ() - worldPosition.getZ(), vat.sizeX(), vat.sizeY(), vat.sizeZ()};
        }
        if (Arrays.equals(next, look) && !(panelChanged && next != null)) {
            return;
        }
        look = next;
        if (level != null) {
            updatesSent++;
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    /** Keeps {@code player} as the placer until the block's vat takes them ({@link #claim}). */
    void placedBy(UUID player) {
        placer = player;
    }

    /**
     * Gives {@code vat}, this block's own, what the placement brought, once: the placer owns it when nobody does, and
     * the item's settings apply. Called when the vat forms, after Lib placed the block and from {@code setPlacedBy}, as
     * a player's placement and a plain {@code setBlock} run those in different orders.
     */
    void claim(GelVat vat) {
        UUID player = placer;
        placer = null;
        if (player != null && !vat.ownerRecord().isOwned()) {
            vat.setOwner(GelVat.ownedBy(player));
        }
        VatSettings settings = placedSettings;
        placedSettings = null;
        if (settings != null) {
            vat.applySettings(settings);
        }
        if (level != null) {
            vat.redstone().start(level, worldPosition);
        }
    }

    /**
     * The block is broken or replaced: its vat drops the specimen and cards here, keeps its settings for the block's
     * drop and stops. Runs before Lib hears of the break, so the vat is still this block's. Server thread.
     */
    void broken(ServerLevel at) {
        GelVat vat = coreVat().orElse(null);
        if (vat == null || !vat.isAlive()) {
            return;
        }
        vat.attach(at, worldPosition.asLong());
        vat.dropContents(at, worldPosition);
        keptSettings = vat.settings().orElse(null);
        vat.kill();
    }

    /**
     * The settings this block's item drops with: its vat's filter and rate. A player's break removes the vat before the
     * drops ({@link #broken}); {@code Level.destroyBlock} and explosions work out the drops first, while the vat still
     * stands. Empty for a new vat's settings. Server thread.
     */
    public Optional<VatSettings> droppedSettings() {
        VatSettings kept = keptSettings;
        if (kept != null) {
            return Optional.of(kept);
        }
        GelVat vat = coreVat().orElse(null);
        return vat == null || !vat.isAlive() ? Optional.empty() : vat.settings();
    }

    @Override
    protected void applyImplicitComponents(BlockEntity.DataComponentInput input) {
        super.applyImplicitComponents(input);
        placedSettings = input.get(FarmsContent.VAT_SETTINGS.get());
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            VatCage.load(server, worldPosition, core);
            GelVat vat = coreVat().orElse(null);
            if (vat != null) {
                vat.redstone().start(server, worldPosition);
                showLook(vat);
            }
        }
    }

    @Override
    public void setRemoved() {
        renderData = null;
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        // A loaded chunk brings a new vat object back: the one leaving stops, and its lab forgets it.
        coreVat().ifPresent(GelVat::kill);
        core.onChunkUnloaded();
        super.onChunkUnloaded();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        core.save(SaveViews.output(TagValueOutput.wrap(PortSaving.reporter(this), registries, tag)));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains(LOOK)) {
            int[] read = tag.getIntArray(LOOK);
            look = read.length == LOOK_LENGTH ? read : null;
            panel = look != null && tag.contains(PANEL) ? VatPanel.read(tag.getCompound(PANEL)) : null;
            display = tag.contains(DISPLAY) ? MachineDisplay.read(tag.getCompound(DISPLAY)) : MachineDisplay.DEFAULT;
            return;
        }
        if (level != null && level.isClientSide()) {
            look = null;
            return;
        }
        core.load(SaveViews.input(TagValueInput.create(PortSaving.reporter(this), registries, tag)));
    }

    /** The look, the hologram panel's values and the vat's display settings only; the vat stays on the server. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        int[] current = look;
        tag.putIntArray(LOOK, current == null ? new int[0] : current);
        GelVat vat = current == null ? null : coreVat().orElse(null);
        if (vat != null) {
            CompoundTag values = new CompoundTag();
            vat.panel().write(values);
            tag.put(PANEL, values);
            if (!vat.display().isDefault()) {
                CompoundTag shown = new CompoundTag();
                vat.display().write(shown);
                tag.put(DISPLAY, shown);
            }
        }
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
