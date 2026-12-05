package dev.silencebound.maxtech.farms.research;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchData;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import org.jspecify.annotations.Nullable;

/**
 * What a lab pass's successful cycles earn (Farms PRD 6, "learning by running"; PRD 13.2: once per pass and vat, not
 * per kill): for each vat whose cycle succeeded, its owner's team gets {@code research.pointsPerCycle} times the
 * specimen's danger class level, plus {@code research.firstCultureBonus} the first time the team cultures that mob, and
 * the Mobs tab's counters move ({@link TabCounters}). A batch upgrade does not multiply anything. Vats without an owner
 * earn nothing, nor does anything while research is off.
 * <p>
 * One instance per lab, used during its pass and {@link #endPass ended} after it: the tree's data, the config and the
 * last owner's team are looked up once per pass, so a pass of one owner's vats allocates nothing. Server thread only.
 */
public final class CultureCredit {
    private @Nullable ResearchData data;
    private @Nullable UUID lastOwner;
    private @Nullable ResearchState lastTeam;
    private long perLevel;
    private long bonus;

    /** The points one successful cycle of a {@code danger} specimen earns, with the bonus when it is the first. */
    public static long points(long perClassLevel, DangerClass danger, boolean firstCulture, long bonus) {
        return perClassLevel * danger.level() + (firstCulture ? bonus : 0);
    }

    /**
     * Credits one successful cycle of a {@code mob} specimen of class {@code danger} in a vat owned by {@code owner}.
     */
    public void cycle(MinecraftServer server, OwnerRecord owner, EntityType<?> mob, DangerClass danger) {
        if (!owner.isOwned()) {
            return;
        }
        ResearchData current = data;
        if (current == null) {
            if (!FarmsResearch.TREE.active()) {
                return;
            }
            current = Research.data(server, FarmsResearch.TREE);
            data = current;
            perLevel = FarmsServerConfig.researchPointsPerCycle();
            bonus = FarmsServerConfig.researchFirstCultureBonus();
        }
        UUID player = owner.owner();
        ResearchState team = lastTeam;
        if (team == null || !player.equals(lastOwner)) {
            team = current.stateOf(player);
            lastTeam = team;
            lastOwner = player;
        }
        boolean first = TabCounters.MOBS.cultured(team, BuiltInRegistries.ENTITY_TYPE.getKey(mob));
        Research.addPoints(team, points(perLevel, danger, first, bonus));
    }

    /** Forgets what the pass looked up, so the next pass reads the mode, the config and the teams again. */
    public void endPass() {
        data = null;
        lastOwner = null;
        lastTeam = null;
    }
}
