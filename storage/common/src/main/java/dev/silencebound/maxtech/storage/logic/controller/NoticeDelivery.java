package dev.silencebound.maxtech.storage.logic.controller;

import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.logic.nodes.ActionHost;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Sends a notify node's toast and chat channels (M7L) to the online players of the controller owner's team
 * ({@link TeamBudget#team}). Unowned controllers send nothing. GameTests swap the sender to see who would get what,
 * since a mock player's connection cannot take Storage's payloads. Server thread.
 */
public final class NoticeDelivery {
    /** Where a toast or chat line goes. */
    public interface Sender {
        void toast(ServerPlayer player, LogicNoticePayload payload);

        void chat(ServerPlayer player, Component line);

        /** An alert's sound, for this player only. */
        default void sound(ServerPlayer player) {
        }
    }

    /** Players without a connection (fake players) are skipped. */
    private static final Sender NETWORK = new Sender() {
        @Override
        public void toast(ServerPlayer player, LogicNoticePayload payload) {
            if (player.connection != null) {
                Platform.get().network().sendToPlayer(player, payload);
            }
        }

        @Override
        public void chat(ServerPlayer player, Component line) {
            if (player.connection != null) {
                player.sendSystemMessage(line);
            }
        }

        @Override
        public void sound(ServerPlayer player) {
            if (player.connection != null) {
                player.playNotifySound(ALERT_SOUND, SoundSource.BLOCKS, 1.0F, 1.0F);
            }
        }
    };
    /** What an alert sounds like: a note block's bell, heard only by the players it is for. */
    static final SoundEvent ALERT_SOUND = SoundEvents.NOTE_BLOCK_BELL.value();
    private static Sender sender = NETWORK;

    private NoticeDelivery() {
    }

    /** Sends through {@code replacement}, or through the network again with null (tests). */
    public static void setSender(@Nullable Sender replacement) {
        sender = replacement == null ? NETWORK : replacement;
    }

    /**
     * Sends {@code text} as a toast and/or a chat line, as {@code channels} asks, to every online player on the team of
     * {@code device}'s owner. Returns the players reached.
     */
    static int deliver(ServerLevel level, NetworkDevice device, String text, int channels) {
        boolean toast = (channels & ActionHost.CHANNEL_TOAST) != 0;
        boolean chat = (channels & ActionHost.CHANNEL_CHAT) != 0;
        if (!toast && !chat) {
            return 0;
        }
        UUID team = TeamBudget.team(level, device);
        if (team.equals(TeamBudget.UNOWNED)) {
            return 0;
        }
        int reached = 0;
        List<ServerPlayer> players = level.getServer().getPlayerList().getPlayers();
        for (int i = 0; i < players.size(); i++) {
            ServerPlayer player = players.get(i);
            if (!team.equals(TeamBudget.team(level, OwnerRecord.of(player)))) {
                continue;
            }
            reached++;
            if (toast) {
                sender.toast(player, new LogicNoticePayload(text));
            }
            if (chat) {
                sender.chat(player, Component.translatable(ControllerTexts.CHAT, text));
            }
        }
        return reached;
    }

    /**
     * Sends an alert: a sound and a toast to the players on the team of {@code device}'s owner who are in {@code level}
     * within {@code radius} blocks of {@code at}, and a chat line to every online player of that team. Unowned
     * controllers send nothing. Returns the players reached.
     */
    static int alert(ServerLevel level, NetworkDevice device, BlockPos at, String text, boolean sound, boolean toast,
            boolean chat, int radius) {
        UUID team = TeamBudget.team(level, device);
        if (team.equals(TeamBudget.UNOWNED)) {
            return 0;
        }
        double reach = (double) radius * radius;
        int reached = 0;
        List<ServerPlayer> players = level.getServer().getPlayerList().getPlayers();
        for (int i = 0; i < players.size(); i++) {
            ServerPlayer player = players.get(i);
            if (!team.equals(TeamBudget.team(level, OwnerRecord.of(player)))) {
                continue;
            }
            boolean near = player.level().dimension().equals(level.dimension())
                    && player.distanceToSqr(Vec3.atCenterOf(at)) <= reach;
            if (!near && !chat) {
                continue;
            }
            reached++;
            if (near && sound) {
                sender.sound(player);
            }
            if (near && toast) {
                sender.toast(player, new LogicNoticePayload(text, true));
            }
            if (chat) {
                sender.chat(player, Component.translatable(ControllerTexts.ALERT_CHAT, text));
            }
        }
        return reached;
    }
}
