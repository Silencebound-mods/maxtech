package dev.silencebound.maxtech.storage.iface;

import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeIndex;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import dev.silencebound.maxtech.storage.crafting.record.Recordings;
import dev.silencebound.maxtech.storage.crafting.worker.BlockingMode;
import dev.silencebound.maxtech.storage.crafting.worker.MachineWorker;
import dev.silencebound.maxtech.storage.crafting.worker.StuckReason;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.research.ResearchGates;
import dev.silencebound.maxtech.storage.world.WorldGate;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * An interface's craft role (recipe book PR 5): the interface is a worker for every machine it faces. The part faces
 * one block; the block, which has no facing, works each neighbour that is a machine, one {@link MachineWorker} per
 * side. Only sides facing a machine are registered with the network; a neighbour change looks at the sides again. The
 * blocking mode is the interface's, for all its sides; the group label is its device label. Never ticks; server thread.
 */
public final class InterfaceCraft {
    private static final String BLOCKING = "craft_blocking";
    private static final String SIDE = "craft_";

    private final NetworkDevice device;
    private final Runnable saved;
    private final WorldGate gate;
    /** Whether the last answer to {@link #researched()} was yes, so a later no tells the network. */
    private boolean researched;
    private final MachineWorker[] sides;
    private BlockingMode blocking = BlockingMode.OFF;
    private @Nullable ServerLevel level;

    /**
     * @param pos
     *            the interface's block position (a part's cable)
     * @param faces
     *            the sides it works: one for the part, all six for the block
     */
    public InterfaceCraft(NetworkDevice device, Supplier<BlockPos> pos, Direction[] faces, Runnable saved) {
        this.device = device;
        this.saved = saved;
        this.gate = new WorldGate(ResearchGates.INTERFACE, device, device.deviceLink()::workersChanged);
        this.sides = new MachineWorker[faces.length];
        for (int i = 0; i < faces.length; i++) {
            sides[i] = new MachineWorker(device, pos, faces[i], this::blocking, saved, this::researched);
        }
    }

    /**
     * Whether the owner's team has the Interface research, which the craft role needs like the stock role. Asked when
     * the network registers the workers and on every dispatch, from a cache that follows research changes; one that
     * lost it (the research was revoked) tells the network, which drops the workers. Without it the role waits for the
     * research, which registers the workers again.
     */
    boolean researched() {
        ServerLevel current = level;
        boolean now = current != null && gate.open(current);
        if (researched && !now) {
            researched = false;
            device.deviceLink().workersChanged();
        }
        researched = now;
        return now;
    }

    /** Starts every side's worker; each looks at its machine on its first run. */
    public void start(ServerLevel level) {
        this.level = level;
        for (MachineWorker side : sides) {
            side.start(level);
        }
    }

    /** The interface this is the craft role of. */
    public NetworkDevice device() {
        return device;
    }

    /**
     * A neighbour's contents changed (its comparator update): a recording on this interface looks at its machine again.
     * Nothing else; called for every container change around the block.
     */
    public void contentsChanged() {
        Recordings.wake(this);
    }

    /** A neighbour changed: the sides look again, and the network learns of a machine that came or went. */
    public void neighbourChanged() {
        Recordings.wake(this);
        boolean changed = false;
        for (MachineWorker side : sides) {
            changed |= side.look();
        }
        if (changed) {
            device.deviceLink().workersChanged();
        }
        warmDetection();
    }

    /** Reads the recipes of the blocks the sides face into the shared detection index, unless read already. */
    private void warmDetection() {
        ServerLevel level = this.level;
        if (level == null) {
            return;
        }
        WorkerRecipeIndex index = WorkerRecipeIndex.of(level.getServer());
        for (MachineWorker side : sides) {
            Block faced = side.faced();
            if (faced != null) {
                ResourceLocation id = BuiltInRegistries.BLOCK.getKey(faced);
                if (WorkerRecipeTypes.known(id)) {
                    index.warm(id);
                }
            }
        }
    }

    /** The blocks the sides face as last seen, machine or not, for auto-detection; no research needed to list. */
    public List<Block> facedBlocks() {
        ObjectArrayList<Block> faced = new ObjectArrayList<>(sides.length);
        for (MachineWorker side : sides) {
            Block block = side.faced();
            if (block != null && !faced.contains(block)) {
                faced.add(block);
            }
        }
        return faced;
    }

    /** The workers of the sides that face a machine now; none while the Interface research is missing. */
    public List<MachineWorker> workers() {
        if (!researched()) {
            return List.of();
        }
        ObjectArrayList<MachineWorker> active = new ObjectArrayList<>(sides.length);
        for (MachineWorker side : sides) {
            if (side.active()) {
                active.add(side);
            }
        }
        return active;
    }

    /** How many sides face a machine now. */
    public int activeCount() {
        int count = 0;
        for (MachineWorker side : sides) {
            if (side.active()) {
                count++;
            }
        }
        return count;
    }

    private static final List<StuckReason> STUCK_REASONS = List.of(StuckReason.values());

    /** The reason {@link #stuckCode} stands for; null for 0 or a code out of range. */
    public static @Nullable StuckReason stuckByCode(int code) {
        return code <= 0 || code > STUCK_REASONS.size() ? null : STUCK_REASONS.get(code - 1);
    }

    /** Batches in flight on the machines the sides face now, for the screen's status line. */
    public int inFlight() {
        int total = 0;
        for (MachineWorker side : sides) {
            if (side.active()) {
                total += side.inFlight();
            }
        }
        return total;
    }

    /** The first stuck reason of a machine the sides face now, as its ordinal plus one; 0 when none is stuck. */
    public int stuckCode() {
        for (MachineWorker side : sides) {
            StuckReason reason = side.active() ? side.stuck() : null;
            if (reason != null) {
                return STUCK_REASONS.indexOf(reason) + 1;
            }
        }
        return 0;
    }

    /** Every side's worker, active or not; tests read them. */
    public List<MachineWorker> sides() {
        return List.of(sides);
    }

    public BlockingMode blocking() {
        return blocking;
    }

    /** Sets the blocking mode for every side; saved with the interface and kept in its item. */
    public void setBlocking(BlockingMode mode) {
        if (blocking == mode) {
            return;
        }
        blocking = mode;
        saved.run();
        for (MachineWorker side : sides) {
            side.modeChanged();
        }
    }

    /** The interface is gone: its workers let go of what they wait for. */
    public void removed() {
        gate.removed();
        Recordings.interfaceGone(this);
        for (MachineWorker side : sides) {
            side.stopped();
        }
    }

    /** The interface joined a network: result holds restored from a save count there now, not after a task run. */
    public void joined() {
        for (MachineWorker side : sides) {
            side.joined();
        }
    }

    /** Writes the blocking mode and what each side has in flight. */
    public void save(ValueOutput output) {
        if (blocking != BlockingMode.OFF) {
            output.putInt(BLOCKING, blocking.id());
        }
        for (MachineWorker side : sides) {
            if (side.active() || !side.run().idle() || side.run().keepsUnread()
                    || side.status() != Worker.Status.IDLE) {
                side.save(output.child(SIDE + side.side().getSerializedName()));
            }
        }
    }

    /** Reads what {@link #save} wrote. */
    public void load(ValueInput input) {
        blocking = BlockingMode.byId(Nbt.getIntOr(input, BLOCKING, BlockingMode.OFF.id()));
        for (MachineWorker side : sides) {
            input.child(SIDE + side.side().getSerializedName()).ifPresent(side::load);
        }
    }

    /** Writes a blocking mode other than off into an item; batches in flight stay in the machine. */
    public void write(DataComponentMap.Builder components) {
        if (blocking != BlockingMode.OFF) {
            components.set(ModDataComponents.INTERFACE_BLOCKING.get(), blocking);
        }
    }

    /** Reads {@link #write}'s components (a placed item). */
    public void read(DataComponentHolder components) {
        blocking = components.getOrDefault(ModDataComponents.INTERFACE_BLOCKING.get(), BlockingMode.OFF);
    }
}
