package dev.silencebound.maxtech.storage.research;

import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

/**
 * The research check other Storage code calls (PRD 7.2, Research), on Lib's gates ({@link StorageResearch#gate}).
 * {@code unlock} is a node id or an unlock id a node lists (the ones Storage checks are in {@link ResearchGates}); an
 * id no loaded node grants is unlocked. Research is shared per Lib team. At the {@code off} preset everything is
 * unlocked. Kept for one minor (owner decision 2026-12-01); new code takes a
 * {@link dev.silencebound.maxtech.lib.api.research.Gate} once and keeps it.
 */
public final class ResearchUnlocks {
    private ResearchUnlocks() {
    }

    /**
     * Whether {@code player}'s team has {@code unlock}. Authoritative on the server; on the client it answers true, so
     * client-side predictions (slot placement) never refuse what the server allows.
     */
    public static boolean isUnlocked(Player player, ResourceLocation unlock) {
        return StorageResearch.gate(unlock).test(player);
    }

    /**
     * Whether the team of {@code owner} (a machine's or network's owner) has {@code unlock}. Unowned things, placed by
     * a machine, a command or a structure, are unlocked, as they were before research moved to Lib. Server thread.
     */
    public static boolean isUnlocked(ServerLevel level, OwnerRecord owner, ResourceLocation unlock) {
        return !owner.isOwned() || StorageResearch.gate(unlock).test(level, owner);
    }

    /** Whether {@code team} has {@code unlock}. Server thread. */
    public static boolean isUnlocked(ResearchState team, ResourceLocation unlock) {
        return StorageResearch.gate(unlock).test(team);
    }
}
