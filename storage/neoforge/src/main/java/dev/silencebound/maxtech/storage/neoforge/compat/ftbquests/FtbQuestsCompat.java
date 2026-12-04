package dev.silencebound.maxtech.storage.neoforge.compat.ftbquests;

import dev.ftb.mods.ftblibrary.icon.ItemIcon;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.reward.RewardType;
import dev.ftb.mods.ftbquests.quest.reward.RewardTypes;
import dev.ftb.mods.ftbquests.quest.task.TaskType;
import dev.ftb.mods.ftbquests.quest.task.TaskTypes;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchTrees;
import dev.silencebound.maxtech.lib.api.research.TreeSpec;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.team.Teams;
import dev.silencebound.maxtech.storage.quest.QuestProgress;
import dev.silencebound.maxtech.storage.research.ResearchContent;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * FTB Quests compat (installed only when {@code ftbquests} is loaded): task types "have N of X in your team's networks"
 * ({@link NetworkStockTask}) and "finish research X" ({@link ResearchTask}), and the reward "grant research X"
 * ({@link ResearchReward}). FTB Quests keeps progress per FTB team; Storage and Lib per Lib team, which with FTB Teams
 * installed is the FTB party, or a player's own team ({@link Teams#soloTeam}) for a player in no party. No link is
 * stored: each quest team maps to its Lib team when asked. Server thread.
 */
public final class FtbQuestsCompat {
    private static @Nullable TaskType networkTask;
    private static @Nullable TaskType researchTask;
    private static @Nullable RewardType researchReward;

    private FtbQuestsCompat() {
    }

    /** Registers the task and reward types and hands Storage's quest events to the tasks; mod construction. */
    public static void install() {
        networkTask = TaskTypes.register(FtbQuestsLang.NETWORK_TASK, NetworkStockTask::new,
                () -> ItemIcon.getItemIcon(Items.CHEST));
        researchTask = TaskTypes.register(FtbQuestsLang.RESEARCH_TASK, ResearchTask::new,
                () -> ItemIcon.getItemIcon(ResearchContent.TERMINAL.item().get()));
        researchReward = RewardTypes.register(FtbQuestsLang.RESEARCH_REWARD, ResearchReward::new,
                () -> ItemIcon.getItemIcon(ResearchContent.TERMINAL.item().get()));
        QuestProgress.setSink(new Sink());
    }

    static TaskType networkTask() {
        return registered(networkTask);
    }

    static TaskType researchTask() {
        return registered(researchTask);
    }

    static RewardType researchReward() {
        return registered(researchReward);
    }

    private static <T> T registered(@Nullable T type) {
        if (type == null) {
            throw new IllegalStateException("MaxTech Storage's FTB Quests types are not registered");
        }
        return type;
    }

    /**
     * The Lib team of quest team {@code data}: the FTB party's id, or the solo team of the player whose own FTB team it
     * is (an FTB player team's id is the player's UUID).
     */
    static UUID libTeam(TeamData data) {
        UUID id = data.getTeamId();
        FTBTeamsAPI.API api = FTBTeamsAPI.api();
        if (api.isManagerLoaded()) {
            Optional<Team> team = api.getManager().getTeamByID(id);
            if (team.isPresent() && !team.get().isPlayerTeam()) {
                return id;
            }
        }
        return Teams.soloTeam(id);
    }

    /** The tree that has research entry {@code id}, and the entry; empty when no tree has it. */
    private static Optional<TreeSpec> treeOf(MinecraftServer server, ResourceLocation id) {
        for (TreeSpec tree : ResearchTrees.all()) {
            if (Research.data(server, tree).index().entry(id).isPresent()) {
                return Optional.of(tree);
            }
        }
        return Optional.empty();
    }

    /** Whether {@code player}'s Lib team has completed research entry {@code id}. */
    static boolean researchDone(MinecraftServer server, ServerPlayer player, ResourceLocation id) {
        Optional<TreeSpec> tree = treeOf(server, id);
        if (tree.isEmpty()) {
            return false;
        }
        ResearchState team = Research.team(server, tree.get(), player.getUUID());
        Optional<ResearchTree.Entry> entry = team.data().index().entry(id);
        return entry.isPresent() && Research.isComplete(team, entry.get());
    }

    /** Completes research entry {@code id} for {@code player}'s Lib team; whether it is complete now. */
    static boolean grant(MinecraftServer server, ServerPlayer player, ResourceLocation id) {
        Optional<TreeSpec> tree = treeOf(server, id);
        if (tree.isEmpty()) {
            return false;
        }
        Research.Result result = Research.grant(Research.team(server, tree.get(), player.getUUID()), id);
        return result == Research.Result.DONE || result == Research.Result.ALREADY_COMPLETE;
    }

    /** Passes Storage's stock marks and Lib's research completions to the tasks of the matching quest teams. */
    private static final class Sink implements QuestProgress.Sink {
        @Override
        public void stockChanged(MinecraftServer server, UUID team, StoredKey<?> key, long total) {
            ServerQuestFile file = ServerQuestFile.INSTANCE;
            if (file == null) {
                return;
            }
            List<NetworkStockTask> tasks = file.collect(NetworkStockTask.class, task -> key.equals(task.key()));
            if (tasks.isEmpty()) {
                return;
            }
            for (TeamData data : file.getAllTeamData()) {
                if (team.equals(libTeam(data))) {
                    for (NetworkStockTask task : tasks) {
                        task.update(data, total);
                    }
                }
            }
        }

        @Override
        public void researchCompleted(UUID team, ResourceLocation tree, ResourceLocation entry) {
            ServerQuestFile file = ServerQuestFile.INSTANCE;
            if (file == null) {
                return;
            }
            List<ResearchTask> tasks = file.collect(ResearchTask.class, task -> entry.equals(task.entry()));
            if (tasks.isEmpty()) {
                return;
            }
            for (TeamData data : file.getAllTeamData()) {
                if (team.equals(libTeam(data))) {
                    for (ResearchTask task : tasks) {
                        task.complete(data);
                    }
                }
            }
        }
    }
}
