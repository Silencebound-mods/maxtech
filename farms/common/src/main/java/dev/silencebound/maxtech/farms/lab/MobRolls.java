package dev.silencebound.maxtech.farms.lab;

import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.specimen.DangerClasses;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.jspecify.annotations.Nullable;

/**
 * A gel vat's part of the lab's pass ({@link LabSpecimen} for mobs): its cycle and cost by the mob's danger class, the
 * class gate of the hub's medium, the success chance by stability and class, and the mob's loot. A success rolls the
 * mob's loot table once per kill (one, or the vat's batch upgrade's kills), as a kill by a generic damage source with
 * no killer, in its drop tiers ({@link DropTiers}: common drops as if a player killed the mob, conditional drops only
 * at the chance of the vat's catalyst, which the cycle wears, player-kill drops only at the vat's player-kill card
 * chance; no looting, and XP only with {@code limits.xpDrops}), with the virtual-kill fallback for drops added in code
 * ({@link VirtualKills}); every drop the vat's filter passes goes into the pass (the others are discarded; the cost
 * stays the same). Gain adds bonus rolls of the table ({@link LabPass#gainRolls}) and Lucky rolls its rare chances
 * higher ({@link DropTiers.Tables#table(ServerLevel, int, double)}). Server thread only.
 */
public final class MobRolls {
    private MobRolls() {
    }

    /** Whether {@code vat} holds a mob that can be rolled, of a class its team has researched, in a cage its size. */
    public static boolean readyToRoll(GelVat vat, LabPass pass) {
        Entity mob = vat.rollEntity(pass.level);
        // A specimen whose class the vat's team has not researched does not roll: its vat waits for the research.
        // Nor does one whose cage is not its size: the vat looks again when the cage or its slots change.
        return mob != null && DangerClasses.classOf(mob.getType()) != null && vat.fits()
                && vat.refreshResearch(pass.level);
    }

    /** The cycle of {@code vat}'s specimen at its current rate, in ticks; a specimen without a class gets class I's. */
    public static int cycleTicks(GelVat vat, LabPass pass) {
        DangerClass danger = dangerOf(vat, pass.level);
        return CycleNumbers.cycleTicks(danger == null ? DangerClass.I : danger, vat.isBoosting(), vat.speedPercent(),
                vat.growth(), pass.floorTicks);
    }

    /** Quotes one cycle of {@code vat}; false when its mob has no class or one above what the medium allows. */
    public static boolean quote(GelVat vat, LabPass pass) {
        DangerClass allowed = pass.maxClass;
        DangerClass danger = dangerOf(vat, pass.level);
        if (allowed == null || danger == null || danger.isAbove(allowed)) {
            return false;
        }
        int classPercent = FarmsServerConfig.rollsCostPercent(danger);
        int kills = vat.kills();
        int strength = CycleNumbers.traitPercent(vat.strength(), pass.strengthAtTen);
        pass.quote(
                CycleNumbers.cost(pass.nutrientPerKill, kills, classPercent,
                        vat.isBoosting() ? pass.boostNutrient : 100, strength),
                CycleNumbers.cost(pass.muPerKill, kills, classPercent, 100, strength));
        return true;
    }

    /** The success chance of {@code vat}'s paid cycle by its specimen's stability and class; -1 without either. */
    public static int successChance(GelVat vat, LabPass pass) {
        DangerClass danger = dangerOf(vat, pass.level);
        Specimen specimen = SpecimenItem.data(vat.specimen());
        SuccessCurve curve = pass.curve;
        if (danger == null || specimen == null || curve == null) {
            return -1;
        }
        return curve.chance(specimen.stability(), danger, FarmsServerConfig.successStart(danger), pass.maxPercent);
    }

    /** Rolls {@code vat}'s loot into the pass, then credits its owner for the cycle. */
    public static void succeed(GelVat vat, LabPass pass) {
        roll(vat, pass);
        Entity mob = vat.rollEntity(pass.level);
        DangerClass danger = dangerOf(vat, pass.level);
        if (mob != null && danger != null) {
            pass.credit.cycle(pass.level.getServer(), vat.ownerRecord(), mob.getType(), danger);
        }
    }

    /** Whether {@code vat}'s mob's loot has drops a catalyst opens ({@link DropTiers.Tables#opensWithCatalyst}). */
    public static boolean opensWithCatalyst(GelVat vat, ServerLevel level) {
        Entity mob = vat.rollEntity(level);
        ResourceKey<LootTable> key = mob instanceof LivingEntity living ? living.getLootTable() : null;
        return key != null && DropTiers.of(level, key, level.getServer().reloadableRegistries().getLootTable(key))
                .opensWithCatalyst();
    }

    /** The danger class of {@code vat}'s mob, or null when it has none it can be rolled as (empty, gone, a boss). */
    private static @Nullable DangerClass dangerOf(GelVat vat, ServerLevel level) {
        Entity mob = vat.rollEntity(level);
        return mob == null ? null : DangerClasses.classOf(mob.getType());
    }

    /**
     * Rolls {@code vat}'s mob loot table once per kill of its batch upgrade into the pass's loot, in its drop tiers,
     * adds the virtual kills the pass asks for, and keeps only the drops its filter passes; the others are discarded,
     * as the player chose (PRD 9).
     */
    private static void roll(GelVat vat, LabPass pass) {
        ServerLevel level = pass.level;
        Entity mob = vat.rollEntity(level);
        ResourceKey<LootTable> key = mob == null
                ? null
                : (mob instanceof LivingEntity living ? living.getLootTable() : null);
        if (mob == null || key == null) {
            return;
        }
        // A missing table is LootTable.EMPTY, which rolls nothing.
        DropTiers.Tables tiers = DropTiers.of(level, key, level.getServer().reloadableRegistries().getLootTable(key));
        int kills = CycleNumbers.scaledKills(vat.kills(), pass.baseYield, pass.random);
        if (kills <= 0) {
            return;
        }
        if (pass.xpDrops && vat.storesXp() && mob instanceof LivingEntity living) {
            pass.xp += (long) Math.max(0, living.getExperienceReward(level, null)) * kills;
        }
        // Gain's bonus rolls are loot rolls, not kills: they give no experience.
        kills = pass.gainRolls(kills, vat.gain());
        int catalyst = pass.catalystPercent(vat.ownerRecord(), vat.slots(), GelVat.CATALYST);
        boolean opened = catalyst > 0 && tiers.opensWithCatalyst();
        LootTable table = tiers.table(level, pass.playerKillDrops ? vat.playerKillPercent() : 0,
                pass.lucky(vat.traits()), catalyst, pass.climate(vat.ownerRecord(), vat.climate()));
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, mob)
                .withParameter(LootContextParams.ORIGIN, mob.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                .create(LootContextParamSets.ENTITY);
        ObjectArrayList<ItemStack> loot = pass.loot;
        int first = loot.size();
        for (int kill = 0; kill < kills; kill++) {
            table.getRandomItems(params, pass.collect);
        }
        if (opened) {
            // A catalyst lasts so many successful cycles that it opened drops in, however many kills they had.
            pass.wearCatalyst(vat.slots(), GelVat.CATALYST);
        }
        VirtualKills.Mode virtualKills = pass.virtualKills;
        if (virtualKills == VirtualKills.Mode.EVERY_ROLL
                || (virtualKills == VirtualKills.Mode.EMPTY_TABLES && tiers.isEmpty())) {
            VirtualKills.kill(level, mob.getType(), mob.position(), kills, virtualKills == VirtualKills.Mode.EVERY_ROLL,
                    pass.collect);
        }
        if (vat.keepsEveryDrop()) {
            return;
        }
        SlotFilter<ItemKey> filter = vat.filter();
        int kept = first;
        for (int i = first; i < loot.size(); i++) {
            ItemStack drop = loot.get(i);
            // Loot functions can leave a stack at 0 (a cow's leather); it is nothing, so it is neither kept nor
            // counted.
            if (drop.isEmpty()) {
                continue;
            }
            if (filter.test(ItemKey.of(drop))) {
                loot.set(kept++, drop);
            } else {
                pass.discarded += drop.getCount();
            }
        }
        loot.size(kept);
    }
}
