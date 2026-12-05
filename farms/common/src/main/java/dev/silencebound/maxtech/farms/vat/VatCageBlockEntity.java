package dev.silencebound.maxtech.farms.vat;

import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockCore;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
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
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A block of a gel vat's cage. Every block can become its vat's core (Lib's elected cores), so every one holds a
 * {@link MultiblockCore}, which saves the vat ({@link GelVat}) while the block is the core. The core also sends the
 * vat's look to clients: the collar's tone, the gel and the cage's bounds, which the client draws over the whole cage.
 * Never ticks.
 */
public final class VatCageBlockEntity extends BlockEntity {
    /** The look on the wire: look bits, then the lowest corner relative to this block, then the size. */
    private static final String LOOK = "look";
    private static final int LOOK_LENGTH = 7;

    private final MultiblockCore<GelVat> core = Multiblocks.newCore(VatCage.TYPE);
    /** The look this core shows ({@link VatLook}, offset, size); null for a block that is no vat's core. */
    private int @Nullable [] look;
    /** The player who placed this block, until its vat has taken them as owner; never saved. */
    private @Nullable UUID placer;

    public VatCageBlockEntity(BlockPos pos, BlockState state) {
        super(FarmsContent.VAT_CAGE_ENTITY.get(), pos, state);
    }

    /** The vat this block is the core of; empty for other blocks and on a client. */
    public java.util.Optional<GelVat> coreVat() {
        return core.multiblock().map(Multiblock::state);
    }

    /**
     * The look a client draws, or null: {@link VatLook} bits, the lowest corner relative to this block (x, y, z) and
     * the size (x, y, z). Live; client thread.
     */
    public int @Nullable [] look() {
        return look;
    }

    /** Shows {@code vat}'s look, or none for null, and sends it to clients. Server thread. */
    void showLook(@Nullable GelVat vat) {
        int[] next = null;
        if (vat != null && vat.isAlive()) {
            BlockPos min = vat.minCorner();
            next = new int[]{vat.shownLook(), min.getX() - worldPosition.getX(), min.getY() - worldPosition.getY(),
                    min.getZ() - worldPosition.getZ(), vat.sizeX(), vat.sizeY(), vat.sizeZ()};
        }
        if (java.util.Arrays.equals(next, look)) {
            return;
        }
        look = next;
        if (level != null) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    /** Keeps {@code player} as the placer until the block's vat forms. */
    void placedBy(UUID player) {
        placer = player;
    }

    /** The placer kept by {@link #placedBy}, once; null when there is none. */
    @Nullable
    UUID takePlacer() {
        UUID taken = placer;
        placer = null;
        return taken;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            VatCage.load(server, worldPosition, core);
            GelVat vat = coreVat().orElse(null);
            if (vat != null) {
                showLook(vat);
            }
        }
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
            return;
        }
        if (level != null && level.isClientSide()) {
            look = null;
            return;
        }
        core.load(SaveViews.input(TagValueInput.create(PortSaving.reporter(this), registries, tag)));
    }

    /** The look only; the vat stays on the server. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        int[] current = look;
        tag.putIntArray(LOOK, current == null ? new int[0] : current);
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
