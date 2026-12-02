package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.research.LegacyImport;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.api.team.Teams;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.board.BoardData;
import dev.silencebound.maxtech.storage.board.BoardTeams;
import dev.silencebound.maxtech.storage.display.task.Task;
import dev.silencebound.maxtech.storage.display.task.TaskBoardData;
import dev.silencebound.maxtech.storage.display.task.TaskGoal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Request boards and task boards keyed by an old research anchor (Storage 0.13 and earlier) move to the Lib team of the
 * anchor, or of a member sharing the anchor's Lib team, once per world; a former member on another team leaves them to
 * the anchor, and a task board whose name the new team uses stays where it was. Each test runs in one tick, so the old
 * anchors it gives {@link BoardTeams} are its own while it runs.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class BoardTeamsGameTests {
    private static final List<String> NAMES = new ArrayList<>();

    static {
        test("board_teams_shared_team_moves", BoardTeamsGameTests::sharedTeamMoves);
        test("board_teams_other_team_keeps", BoardTeamsGameTests::otherTeamKeeps);
        test("board_teams_joins_later", BoardTeamsGameTests::joinsLater);
        test("board_teams_move_once", BoardTeamsGameTests::moveOnce);
        test("board_teams_task_board_clash", BoardTeamsGameTests::taskBoardClash);
    }

    private BoardTeamsGameTests() {
    }

    private static void test(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("board_teams"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 100);
        }
    }

    /** An old save holding one team anchored on {@code anchor} with {@code member}. */
    private static void oldSave(UUID anchor, UUID member) {
        BoardTeams.remember(List
                .of(new LegacyImport.Team(anchor, 0, Set.of(anchor, member), List.of(), Map.of(), 0, 0, 0, Map.of())));
    }

    private static OwnerRecord owner(UUID player) {
        return new OwnerRecord(player, "board_teams", List.of(), true);
    }

    private static String board(UUID team, String name) {
        return "t/" + team + "/" + name;
    }

    private static void post(MinecraftServer server, UUID team) {
        BoardData.get(server).post(team, team, "board_teams", new ItemStack(Items.IRON_INGOT), 4, 16);
    }

    /** A member looked up first on the anchor's Lib team brings the anchor's boards to that team. */
    private static void sharedTeamMoves(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        UUID anchor = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        UUID shared = UUID.randomUUID();
        BoardData boards = BoardData.get(server);
        TaskBoardData tasks = TaskBoardData.get(server);
        post(server, anchor);
        tasks.add(board(anchor, "main"), "main", "old task", TaskGoal.HAND);
        FakeTeams.join(anchor, shared);
        FakeTeams.join(member, shared);
        try {
            oldSave(anchor, member);
            helper.assertValueEqual(BoardTeams.team(server, owner(member)), shared, "the member's Lib team");
            helper.assertValueEqual(boards.requests(anchor).size(), 0, "nothing left under the anchor");
            helper.assertValueEqual(boards.requests(shared).size(), 1, "the request moved");
            helper.assertValueEqual(boards.requests(shared).getFirst().team(), shared, "and names its new team");
            helper.assertValueEqual(tasks.tasks(board(shared, "main")).size(), 1, "the task board moved");
            helper.assertValueEqual(tasks.tasks(board(anchor, "main")).size(), 0, "under the old key no more");
            helper.assertTrue(boards.movedFrom(anchor), "the move is recorded");
            helper.assertValueEqual(BoardTeams.team(server, owner(anchor)), shared, "the anchor's Lib team");
            helper.assertValueEqual(boards.requests(shared).size(), 1, "still once");
        } finally {
            FakeTeams.leave(anchor);
            FakeTeams.leave(member);
            BoardTeams.remember(List.of());
        }
        helper.succeed();
    }

    /** A former member now on another Lib team takes nothing; the anchor keeps their boards. */
    private static void otherTeamKeeps(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        UUID anchor = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        UUID anchorTeam = Teams.soloTeam(anchor);
        UUID memberTeam = Teams.soloTeam(member);
        BoardData boards = BoardData.get(server);
        TaskBoardData tasks = TaskBoardData.get(server);
        post(server, anchor);
        tasks.add(board(anchor, "main"), "main", "old task", TaskGoal.HAND);
        try {
            oldSave(anchor, member);
            helper.assertValueEqual(BoardTeams.team(server, owner(member)), memberTeam, "the member is alone");
            helper.assertValueEqual(boards.requests(memberTeam).size(), 0, "the member took no request");
            helper.assertValueEqual(tasks.tasks(board(memberTeam, "main")).size(), 0, "nor a task board");
            helper.assertValueEqual(boards.requests(anchor).size(), 1, "the request waits for the anchor");
            helper.assertFalse(boards.movedFrom(anchor), "nothing recorded");
            helper.assertValueEqual(BoardTeams.team(server, owner(anchor)), anchorTeam, "the anchor is alone");
            helper.assertValueEqual(boards.requests(anchorTeam).size(), 1, "the anchor keeps the request");
            helper.assertValueEqual(tasks.tasks(board(anchorTeam, "main")).size(), 1, "and the task board");
        } finally {
            BoardTeams.remember(List.of());
        }
        helper.succeed();
    }

    /** A former member looked up on another team takes nothing, but moves the boards on joining the anchor's team. */
    private static void joinsLater(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        UUID anchor = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        UUID shared = UUID.randomUUID();
        BoardData boards = BoardData.get(server);
        post(server, anchor);
        FakeTeams.join(anchor, shared);
        try {
            oldSave(anchor, member);
            helper.assertValueEqual(BoardTeams.team(server, owner(member)), Teams.soloTeam(member), "alone first");
            helper.assertValueEqual(boards.requests(anchor).size(), 1, "the request waits for the anchor");
            FakeTeams.join(member, shared);
            helper.assertValueEqual(BoardTeams.team(server, owner(member)), shared, "now on the anchor's team");
            helper.assertValueEqual(boards.requests(anchor).size(), 0, "nothing left under the anchor");
            helper.assertValueEqual(boards.requests(shared).size(), 1, "the request moved on joining");
            helper.assertTrue(boards.movedFrom(anchor), "the move is recorded");
        } finally {
            FakeTeams.leave(anchor);
            FakeTeams.leave(member);
            BoardTeams.remember(List.of());
        }
        helper.succeed();
    }

    /**
     * A move runs once per world: a task board left under the old key because its name clashed stays there after a
     * restart (the old save read again), even when the clash is gone by then; the record survives a save.
     */
    private static void moveOnce(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        UUID anchor = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        UUID shared = UUID.randomUUID();
        BoardData boards = BoardData.get(server);
        TaskBoardData tasks = TaskBoardData.get(server);
        tasks.add(board(shared, "main"), "main", "theirs", TaskGoal.HAND);
        tasks.add(board(anchor, "main"), "main", "old task", TaskGoal.HAND);
        FakeTeams.join(anchor, shared);
        FakeTeams.join(member, shared);
        try {
            oldSave(anchor, member);
            helper.assertValueEqual(BoardTeams.team(server, owner(anchor)), shared, "the anchor's Lib team");
            helper.assertTrue(boards.movedFrom(anchor), "the move is recorded");
            helper.assertValueEqual(tasks.tasks(board(anchor, "main")).size(), 1, "the clashing board stayed");
            RegistryOps<Tag> ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            BoardData loaded = BoardData.CODEC.parse(ops, BoardData.CODEC.encodeStart(ops, boards).getOrThrow())
                    .getOrThrow();
            helper.assertTrue(loaded.movedFrom(anchor), "the record is saved");

            // The team's own board is done and goes; then the server restarts and the member is looked up.
            tasks.remove(board(shared, "main"), tasks.tasks(board(shared, "main")).getFirst().id());
            oldSave(anchor, member);
            helper.assertValueEqual(BoardTeams.team(server, owner(member)), shared, "the member's Lib team");
            helper.assertValueEqual(tasks.tasks(board(anchor, "main")).size(), 1, "nothing moved a second time");
            helper.assertValueEqual(tasks.tasks(board(shared, "main")).size(), 0, "the team has no main board");
        } finally {
            FakeTeams.leave(anchor);
            FakeTeams.leave(member);
            BoardTeams.remember(List.of());
        }
        helper.succeed();
    }

    /** A task board whose name the new team uses stays under the old key with its tasks; the others move. */
    private static void taskBoardClash(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        UUID anchor = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        UUID shared = UUID.randomUUID();
        TaskBoardData tasks = TaskBoardData.get(server);
        tasks.add(board(shared, "main"), "main", "theirs", TaskGoal.HAND);
        tasks.add(board(anchor, "main"), "main", "old task", TaskGoal.HAND);
        tasks.add(board(anchor, "extra"), "extra", "old extra", TaskGoal.HAND);
        FakeTeams.join(anchor, shared);
        FakeTeams.join(other, shared);
        try {
            oldSave(anchor, other);
            helper.assertValueEqual(BoardTeams.team(server, owner(anchor)), shared, "the anchor's Lib team");
            List<Task> theirs = tasks.tasks(board(shared, "main"));
            helper.assertValueEqual(theirs.size(), 1, "the team's own board is untouched");
            helper.assertValueEqual(theirs.getFirst().name(), "theirs", "with its own task");
            List<Task> kept = tasks.tasks(board(anchor, "main"));
            helper.assertValueEqual(kept.size(), 1, "the clashing board stays under the old key");
            helper.assertValueEqual(kept.getFirst().name(), "old task", "with its task");
            helper.assertValueEqual(tasks.tasks(board(shared, "extra")).size(), 1, "the other board moved");
            helper.assertValueEqual(tasks.tasks(board(anchor, "extra")).size(), 0, "and left the old key");
        } finally {
            FakeTeams.leave(anchor);
            FakeTeams.leave(other);
            BoardTeams.remember(List.of());
        }
        helper.succeed();
    }
}
