package dev.silencebound.maxtech.farms.research;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.lib.api.research.Gate;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchEntry;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchTrees;
import dev.silencebound.maxtech.lib.api.research.UnlockSnapshots;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The research check for one of Farms' unlock ids under the config's {@link ResearchSetting}. With the tree on it is
 * Lib's {@link Gate} of the unlock: open for a team that completed a cell granting it. With milestones only, the cell
 * does not count: the check reads the milestone entry of the cell's row instead ({@link #milestone}), and an unlock of
 * the first row, or one no enabled entry grants, is open. With research off everything is open.
 * <p>
 * The row is found once per loaded tree from the entries granting the unlock (the lowest row among them), so a data
 * pack that moves an unlock to another cell moves it in both settings. Server thread only, like {@link Gate}.
 */
public final class FarmsGate {
    private final Gate cell;
    private @Nullable ResearchTree resolvedFor;
    private @Nullable Gate row;

    FarmsGate(ResourceLocation unlock) {
        this.cell = ResearchTrees.gate(FarmsResearch.TREE, unlock);
    }

    /** The id of the entry that opens row {@code row} of {@code tab}: {@code maxtech_farms:<tab>/milestone_<row>}. */
    public static ResourceLocation milestone(String tab, int row) {
        return MaxtechFarms.id(tab + "/milestone_" + row);
    }

    /** The unlock id this gate checks. */
    public ResourceLocation unlock() {
        return cell.unlock();
    }

    /**
     * Lib's gate that decides under the current setting: the unlock's own with the tree on, its row's milestone with
     * milestones only; null when nothing gates the unlock now (research off, or a first-row or ungranted unlock with
     * milestones only). A blocked machine waits on it.
     */
    public @Nullable Gate deciding(MinecraftServer server) {
        ResearchSetting setting = FarmsResearch.setting();
        if (setting == ResearchSetting.OFF) {
            return null;
        }
        return setting.rowsOnly() ? row(server) : cell;
    }

    /** Whether the team of {@code owner} (a vat's owner) has the unlock under the current setting. */
    public boolean test(ServerLevel level, OwnerRecord owner) {
        Gate gate = deciding(level.getServer());
        return gate == null || gate.test(level, owner);
    }

    /**
     * Whether the team of {@code player} has the unlock under the current setting; true on a client, where the server
     * decides. For use-time checks (a held item), not for per-tick work.
     */
    public boolean test(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return true;
        }
        Gate gate = deciding(serverPlayer.serverLevel().getServer());
        return gate == null || gate.test(player);
    }

    /**
     * The entry the client's team still needs for this unlock, display only: the cell's lowest granting entry with the
     * tree on, the row's milestone with milestones only; empty when the unlock is open (research off, no snapshot from
     * the server yet, or completed), as Lib's {@link UnlockSnapshots} tell. {@code access} is the client's registries.
     * Client thread only.
     */
    public Optional<ResourceLocation> missingOnClient(RegistryAccess access) {
        ResearchSetting setting = FarmsResearch.setting();
        if (setting == ResearchSetting.OFF) {
            return Optional.empty();
        }
        ResearchTree index = FarmsResearch.TREE.index(access);
        if (setting.rowsOnly()) {
            Gate deciding = resolve(index);
            return deciding == null || UnlockSnapshots.isUnlocked(deciding)
                    ? Optional.empty()
                    : Optional.of(deciding.unlock());
        }
        if (UnlockSnapshots.isUnlocked(cell)) {
            return Optional.empty();
        }
        ResearchEntry lowest = null;
        ResourceLocation id = cell.unlock();
        for (ResearchTree.Entry entry : index.granting(cell.unlock())) {
            if (lowest == null || entry.entry().tier() < lowest.tier()) {
                lowest = entry.entry();
                id = entry.id();
            }
        }
        return Optional.of(id);
    }

    /** A cache of one machine's answer; see {@link Cache}. */
    public Cache cache() {
        return new Cache(this);
    }

    /** The gate of the milestone of the unlock's row; null when the row is open from the start. */
    // The index is compared by identity: a reload builds a new one.
    @SuppressWarnings("ReferenceEquality")
    private @Nullable Gate row(MinecraftServer server) {
        ResearchTree index = Research.data(server, FarmsResearch.TREE).index();
        if (resolvedFor != index) {
            row = resolve(index);
            resolvedFor = index;
        }
        return row;
    }

    private @Nullable Gate resolve(ResearchTree index) {
        if (index.openToAll(cell.unlock())) {
            return null;
        }
        List<ResearchTree.Entry> granting = index.granting(cell.unlock());
        ResearchEntry lowest = null;
        for (ResearchTree.Entry entry : granting) {
            if (lowest == null || entry.entry().tier() < lowest.tier()) {
                lowest = entry.entry();
            }
        }
        if (lowest == null || lowest.tier() <= FarmsResearch.FIRST_ROW) {
            return null;
        }
        return ResearchTrees.gate(FarmsResearch.TREE, milestone(lowest.tab(), lowest.tier()));
    }

    @Override
    public String toString() {
        return "FarmsGate[" + cell.unlock() + "]";
    }

    /**
     * One machine's last answer from a gate, on Lib's {@link Gate.Cache}: a check that changes nothing compares a few
     * fields and allocates nothing. Not thread-safe; server thread.
     */
    public static final class Cache {
        private final FarmsGate gate;
        private final Gate.Cache cell;
        private @Nullable Gate rowOf;
        private Gate.@Nullable Cache row;

        private Cache(FarmsGate gate) {
            this.gate = gate;
            this.cell = gate.cell.cache();
        }

        /** The gate this cache asks. */
        public FarmsGate gate() {
            return gate;
        }

        /** {@link FarmsGate#test}, answered from the cache while nothing it depends on changed. */
        // Gates are one object per unlock id.
        @SuppressWarnings("ReferenceEquality")
        public boolean test(ServerLevel level, OwnerRecord owner) {
            ResearchSetting setting = FarmsResearch.setting();
            if (setting == ResearchSetting.OFF) {
                return true;
            }
            if (!setting.rowsOnly()) {
                return cell.test(level, owner);
            }
            Gate deciding = gate.row(level.getServer());
            if (deciding == null) {
                return true;
            }
            Gate.Cache cache = row;
            if (cache == null || rowOf != deciding) {
                cache = deciding.cache();
                row = cache;
                rowOf = deciding;
            }
            return cache.test(level, owner);
        }
    }
}
