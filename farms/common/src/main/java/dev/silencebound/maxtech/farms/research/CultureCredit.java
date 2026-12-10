package dev.silencebound.maxtech.farms.research;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchData;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import org.jspecify.annotations.Nullable;

/**
 * What a lab pass's successful cycles earn (Farms PRD 6, "learning by running"; PRD 13.2: once per pass and vat, not
 * per kill): for each gel vat whose cycle succeeded, its owner's team gets {@code research.pointsPerCycle} times the
 * specimen's danger class level, plus {@code research.firstCultureBonus} the first time the team cultures that mob, and
 * the Mobs tab's counters move ({@link TabCounters}). A mineral vat earns {@code research.minerals.pointsPerCycle}
 * times its culture's medium tier (1 for a crystal seed), plus {@code research.minerals.firstCultureBonus} for a new
 * mineral, and moves the Minerals tab's counters (FM4 item 10). A soil rack plot earns
 * {@code research.crops.pointsPerCycle} times its plant's medium tier, plus {@code research.crops.firstCultureBonus}
 * for a new crop or sapling, and moves the Crops tab's counters (FM5 item 4). A stall earns
 * {@code research.animals.pointsPerCycle} times its animal's medium tier, plus
 * {@code research.animals.firstCultureBonus} for a new animal, on the Animals tab (FM6 item 4). A batch upgrade does
 * not multiply anything. Vats without an owner earn nothing, nor does anything while research is off.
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
    private long perMineralTier;
    private long mineralBonus;
    private long perCropTier;
    private long cropBonus;
    private long perAnimalTier;
    private long animalBonus;

    /** The points one successful cycle of a {@code danger} specimen earns, with the bonus when it is the first. */
    public static long points(long perClassLevel, DangerClass danger, boolean firstCulture, long bonus) {
        return perClassLevel * danger.level() + (firstCulture ? bonus : 0);
    }

    /**
     * Credits one successful cycle of a {@code mob} specimen of class {@code danger} in a vat owned by {@code owner}.
     */
    public void cycle(MinecraftServer server, OwnerRecord owner, EntityType<?> mob, DangerClass danger) {
        ResearchState team = team(server, owner);
        if (team == null) {
            return;
        }
        boolean first = TabCounters.MOBS.cultured(team, BuiltInRegistries.ENTITY_TYPE.getKey(mob));
        Research.addPoints(team, points(perLevel, danger, first, bonus));
    }

    /**
     * The points one successful mineral vat or soil rack cycle earns, {@code tier} the culture's or plant's medium tier
     * level (1 to 3).
     */
    public static long mineralPoints(long perTier, int tier, boolean firstCulture, long bonus) {
        return perTier * tier + (firstCulture ? bonus : 0);
    }

    /**
     * Credits one successful cycle of the mineral {@code mineral} (a specimen's target, or the crystal seed's id) whose
     * culture needs medium tier level {@code tier} (1 basic to 3 advanced; 1 for a seed), in a mineral vat owned by
     * {@code owner}.
     */
    public void mineralCycle(MinecraftServer server, OwnerRecord owner, ResourceLocation mineral, int tier) {
        ResearchState team = team(server, owner);
        if (team == null) {
            return;
        }
        boolean first = TabCounters.MINERALS.cultured(team, mineral);
        Research.addPoints(team, mineralPoints(perMineralTier, tier, first, mineralBonus));
    }

    /**
     * Credits one successful cycle of the plant {@code plant} (a crop or sapling block's id, a specimen's target) that
     * needs medium tier level {@code tier} (1 basic to 3 advanced), on a soil rack owned by {@code owner}.
     */
    public void cropCycle(MinecraftServer server, OwnerRecord owner, ResourceLocation plant, int tier) {
        ResearchState team = team(server, owner);
        if (team == null) {
            return;
        }
        boolean first = TabCounters.CROPS.cultured(team, plant);
        Research.addPoints(team, mineralPoints(perCropTier, tier, first, cropBonus));
    }

    /**
     * Credits one successful cycle of the animal {@code animal} (a specimen's target) that needs medium tier level
     * {@code tier} (1 basic to 3 advanced), in a stall of a row owned by {@code owner}.
     */
    public void animalCycle(MinecraftServer server, OwnerRecord owner, ResourceLocation animal, int tier) {
        ResearchState team = team(server, owner);
        if (team == null) {
            return;
        }
        boolean first = TabCounters.ANIMALS.cultured(team, animal);
        Research.addPoints(team, mineralPoints(perAnimalTier, tier, first, animalBonus));
    }

    /** The team of {@code owner}, looked up once per pass and owner; null when unowned or research is off. */
    private @Nullable ResearchState team(MinecraftServer server, OwnerRecord owner) {
        if (!owner.isOwned()) {
            return null;
        }
        ResearchData current = data;
        if (current == null) {
            if (!FarmsResearch.TREE.active()) {
                return null;
            }
            current = Research.data(server, FarmsResearch.TREE);
            data = current;
            perLevel = FarmsServerConfig.researchPointsPerCycle();
            bonus = FarmsServerConfig.researchFirstCultureBonus();
            perMineralTier = FarmsServerConfig.researchMineralsPointsPerCycle();
            mineralBonus = FarmsServerConfig.researchMineralsFirstCultureBonus();
            perCropTier = FarmsServerConfig.researchCropsPointsPerCycle();
            cropBonus = FarmsServerConfig.researchCropsFirstCultureBonus();
            perAnimalTier = FarmsServerConfig.researchAnimalsPointsPerCycle();
            animalBonus = FarmsServerConfig.researchAnimalsFirstCultureBonus();
        }
        UUID player = owner.owner();
        ResearchState team = lastTeam;
        if (team == null || !player.equals(lastOwner)) {
            team = current.stateOf(player);
            lastTeam = team;
            lastOwner = player;
        }
        return team;
    }

    /** Forgets what the pass looked up, so the next pass reads the mode, the config and the teams again. */
    public void endPass() {
        data = null;
        lastOwner = null;
        lastTeam = null;
    }
}
