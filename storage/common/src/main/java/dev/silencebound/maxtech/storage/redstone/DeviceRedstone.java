package dev.silencebound.maxtech.storage.redstone;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.api.machine.PulseOverflow;
import dev.silencebound.maxtech.lib.api.machine.RedstoneControl;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.saving.ProblemReporter;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.storage.network.DeviceLink;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * One Storage device's redstone handling (B09 item 9) on Lib's {@link RedstoneControl}, which holds the mode, the pulse
 * overflow, the counted edges and the last reading. Outside its mode's signal the device is inactive: its
 * {@link DeviceLink} stops ({@link DeviceLink#setRedstoneOff}), so its tasks sleep and its work paths refuse, and a
 * storage bus withdraws what it shows. In {@link RedstoneMode#PULSE} the device stays active and does one operation per
 * counted rising edge ({@link #tryStartRun}, {@link #runEnded}); an edge that comes while another waits is dropped or
 * queued by the {@link PulseOverflow}. While {@code pulseCounts} is false (a port in storage mode) pulse acts as
 * {@link RedstoneMode#IGNORE} and counts no edges. In ignore mode, the default, neighbour updates are not read; a mode
 * change reads the signal first. Server thread.
 * <p>
 * Saves hold Lib's control in the child {@code redstone_control}. Storage 0.15 and earlier saved the mode's id as the
 * int {@code redstone} ({@link #modeById}) and the reading as {@code redstone_powered}, and kept no edges; those load
 * as the same mode with {@link PulseOverflow#DROP}. Items keep the mode's id in {@code maxtech_storage:redstone_mode},
 * as before, and a Queue overflow in {@code maxtech_storage:redstone_overflow}.
 */
public final class DeviceRedstone {
    /** The mode as its Storage id ({@link #modeById}), for item components; the same ids as Storage 0.15. */
    public static final Codec<RedstoneMode> MODE_CODEC = Codec.INT.xmap(DeviceRedstone::modeById,
            DeviceRedstone::modeId);
    public static final StreamCodec<ByteBuf, RedstoneMode> MODE_STREAM_CODEC = ByteBufCodecs.VAR_INT
            .map(DeviceRedstone::modeById, DeviceRedstone::modeId);
    /** The overflow by its name, for item components. */
    public static final Codec<PulseOverflow> OVERFLOW_CODEC = Codec.STRING.xmap(PulseOverflow::byName,
            PulseOverflow::serializedName);
    public static final StreamCodec<ByteBuf, PulseOverflow> OVERFLOW_STREAM_CODEC = ByteBufCodecs.BOOL.map(
            queue -> queue ? PulseOverflow.QUEUE : PulseOverflow.DROP, overflow -> overflow == PulseOverflow.QUEUE);

    private static final String CONTROL = "redstone_control";
    private static final String LEGACY_MODE = "redstone";
    private static final String LEGACY_POWERED = "redstone_powered";

    private final DeviceLink link;
    private final BooleanSupplier pulseCounts;
    private final RedstoneControl control;
    /** Where the device reads its signal, once it started; null before. */
    private @Nullable Level level;
    private @Nullable BlockPos pos;
    /** In ignore mode updates are not read: the reading may be old until the mode changes. */
    private boolean stale;

    /**
     * @param pulses
     *            whether the device offers {@link RedstoneMode#PULSE} at all
     * @param pulseCounts
     *            whether pulse mode counts now; while false it acts as {@link RedstoneMode#IGNORE} (a port in storage
     *            mode)
     * @param saved
     *            marks the device for saving
     * @param wake
     *            wakes the device's work, for a counted edge or a changed mode
     */
    public DeviceRedstone(DeviceLink link, boolean pulses, BooleanSupplier pulseCounts, Runnable saved, Runnable wake) {
        this.link = link;
        this.pulseCounts = pulseCounts;
        this.control = new RedstoneControl(saved, wake, pulses);
    }

    /**
     * The mode with Storage id {@code id}: 0 ignore, 1 with signal, 2 without signal, 3 pulse, as Storage 0.15 and
     * earlier saved them; an unknown id is ignore.
     */
    public static RedstoneMode modeById(int id) {
        return switch (id) {
            case 1 -> RedstoneMode.WITH_SIGNAL;
            case 2 -> RedstoneMode.WITHOUT_SIGNAL;
            case 3 -> RedstoneMode.PULSE;
            default -> RedstoneMode.IGNORE;
        };
    }

    /** The Storage id of {@code mode}; see {@link #modeById}. */
    public static int modeId(RedstoneMode mode) {
        return switch (mode) {
            case IGNORE -> 0;
            case WITH_SIGNAL -> 1;
            case WITHOUT_SIGNAL -> 2;
            case PULSE -> 3;
        };
    }

    /** Lib's control underneath, for reading; change it only through this class, which keeps the link in step. */
    public RedstoneControl control() {
        return control;
    }

    /** The mode as set. */
    public RedstoneMode mode() {
        return control.mode();
    }

    /** What pulse mode does with an edge while another waits. */
    public PulseOverflow overflow() {
        return control.overflow();
    }

    /** Whether the device offers {@link RedstoneMode#PULSE}. */
    public boolean pulses() {
        return control.offersPulse();
    }

    /** The signal at the last reading. */
    public boolean powered() {
        return control.powered();
    }

    /**
     * The mode that applies now: {@link RedstoneMode#PULSE} acts as {@link RedstoneMode#IGNORE} while it does not
     * count.
     */
    public RedstoneMode effective() {
        RedstoneMode mode = control.mode();
        return mode == RedstoneMode.PULSE && !pulseCounts.getAsBoolean() ? RedstoneMode.IGNORE : mode;
    }

    /** Whether the device works only on counted edges now. */
    public boolean pulsing() {
        return effective() == RedstoneMode.PULSE;
    }

    /** Whether the mode keeps the device from working now. */
    public boolean inactive() {
        return switch (effective()) {
            case IGNORE, PULSE -> false;
            case WITH_SIGNAL -> !control.powered();
            case WITHOUT_SIGNAL -> control.powered();
        };
    }

    /**
     * Sets the mode ({@link RedstoneMode#PULSE} becomes {@link RedstoneMode#IGNORE} for a device without it), drops
     * waiting edges, saves and wakes the device. Returns whether it changed.
     */
    public boolean setMode(RedstoneMode next) {
        RedstoneMode checked = next == RedstoneMode.PULSE && !control.offersPulse() ? RedstoneMode.IGNORE : next;
        if (checked == control.mode()) {
            return false;
        }
        Level current = level;
        BlockPos at = pos;
        if (stale && current != null && at != null) {
            // Ignore mode skipped the updates: read now, without counting an edge.
            stale = false;
            control.start(current, at);
        }
        control.setMode(checked);
        apply();
        return true;
    }

    /** Sets the pulse overflow and saves; returns whether it changed (never on a device without pulse). */
    public boolean setOverflow(PulseOverflow next) {
        return control.setOverflow(next);
    }

    /** Takes the mode and overflow from a placed item or a load, keeping the reading, without saving or waking. */
    public void restore(RedstoneMode mode, PulseOverflow overflow) {
        loadValues(mode, overflow, control.powered());
        apply();
    }

    /** Reads the signal once as the device starts at {@code pos}; an edge here is not counted. */
    public void start(Level level, BlockPos pos) {
        this.level = level;
        this.pos = pos.immutable();
        stale = false;
        control.start(level, pos);
        apply();
    }

    /**
     * A neighbour changed: reads the signal at {@code pos}, counts a rising edge in pulse mode and applies the mode. In
     * ignore mode it only notes that the reading is old, so most devices pay nothing per update.
     */
    public void neighbourChanged(Level level, BlockPos pos) {
        if (control.mode() == RedstoneMode.IGNORE) {
            stale = true;
            return;
        }
        control.neighbourChanged(level, pos);
        if (!pulseCounts.getAsBoolean()) {
            dropPulses();
        }
        apply();
    }

    /** Whether a counted edge waits for an operation. */
    public boolean hasPulses() {
        return control.pendingPulses() > 0;
    }

    /**
     * Uses one counted edge for an operation and returns true, or false when none waits or pulse mode does not apply.
     * Call {@link #runEnded} once the operation is done, before the device's work returns.
     */
    public boolean tryStartRun() {
        return pulsing() && control.tryStartRun();
    }

    /** The operation {@link #tryStartRun} started is done; a queued edge wakes the device again. */
    public void runEnded() {
        control.runEnded();
    }

    /** Drops the counted edges that wait, for a device that cannot use them (an IO port without cells). */
    public void dropPulses() {
        if (control.mode() != RedstoneMode.PULSE) {
            return;
        }
        while (control.pendingPulses() > 0 && control.tryStartRun()) {
            control.runEnded();
        }
    }

    /** The device's own mode changed (a port into or out of storage mode): applies the mode again. */
    public void refresh() {
        if (!pulsing()) {
            dropPulses();
        }
        apply();
    }

    private void apply() {
        link.setRedstoneOff(inactive());
    }

    /** Puts the mode and the overflow into an item's components, unless they are the defaults. */
    public void write(DataComponentMap.Builder components) {
        if (control.mode() != RedstoneMode.IGNORE) {
            components.set(ModDataComponents.REDSTONE_MODE.get(), control.mode());
        }
        if (control.overflow() != PulseOverflow.DROP) {
            components.set(ModDataComponents.REDSTONE_OVERFLOW.get(), control.overflow());
        }
    }

    /** Sets the mode and the overflow an item's components name, saving and waking (a settings paste). */
    public void read(DataComponentHolder components) {
        setMode(mode(components));
        setOverflow(overflow(components));
    }

    /** {@link #restore} from an item's components. */
    public void restore(DataComponentHolder components) {
        restore(mode(components), overflow(components));
    }

    /** The mode an item's components name; {@link RedstoneMode#IGNORE} when they name none. */
    public static RedstoneMode mode(DataComponentHolder components) {
        return components.getOrDefault(ModDataComponents.REDSTONE_MODE.get(), RedstoneMode.IGNORE);
    }

    /** The overflow an item's components name; {@link PulseOverflow#DROP} when they name none. */
    public static PulseOverflow overflow(DataComponentHolder components) {
        return components.getOrDefault(ModDataComponents.REDSTONE_OVERFLOW.get(), PulseOverflow.DROP);
    }

    /** Writes Lib's control, unless all of it is the default. */
    public void save(ValueOutput output) {
        if (control.mode() != RedstoneMode.IGNORE || control.overflow() != PulseOverflow.DROP || control.powered()
                || control.pendingPulses() > 0 || control.pulseRunning()) {
            control.save(SaveViews.output(output.child(CONTROL)));
        }
    }

    /** Reads what {@link #save} wrote, or the keys of Storage 0.15 and earlier, without saving or waking. */
    public void load(ValueInput input) {
        Optional<ValueInput> saved = input.child(CONTROL);
        if (saved.isPresent()) {
            control.load(SaveViews.input(saved.get()));
        } else {
            loadValues(modeById(Nbt.getIntOr(input, LEGACY_MODE, 0)), PulseOverflow.DROP,
                    Nbt.getBooleanOr(input, LEGACY_POWERED, false));
        }
        apply();
    }

    /**
     * Sets the values through Lib's {@code load}, which neither saves nor wakes and leaves no edge waiting. The keys
     * are those {@link RedstoneControl#save} writes; being saved data, they do not change.
     */
    private void loadValues(RedstoneMode mode, PulseOverflow overflow, boolean powered) {
        CompoundTag tag = new CompoundTag();
        tag.putString("mode", mode.serializedName());
        tag.putString("overflow", overflow.serializedName());
        tag.putBoolean("powered", powered);
        control.load(SaveViews.input(TagValueInput.create(ProblemReporter.DISCARDING, RegistryAccess.EMPTY, tag)));
    }
}
