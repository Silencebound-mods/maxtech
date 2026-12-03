package dev.silencebound.maxtech.storage.crafting.job;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * What a run knows of its network survives a save, so a split right after a restart still moves the job's origin
 * ({@link JobDriver#anchor}) instead of pausing it; a run saved before these hints loads as if it never ran.
 */
class JobRunSaveTest {
    @Test
    void networkHintsSurviveASave() {
        JobRun run = new JobRun(UUID.randomUUID(), 11L, 2, 0, 0);
        run.cpuLocal = true;
        run.controllerAt = 22L;
        run.leftAt = 33L;
        run.origin = 44L;
        JsonElement saved = JobRun.CODEC.encodeStart(JsonOps.INSTANCE, run).getOrThrow();
        JobRun loaded = JobRun.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
        assertTrue(loaded.cpuLocal, "the CPU was on the job's network");
        assertEquals(22L, loaded.controllerAt, "the controller's node");
        assertEquals(33L, loaded.leftAt, "the piece the origin left");
        assertEquals(44L, loaded.origin(), "the moved origin");
    }

    @Test
    void oldRunsLoadWithoutHints() {
        JobRun run = new JobRun(UUID.randomUUID(), 11L, 1, 0, 0);
        run.cpuLocal = true;
        run.controllerAt = 22L;
        run.leftAt = 33L;
        JsonObject saved = JobRun.CODEC.encodeStart(JsonOps.INSTANCE, run).getOrThrow().getAsJsonObject();
        saved.remove("cpu_local");
        saved.remove("controller_at");
        saved.remove("left_at");
        JobRun loaded = JobRun.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
        assertFalse(loaded.cpuLocal, "unknown until the first run");
        assertEquals(JobRun.NO_NODE, loaded.controllerAt, "no controller known");
        assertEquals(JobRun.NO_NODE, loaded.leftAt, "no piece left");
    }
}
