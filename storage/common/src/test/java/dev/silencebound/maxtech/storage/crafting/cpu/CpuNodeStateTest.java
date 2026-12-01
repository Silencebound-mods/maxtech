package dev.silencebound.maxtech.storage.crafting.cpu;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The state chips of a CPU's progress view and the worst state a folded node shows. */
class CpuNodeStateTest {
    @Test
    void states() {
        assertEquals(CpuNodeState.DONE, CpuNodeState.of(4, 0, 0, true), "done beats a stale stuck report");
        assertEquals(CpuNodeState.WAITING, CpuNodeState.of(4, 2, 1, true));
        assertEquals(CpuNodeState.RUNNING, CpuNodeState.of(4, 2, 1, false));
        assertEquals(CpuNodeState.QUEUED, CpuNodeState.of(4, 4, 0, false));
        assertEquals(CpuNodeState.QUEUED, CpuNodeState.of(4, -1, 0, false), "before progress arrived");
        assertEquals(CpuNodeState.STORED, CpuNodeState.of(0, 0, 0, false), "a leaf from storage");
        assertEquals(CpuNodeState.WAITING, CpuNodeState.of(0, 0, 0, true), "a missing leaf");
    }

    @Test
    void foldedShowsTheWorst() {
        assertEquals(CpuNodeState.WAITING, CpuNodeState.DONE.worse(CpuNodeState.WAITING));
        assertEquals(CpuNodeState.RUNNING, CpuNodeState.RUNNING.worse(CpuNodeState.QUEUED));
        assertEquals(CpuNodeState.QUEUED, CpuNodeState.STORED.worse(CpuNodeState.QUEUED));
        assertEquals(CpuNodeState.DONE, CpuNodeState.DONE.worse(CpuNodeState.STORED));
    }
}
