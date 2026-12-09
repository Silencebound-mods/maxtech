package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;

/**
 * The GameTest data pack ({@code gametest_pack/}: cod in danger class III, for {@code danger_tag_override}; the mineral
 * culture {@code test_certain}, for {@code mineral_vat_vanilla_stand_ins}; glow lichen in {@code #minecraft:saplings},
 * for {@code harvest_only_tree_growers}). It is not under the mod's own {@code data/}, so only this finder adds it, and
 * only on the GameTest server: the GameTest source set is part of every dev run, and a dev client or server must not
 * see test tags.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
final class FarmsTestPack {
    private FarmsTestPack() {
    }

    @SubscribeEvent
    static void addPack(AddPackFindersEvent event) {
        if (GameTestHooks.isGametestServer()) {
            event.addPackFinders(MaxtechFarms.id("gametest_pack"), PackType.SERVER_DATA,
                    Component.literal("MaxTech Farms GameTest data"), PackSource.BUILT_IN, true, Pack.Position.TOP);
        }
    }
}
