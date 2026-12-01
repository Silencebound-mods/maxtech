package dev.silencebound.maxtech.lib.research;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.net.Payloads;
import dev.silencebound.maxtech.lib.api.research.ResearchView;
import dev.silencebound.maxtech.lib.api.research.UnlockSnapshot;
import dev.silencebound.maxtech.lib.api.research.UnlockSnapshots;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** Registers research's two server-to-client payloads; their handlers run on the client's main thread. */
public final class ResearchPayloads {
    private ResearchPayloads() {
    }

    /** Called once from {@link MaxtechLib#init}, after the payload backend is set. */
    public static void register() {
        Payloads.registerToClient(MaxtechLib.MOD_ID, ResearchView.TYPE, ResearchView.STREAM_CODEC,
                ResearchPayloads::view);
        Payloads.registerToClient(MaxtechLib.MOD_ID, UnlockSnapshot.TYPE, UnlockSnapshot.STREAM_CODEC,
                (snapshot, player) -> UnlockSnapshots.accept(snapshot, player.level().registryAccess()));
    }

    /** Hands {@code view} to the open menu it was sent for; a view for a menu closed meanwhile is dropped. */
    static void view(ResearchView view, Player player) {
        AbstractContainerMenu menu = player.containerMenu;
        if (menu.containerId == view.containerId() && menu instanceof ResearchView.Receiver receiver) {
            receiver.accept(view);
        }
    }
}
