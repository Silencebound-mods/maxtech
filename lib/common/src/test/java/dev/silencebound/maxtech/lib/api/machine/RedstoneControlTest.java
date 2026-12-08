package dev.silencebound.maxtech.lib.api.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.save.SaveInput;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.lib.shim.saving.ProblemReporter;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

/** {@link RedstoneControl#save} and {@link RedstoneControl#load}: round trips and the clamping of saved edges. */
class RedstoneControlTest {
    private static final HolderLookup.Provider LOOKUP = HolderLookup.Provider.create(Stream.empty());

    private static SaveInput input(CompoundTag tag) {
        return SaveViews.input(TagValueInput.create(ProblemReporter.DISCARDING, LOOKUP, tag));
    }

    private static CompoundTag saved(String mode, String overflow, int pulses, boolean running) {
        CompoundTag tag = new CompoundTag();
        tag.putString("mode", mode);
        tag.putString("overflow", overflow);
        tag.putInt("pulses", pulses);
        tag.putBoolean("running", running);
        return tag;
    }

    private static RedstoneControl loaded(boolean pulses, CompoundTag tag) {
        RedstoneControl control = new RedstoneControl(() -> {
        }, () -> {
        }, pulses);
        control.load(input(tag));
        return control;
    }

    @Test
    void queueKeepsAtMostMaxQueued() {
        RedstoneControl control = loaded(true, saved("pulse", "queue", 500, false));
        assertEquals(RedstoneControl.MAX_QUEUED, control.pendingPulses());
        assertEquals(10, loaded(true, saved("pulse", "queue", 10, true)).pendingPulses());
        assertEquals(0, loaded(true, saved("pulse", "queue", -3, false)).pendingPulses(), "negative counts as none");
    }

    @Test
    void dropKeepsOneEdgeOrNoneWhileRunning() {
        assertEquals(1, loaded(true, saved("pulse", "drop", 7, false)).pendingPulses());
        RedstoneControl running = loaded(true, saved("pulse", "drop", 7, true));
        assertEquals(0, running.pendingPulses());
        assertTrue(running.pulseRunning());
    }

    @Test
    void edgesAndRunningOnlyInPulseMode() {
        RedstoneControl control = loaded(true, saved("with_signal", "queue", 9, true));
        assertEquals(RedstoneMode.WITH_SIGNAL, control.mode());
        assertEquals(0, control.pendingPulses());
        assertFalse(control.pulseRunning());
        RedstoneControl noPulse = loaded(false, saved("pulse", "queue", 9, true));
        assertEquals(RedstoneMode.IGNORE, noPulse.mode(), "a control without pulse loads it as ignore");
        assertEquals(0, noPulse.pendingPulses());
        assertFalse(noPulse.pulseRunning());
    }

    @Test
    void saveAndLoadRoundTrip() {
        RedstoneControl first = loaded(true, saved("pulse", "queue", 5, true));
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, LOOKUP);
        first.save(SaveViews.output(out));
        RedstoneControl second = loaded(true, out.buildResult());
        assertEquals(RedstoneMode.PULSE, second.mode());
        assertEquals(PulseOverflow.QUEUE, second.overflow());
        assertEquals(5, second.pendingPulses());
        assertTrue(second.pulseRunning());
        TagValueOutput empty = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, LOOKUP);
        loaded(true, new CompoundTag()).save(SaveViews.output(empty));
        assertTrue(empty.buildResult().isEmpty(), "defaults are left out");
    }
}
