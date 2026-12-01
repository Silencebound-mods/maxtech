package dev.silencebound.maxtech.lib.api.research;

import java.util.List;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Sends {@link UnlockSnapshot}s on the events that change them; never per tick. Server thread. */
final class ResearchSync {
    private ResearchSync() {
    }

    /** {@code team}'s completed set changed: sends the new snapshot to its members online. */
    // The live data is bound to the server it was loaded for.
    @SuppressWarnings("ReferenceEquality")
    static void changed(ResearchState team) {
        TreeSpec.Live live = team.tree().live();
        MinecraftServer server = live == null ? null : live.server();
        if (live == null || server == null || live.data() != team.data()) {
            return;
        }
        UnlockSnapshot snapshot = null;
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        for (int i = 0; i < players.size(); i++) {
            ServerPlayer player = players.get(i);
            if (team.data().stateOf(player.getUUID()) == team) {
                if (snapshot == null) {
                    snapshot = UnlockSnapshot.of(team);
                }
                send(player, snapshot);
            }
        }
    }

    /** Sends {@code player} the snapshot of their team in every tree (login, team change). */
    static void sendAll(MinecraftServer server, ServerPlayer player) {
        for (TreeSpec tree : ResearchTrees.all()) {
            send(player, UnlockSnapshot.of(ResearchTrees.data(server, tree).stateOf(player.getUUID())));
        }
    }

    /** Sends every online player their snapshot of {@code tree} (its mode changed). */
    static void sendTree(MinecraftServer server, TreeSpec tree) {
        ResearchData data = ResearchTrees.data(server, tree);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            send(player, UnlockSnapshot.of(data.stateOf(player.getUUID())));
        }
    }

    static void send(ServerPlayer player, CustomPacketPayload snapshot) {
        // A player a GameTest built without joining has no connection to send to.
        if (player.connection != null) {
            ResearchTrees.send(player, snapshot);
        }
    }
}
