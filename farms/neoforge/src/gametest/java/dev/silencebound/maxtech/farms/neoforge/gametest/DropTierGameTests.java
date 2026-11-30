package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.hub.HubStorage;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.DropTiers;
import dev.silencebound.maxtech.farms.lab.LabRolls;
import dev.silencebound.maxtech.farms.neoforge.MaxtechFarmsNeoForge;
import dev.silencebound.maxtech.farms.vat.GelVatBlockEntity;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Drop tiers (Farms PRD 9): a wither skeleton's skull is a player-kill drop that never rolls without a player-kill
 * upgrade and rolls at the card's chance with one, capped at 10 %; a creeper's discs need a skeleton's kill, so they
 * never roll; common drops roll as before, and drops behind a player kill that are not in the tag (blaze rods) roll as
 * common. Mobs with an empty loot table get their code-added drops through a virtual kill, which the config can turn
 * off or run on every roll. Rolls are free and always succeed here, and passes are run directly, so many kills fit in
 * one test.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class DropTierGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final String OPTIONS = "success.curve;success.maxPercent;rolls.nutrientPerRoll;rolls.muPerRoll;"
            + "danger.basicMaxClass";
    private static final String VALUES = "1=100;100;0;0;5";
    /** Kills of batch upgrade IV, the preset's 16. */
    private static final int BATCH_TIER = 4;
    /** Drops the test listener saw in virtual kills besides its own marker. */
    private static int virtualKillOtherDrops;
    private static final Map<String, Consumer<GameTestHelper>> DEFAULT = Map.of("drops_player_kill_off",
            DropTierGameTests::playerKillOff, "drops_player_kill_card", DropTierGameTests::playerKillCard,
            "drops_common_unchanged", DropTierGameTests::commonUnchanged, "drops_virtual_kill_empty_table",
            DropTierGameTests::virtualKillEmptyTable, "drops_card_chance_exact", DropTierGameTests::cardChanceExact,
            "drops_cache_cleared_on_reload", DropTierGameTests::cacheClearedOnReload);

    private DropTierGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        register(event, "drops_player_kill_cap", DropTierGameTests::playerKillCap);
        register(event, "drops_virtual_kill_off", DropTierGameTests::virtualKillOff);
        register(event, "drops_virtual_kill_every_roll", DropTierGameTests::virtualKillEveryRoll);
        for (Map.Entry<String, Consumer<GameTestHelper>> test : DEFAULT.entrySet()) {
            register(event, test.getKey(), test.getValue());
        }
    }

    private static void register(RegisterEvent event, String name, Consumer<GameTestHelper> test) {
        event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                MaxtechFarms.id(name), () -> test);
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> drops = event.registerEnvironment(MaxtechFarms.id("drops"),
                new FarmsConfigEnvironment("drops", OPTIONS, VALUES));
        for (String name : DEFAULT.keySet()) {
            test(event, name, drops);
        }
        test(event, "drops_player_kill_cap", event.registerEnvironment(MaxtechFarms.id("drops_cap"),
                new FarmsConfigEnvironment("drops_cap", OPTIONS + ";upgrades.playerKillPercent", VALUES + ";10")));
        test(event, "drops_virtual_kill_off", event.registerEnvironment(MaxtechFarms.id("drops_virtual_off"),
                new FarmsConfigEnvironment("drops_virtual_off", OPTIONS + ";drops.virtualKills", VALUES + ";off")));
        test(event, "drops_virtual_kill_every_roll",
                event.registerEnvironment(MaxtechFarms.id("drops_every_roll"), new FarmsConfigEnvironment(
                        "drops_every_roll", OPTIONS + ";drops.virtualKills", VALUES + ";every_roll")));
    }

    private static void test(RegisterGameTestsEvent event, String name, Holder<TestEnvironmentDefinition<?>> env) {
        event.registerTest(MaxtechFarms.id(name),
                new FunctionGameTestInstance(
                        ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                                MaxtechFarms.id(name)),
                        new TestData<>(env, STRUCTURE, 200, 0, true)));
    }

    /**
     * Stands in for a mod that adds a drop in code: a nether star on the death of a bat or cow that is not in the level
     * (a gel vat's virtual kill), counting the other drops that death had.
     */
    @SubscribeEvent
    static void addCodeDrop(LivingDropsEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.isAddedToLevel()
                || (!entity.getType().equals(EntityType.BAT) && !entity.getType().equals(EntityType.COW))) {
            return;
        }
        virtualKillOtherDrops += event.getDrops().size();
        event.getDrops().add(new ItemEntity(entity.level(), entity.getX(), entity.getY(), entity.getZ(),
                new ItemStack(Items.NETHER_STAR)));
    }

    /** No player-kill upgrade: 800 kills of each drop no skull and no disc, but their common drops. */
    private static void playerKillOff(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        GelVatBlockEntity skeleton = vat(helper, RollGameTests.VAT, "wither_skeleton", 0);
        vat(helper, RollGameTests.VAT_2, "creeper", 0);
        whenRolling(helper, hub, () -> {
            helper.assertValueEqual(skeleton.playerKillPercent(), 0, "player-kill chance without a card");
            Map<Item, Integer> drops = passes(helper, hub, 50);
            helper.assertValueEqual(drops.getOrDefault(Items.WITHER_SKELETON_SKULL, 0), 0, "skulls without a card");
            helper.assertValueEqual(discs(drops), 0, "discs");
            helper.assertTrue(drops.getOrDefault(Items.BONE, 0) > 0, "bones roll");
            helper.assertTrue(drops.getOrDefault(Items.GUNPOWDER, 0) > 0, "gunpowder rolls");
        });
    }

    /** One player-kill upgrade at the preset's 2 %: about 32 skulls in 1600 kills. */
    private static void playerKillCard(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        GelVatBlockEntity skeleton = vat(helper, RollGameTests.VAT, "wither_skeleton", 1);
        whenRolling(helper, hub, () -> {
            helper.assertValueEqual(skeleton.playerKillPercent(), 2, "one card's chance");
            int skulls = passes(helper, hub, 100).getOrDefault(Items.WITHER_SKELETON_SKULL, 0);
            // 1600 kills at 2 %: 32 expected, standard deviation 5.6.
            helper.assertTrue(skulls >= 10 && skulls <= 64, "skulls in 1600 kills at 2 %, got " + skulls);
        });
    }

    /**
     * The card's 2 % replaces the skull's own 2.5 %: 40000 seeded rolls of the split table give about 800 skulls
     * (standard deviation 28), where 2.5 % would give 1000.
     */
    private static void cardChanceExact(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        LivingEntity mob = java.util.Objects.requireNonNull(EntityType.WITHER_SKELETON.create(level), "a mob");
        LootTable original = level.getServer().reloadableRegistries().getLootTable(mob.getLootTable());
        LootTable split = DropTiers.of(level, mob.getLootTable(), original).table(level, 2);
        LootParams params = params(level, mob);
        int skulls = 0;
        for (long seed = 1; seed <= 40000; seed++) {
            for (ItemStack stack : split.getRandomItems(params, seed)) {
                skulls += stack.is(Items.WITHER_SKELETON_SKULL) ? stack.getCount() : 0;
            }
        }
        helper.assertTrue(skulls >= 720 && skulls <= 880, "skulls in 40000 kills at 2 %, got " + skulls);
        helper.succeed();
    }

    /**
     * A server data load (tags or datapacks) forgets the splits; a client's tag packet, which can fire on the client
     * thread in singleplayer, does not touch them.
     */
    private static void cacheClearedOnReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        LivingEntity mob = java.util.Objects.requireNonNull(EntityType.WITHER_SKELETON.create(level), "a mob");
        LootTable original = level.getServer().reloadableRegistries().getLootTable(mob.getLootTable());
        DropTiers.Tables first = DropTiers.of(level, mob.getLootTable(), original);
        helper.assertTrue(first == DropTiers.of(level, mob.getLootTable(), original), "cached between rolls");
        MaxtechFarmsNeoForge
                .onTagsUpdated(new net.neoforged.neoforge.event.TagsUpdatedEvent(level.registryAccess(), true, true));
        helper.assertTrue(first == DropTiers.of(level, mob.getLootTable(), original), "kept on a client tag packet");
        MaxtechFarmsNeoForge
                .onTagsUpdated(new net.neoforged.neoforge.event.TagsUpdatedEvent(level.registryAccess(), false, false));
        helper.assertTrue(first != DropTiers.of(level, mob.getLootTable(), original),
                "split again after a server data load");
        helper.succeed();
    }

    /**
     * Three cards at 10 % each stack to the 10 % cap, not 30 %: about 80 skulls in 800 kills; the creeper's discs still
     * never drop.
     */
    private static void playerKillCap(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        GelVatBlockEntity skeleton = vat(helper, RollGameTests.VAT, "wither_skeleton", 3);
        GelVatBlockEntity creeper = vat(helper, RollGameTests.VAT_2, "creeper", 3);
        whenRolling(helper, hub, () -> {
            helper.assertValueEqual(skeleton.playerKillPercent(), 10, "three cards at 10 % each, capped");
            helper.assertValueEqual(creeper.playerKillPercent(), 10, "the creeper's cards");
            Map<Item, Integer> drops = passes(helper, hub, 50);
            int skulls = drops.getOrDefault(Items.WITHER_SKELETON_SKULL, 0);
            // 800 kills at 10 %: 80 expected, standard deviation 8.5; at 30 % it would be 240.
            helper.assertTrue(skulls >= 45 && skulls <= 125, "skulls in 800 kills at the cap, got " + skulls);
            helper.assertValueEqual(discs(drops), 0, "discs, which need a skeleton's kill");
            helper.assertTrue(drops.getOrDefault(Items.GUNPOWDER, 0) > 0, "gunpowder rolls");
        });
    }

    /**
     * With the same seed, the split table rolls exactly the common drops the original does (with or without a card),
     * and a blaze's rods, behind a player kill but not in the tag, now drop.
     */
    private static void commonUnchanged(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (EntityType<?> type : new EntityType<?>[]{EntityType.WITHER_SKELETON, EntityType.CREEPER}) {
            LivingEntity mob = (LivingEntity) java.util.Objects.requireNonNull(type.create(level), "a mob");
            LootTable original = level.getServer().reloadableRegistries().getLootTable(mob.getLootTable());
            DropTiers.Tables tiers = DropTiers.of(level, mob.getLootTable(), original);
            LootParams params = params(level, mob);
            for (int percent : new int[]{0, 10}) {
                LootTable split = tiers.table(level, percent);
                for (long seed = 1; seed <= 300; seed++) {
                    ObjectArrayList<ItemStack> before = original.getRandomItems(params, seed);
                    ObjectArrayList<ItemStack> after = split.getRandomItems(params, seed);
                    after.removeIf(stack -> stack.is(Items.WITHER_SKELETON_SKULL));
                    helper.assertTrue(ItemStack.listMatches(before, after),
                            type + " at " + percent + " %, seed " + seed + ": " + before + " vs " + after);
                }
            }
        }
        LivingEntity blaze = java.util.Objects.requireNonNull(EntityType.BLAZE.create(level), "a blaze");
        LootTable table = DropTiers.of(level, blaze.getLootTable(),
                level.getServer().reloadableRegistries().getLootTable(blaze.getLootTable())).table(level, 0);
        int rods = 0;
        for (long seed = 1; seed <= 100; seed++) {
            for (ItemStack stack : table.getRandomItems(params(level, blaze), seed)) {
                rods += stack.is(Items.BLAZE_ROD) ? stack.getCount() : 0;
            }
        }
        helper.assertTrue(rods > 20, "blaze rods roll as common, got " + rods + " in 100 kills");
        helper.succeed();
    }

    /** A bat's empty table falls back to a virtual kill: its code drop arrives, once per kill, none in the world. */
    private static void virtualKillEmptyTable(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        GelVatBlockEntity bat = RollGameTests.vatAt(helper, RollGameTests.VAT, "bat");
        bat.slots().set(GelVatBlockEntity.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 1));
        whenRolling(helper, hub, () -> {
            Map<Item, Integer> drops = passes(helper, hub, 3);
            helper.assertValueEqual(drops.getOrDefault(Items.NETHER_STAR, 0), 6, "code drops of 3 x 2 kills");
            helper.assertTrue(
                    helper.getLevel()
                            .getEntitiesOfClass(ItemEntity.class,
                                    new AABB(helper.absolutePos(RollGameTests.VAT)).inflate(16))
                            .isEmpty(),
                    "no drop in the world");
        });
    }

    /** With virtual kills off, the bat's code drop never comes. */
    private static void virtualKillOff(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        RollGameTests.vatAt(helper, RollGameTests.VAT, "bat");
        whenRolling(helper, hub, () -> helper
                .assertValueEqual(passes(helper, hub, 3).getOrDefault(Items.NETHER_STAR, 0), 0, "code drops"));
    }

    /**
     * On every roll, a cow gets its table's beef and its code drop; the virtual kill rolls no table drops of its own,
     * so the beef does not come twice.
     */
    private static void virtualKillEveryRoll(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        whenRolling(helper, hub, () -> {
            virtualKillOtherDrops = 0;
            Map<Item, Integer> drops = passes(helper, hub, 5);
            helper.assertValueEqual(drops.getOrDefault(Items.NETHER_STAR, 0), 5, "code drops of 5 kills");
            helper.assertTrue(drops.getOrDefault(Items.BEEF, 0) >= 5, "beef from the table");
            helper.assertValueEqual(virtualKillOtherDrops, 0, "table drops in the virtual kills");
            AABB around = new AABB(helper.absolutePos(RollGameTests.VAT)).inflate(16);
            helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, around).isEmpty(),
                    "no item entity left in the world");
            helper.assertTrue(helper.getLevel()
                    .getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, around).isEmpty(),
                    "no experience orb left in the world");
            helper.assertTrue(
                    helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, around).isEmpty(),
                    "no mob left in the world");
        });
    }

    /** A vat of {@code mob} with batch upgrade IV and {@code cards} player-kill upgrades. */
    private static GelVatBlockEntity vat(GameTestHelper helper, net.minecraft.core.BlockPos pos, String mob,
            int cards) {
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, pos, mob);
        vat.slots().set(GelVatBlockEntity.UPGRADE_FIRST,
                UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, BATCH_TIER));
        for (int i = 0; i < cards; i++) {
            vat.slots().set(GelVatBlockEntity.UPGRADE_FIRST + 1 + i,
                    UpgradeGameTests.upgrade(VatUpgradeItem.Kind.PLAYER_KILL, 1));
        }
        return vat;
    }

    private static void whenRolling(GameTestHelper helper, LabHubBlockEntity hub, Runnable check) {
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hub.nextRoll() >= 0, "a cycle started"))
                .thenExecute(check).thenSucceed();
    }

    /**
     * Runs {@code count} passes of the lab now, every vat due, and returns the drops, emptying the output each time.
     */
    private static Map<Item, Integer> passes(GameTestHelper helper, LabHubBlockEntity hub, int count) {
        LabRolls rolls = RollGameTests.rolls(helper);
        Map<Item, Integer> drops = new java.util.HashMap<>();
        for (int pass = 0; pass < count; pass++) {
            long now = helper.getLevel().getGameTime();
            rolls.setNextRolls(now);
            rolls.runNow(now);
            drain(hub, drops);
        }
        return drops;
    }

    private static void drain(LabHubBlockEntity hub, Map<Item, Integer> into) {
        while (true) {
            for (int slot = HubStorage.OUTPUT_FIRST; slot < HubStorage.SAMPLER; slot++) {
                ItemStack stack = hub.storage().slots().stack(slot);
                if (!stack.isEmpty()) {
                    into.merge(stack.getItem(), stack.getCount(), Integer::sum);
                    hub.storage().slots().set(slot, ItemStack.EMPTY);
                }
            }
            if (!hub.storage().hasRollOverflow()) {
                return;
            }
            hub.storage().flushRollOverflow();
        }
    }

    private static int discs(Map<Item, Integer> drops) {
        int discs = 0;
        for (Map.Entry<Item, Integer> drop : drops.entrySet()) {
            if (drop.getKey().builtInRegistryHolder().is(net.minecraft.tags.ItemTags.CREEPER_DROP_MUSIC_DISCS)) {
                discs += drop.getValue();
            }
        }
        return discs;
    }

    private static LootParams params(ServerLevel level, LivingEntity mob) {
        return new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, mob)
                .withParameter(LootContextParams.ORIGIN, mob.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                .create(LootContextParamSets.ENTITY);
    }
}
