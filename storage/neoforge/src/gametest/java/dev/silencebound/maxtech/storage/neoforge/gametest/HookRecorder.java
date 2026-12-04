package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.hooks.CraftingHooks;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * A {@link CraftingHooks} listener for GameTests, standing in for KubeJS: records each call as a line and refuses jobs
 * or book changes when told to. The test environment removes it in teardown.
 */
final class HookRecorder implements CraftingHooks.Listener {
    final List<String> calls = new ArrayList<>();
    final List<UUID> teams = new ArrayList<>();
    boolean refuseJobs;
    boolean refuseBook;

    /** Installs a new recorder and returns it. */
    static HookRecorder install() {
        HookRecorder recorder = new HookRecorder();
        CraftingHooks.setListener(recorder);
        return recorder;
    }

    @Override
    public boolean jobStarting(ServerLevel level, CraftingJob job, UUID team) {
        calls.add("start " + job.id());
        teams.add(team);
        return !refuseJobs;
    }

    @Override
    public void jobFinished(ServerLevel level, CraftingJob job, JobState state, UUID team) {
        calls.add(state.getSerializedName() + " " + job.id());
        teams.add(team);
    }

    @Override
    public void jobCancelled(ServerLevel level, CraftingJob job, @Nullable UUID by, UUID team) {
        calls.add("cancelled " + job.id() + " by " + by);
        teams.add(team);
    }

    @Override
    public boolean bookChanging(ServerLevel level, UUID library, CraftingHooks.BookChange change, Recipe recipe,
            UUID team) {
        calls.add(change.id() + " " + recipe.id());
        teams.add(team);
        return !refuseBook;
    }
}
