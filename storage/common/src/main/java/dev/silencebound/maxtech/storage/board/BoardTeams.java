package dev.silencebound.maxtech.storage.board;

import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.research.LegacyImport;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.display.task.TaskBoardData;
import dev.silencebound.maxtech.storage.logic.controller.TeamBudget;
import dev.silencebound.maxtech.storage.research.LegacyResearchImport;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

/**
 * The team whose request boards and task boards an owner sees: the owner's Lib team. Before research moved to Lib
 * (Storage 0.13 and earlier) boards were keyed by the owner's research team, whose id was its anchor player; the first
 * time an owner's team is asked in a server run, the boards still under the anchor the old research save gave the owner
 * (the team listing them as a member, else the team anchored on them) move to the owner's Lib team. The old save is
 * read once per server start; boards already moved are not under the anchor any more, so nothing moves twice. Server
 * thread.
 */
public final class BoardTeams {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Each player's anchor in the old research save, until their boards were looked at in this run. */
    private static final Object2ObjectOpenHashMap<UUID, UUID> ANCHORS = new Object2ObjectOpenHashMap<>();

    private BoardTeams() {
    }

    /** Reads the old anchors when a server starts and forgets them when it stops; once, at mod construction. */
    static void init() {
        Platform.get().lifecycle().onServerStarting(BoardTeams::load);
        Platform.get().lifecycle().onServerStopped(server -> ANCHORS.clear());
    }

    private static void load(MinecraftServer server) {
        ANCHORS.clear();
        List<LegacyImport.Team> teams;
        try {
            teams = LegacyResearchImport.load(server);
        } catch (RuntimeException e) {
            LOGGER.error("Could not read the old research teams; boards stay under their old team ids", e);
            return;
        }
        remember(teams);
    }

    /** Remembers each player's old anchor as the old save decided it: the team listing them, else theirs. */
    static void remember(List<LegacyImport.Team> teams) {
        ANCHORS.clear();
        for (LegacyImport.Team team : teams) {
            for (UUID member : team.members()) {
                if (!member.equals(team.anchor())) {
                    ANCHORS.put(member, team.anchor());
                }
            }
        }
        for (LegacyImport.Team team : teams) {
            ANCHORS.putIfAbsent(team.anchor(), team.anchor());
        }
    }

    /**
     * The team whose boards {@code owner} sees: their Lib team, after moving their boards from their old research
     * team's id the first time; the nil UUID for no owner.
     */
    public static UUID team(MinecraftServer server, OwnerRecord owner) {
        if (!owner.isOwned()) {
            return Util.NIL_UUID;
        }
        UUID team = TeamBudget.teamOf(owner.owner());
        if (!ANCHORS.isEmpty()) {
            UUID anchor = ANCHORS.remove(owner.owner());
            if (anchor != null) {
                BoardData.get(server).moveTeam(anchor, team);
                TaskBoardData.get(server).moveTeam("t/" + anchor + "/", "t/" + team + "/");
            }
        }
        return team;
    }
}
