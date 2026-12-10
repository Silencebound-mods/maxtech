package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabRolls;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.research.FarmsGate;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.research.ResearchEntries;
import dev.silencebound.maxtech.farms.research.ResearchSetting;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.VatCardNote;
import dev.silencebound.maxtech.farms.vat.RateMode;
import dev.silencebound.maxtech.farms.vat.VatMenu;
import dev.silencebound.maxtech.farms.vat.VatRateNote;
import dev.silencebound.maxtech.farms.vat.VatStatus;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.api.menu.MenuTesting;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchEntry;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.research.ResearchTrees;
import dev.silencebound.maxtech.lib.api.research.Waiters;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.team.TeamSource;
import dev.silencebound.maxtech.lib.api.team.Teams;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Farms' research gates on gel vats (Farms PRD 5.4, 6): a specimen of class III, IV or V pauses its vat until the
 * owner's team completes the cell granting the class, and the vat is woken by the completion; a batch or later-row
 * speed card counts nothing until researched; research off opens everything; with milestones only, a row's milestone
 * opens all its cells; a disabled entry opens its unlock; teams do not share; a paused vat saves its owner; a config
 * change wakes waiting vats; the shipped tree loads as written. Every test owns its vats with fresh player ids, so no
 * test sees another's progress.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class ResearchGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final String ALWAYS = "success.curve;success.maxPercent;research.mode";
    private static final Map<String, Consumer<GameTestHelper>> TREE = Map.ofEntries(
            Map.entry("research_class_3_pauses_until_researched",
                    helper -> classGate(helper, "iron_golem", DangerClass.III, NutrientFluids.ENRICHED_SOURCE.get(),
                            "mobs/containment_2")),
            Map.entry("research_class_5_pauses_until_researched",
                    helper -> classGate(helper, "warden", DangerClass.V, NutrientFluids.ADVANCED_SOURCE.get(),
                            "mobs/containment_3")),
            Map.entry("research_batch_card_ignored_until_researched", ResearchGameTests::batchCard),
            Map.entry("research_speed_card_ignored_until_researched", ResearchGameTests::speedCard),
            Map.entry("research_disabled_entry_opens_unlock", ResearchGameTests::disabledEntry),
            Map.entry("research_second_team_stays_locked", ResearchGameTests::secondTeam),
            Map.entry("research_paused_vat_saves_owner", ResearchGameTests::savedPaused),
            Map.entry("research_placing_player_owns_vat", ResearchGameTests::placedBy),
            Map.entry("research_second_locked_card_wakes_vat", ResearchGameTests::twoCards),
            Map.entry("research_joining_a_team_wakes_vat", ResearchGameTests::teamJoin),
            Map.entry("research_rate_locked_runs_normal", ResearchGameTests::rateLocked),
            Map.entry("research_sampler_upgrade_locked", ResearchGameTests::samplerUpgrade),
            Map.entry("research_tree_registry_loads", ResearchGameTests::registry));
    /** The experience store is a limit a pack turns on. */
    private static final Map<String, Consumer<GameTestHelper>> XP = Map.of("research_xp_store_locked",
            ResearchGameTests::xpStore);
    /** With the class IV cut at 125, an iron golem (130) is class IV. */
    private static final Map<String, Consumer<GameTestHelper>> CLASS_IV = Map
            .of("research_class_4_pauses_until_researched", helper -> classGate(helper, "iron_golem", DangerClass.IV,
                    NutrientFluids.ENRICHED_SOURCE.get(), "mobs/containment_3"));
    private static final Map<String, Consumer<GameTestHelper>> OFF = Map.of("research_off_opens_everything",
            ResearchGameTests::off);
    private static final Map<String, Consumer<GameTestHelper>> MILESTONES = Map.of("research_milestones_open_rows",
            ResearchGameTests::milestones);
    /** Alone in its batch: it changes the config overrides while it runs. */
    private static final Map<String, Consumer<GameTestHelper>> RELOAD = Map.of("research_config_reload_wakes_lab",
            ResearchGameTests::reload);
    /** Alone in its batch, like {@link #RELOAD}: it turns research off while it runs. */
    private static final Map<String, Consumer<GameTestHelper>> TURN_OFF = Map.of("research_turning_off_wakes_vat",
            ResearchGameTests::turnOff);
    private static final List<Map<String, Consumer<GameTestHelper>>> ALL = List.of(TREE, XP, CLASS_IV, OFF, MILESTONES,
            RELOAD, TURN_OFF);

    private ResearchGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map<String, Consumer<GameTestHelper>> tests : ALL) {
            for (Map.Entry<String, Consumer<GameTestHelper>> test : tests.entrySet()) {
                event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                        MaxtechFarms.id(test.getKey()), test::getValue);
            }
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        register(event, TREE, new FarmsConfigEnvironment("research_tree", ALWAYS, "1=100;100;tree"));
        register(event, XP,
                new FarmsConfigEnvironment("research_xp", ALWAYS + ";limits.xpDrops", "1=100;100;tree;true"));
        register(event, CLASS_IV,
                new FarmsConfigEnvironment("research_class_iv", ALWAYS + ";danger.classIVScore", "1=100;100;tree;125"));
        register(event, OFF, new FarmsConfigEnvironment("research_off", ALWAYS, "1=100;100;off"));
        register(event, MILESTONES, new FarmsConfigEnvironment("research_milestones", ALWAYS, "1=100;100;milestones"));
        register(event, RELOAD, new FarmsConfigEnvironment("research_reload", ALWAYS, "1=100;100;tree"));
        register(event, TURN_OFF, new FarmsConfigEnvironment("research_turn_off", ALWAYS, "1=100;100;tree"));
    }

    private static void register(RegisterGameTestsEvent event, Map<String, Consumer<GameTestHelper>> tests,
            FarmsConfigEnvironment config) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(config.batch()),
                config);
        for (String name : tests.keySet()) {
            event.registerTest(MaxtechFarms.id(name), new FunctionGameTestInstance(
                    ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(name)),
                    new TestData<>(environment, STRUCTURE, 3 * RollGameTests.cycle() + 200, 0, true)));
        }
    }

    /**
     * A {@code mob} specimen of class {@code danger} in an owned vat does not roll and starts no cycle while the
     * owner's team lacks the class: the vat says so and waits, and the lab runs nothing more. Completing {@code entry}
     * wakes the lab, which starts the cycle by itself; the cycle then rolls and pays.
     */
    private static void classGate(GameTestHelper helper, String mob, DangerClass danger, Fluid medium, String entry) {
        LabHubBlockEntity hub = lab(helper, medium);
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, mob, owner);
        long[] runs = new long[1];
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(RollGameTests.rolls(helper).runs() >= 1, "the lab looked at the vat");
            helper.assertTrue(waits(vat, "class_" + danger.level()), "the vat waits for the class");
        }).thenExecute(() -> {
            helper.assertValueEqual(vat.dangerClass(), danger, "class of the specimen");
            helper.assertValueEqual(VatStatus.of(vat), VatStatus.NEEDS_RESEARCH, "status while locked");
            helper.assertValueEqual(vat.nextRoll(), -1L, "no cycle while locked");
            helper.assertValueEqual(hub.nextRoll(), -1L, "the lab has no next pass");
            runs[0] = RollGameTests.rolls(helper).runs();
        }).thenIdle(60).thenExecute(() -> {
            helper.assertValueEqual(RollGameTests.rolls(helper).runs(), runs[0], "a waiting lab runs nothing");
            helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "nothing rolled while locked");
            grant(helper, owner, entry);
        }).thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "the completion started a cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(VatStatus.of(vat), VatStatus.RUNNING, "status once researched");
                    helper.assertFalse(waits(vat, "class_" + danger.level()), "the vat waits no more");
                    long nutrient = hub.storage().tank().amount();
                    passNow(helper);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "the specimen rolled");
                    helper.assertValueEqual(nutrient - hub.storage().tank().amount(),
                            FarmsServerConfig.rollsNutrientPerRoll() * FarmsServerConfig.rollsCostPercent(danger) / 100,
                            "nutrient of one cycle of the class");
                }).thenSucceed();
    }

    /**
     * A cow with batch upgrade III whose owner lacks it rolls one kill and pays for one, and the screen counts the
     * locked card; once researched the card counts: eight kills, paid eight times.
     */
    private static void batchCard(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 2000, 5000);
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "cow", owner);
        vat.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 3));
        long perKill = FarmsServerConfig.rollsNutrientPerRoll();
        long muPerKill = FarmsServerConfig.rollsMuPerRoll();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "rolled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(vat.lockedCards(), 1, "the first slot's card is locked");
                    helper.assertValueEqual(vat.kills(), 1, "kills without the card");
                    int beef = RollGameTests.count(hub, Items.BEEF);
                    helper.assertTrue(beef >= 1 && beef <= 3, "one cow's beef, got " + beef);
                    helper.assertValueEqual(hub.storage().tank().amount(), 2000 - perKill, "nutrient for one kill");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - muPerKill, "MU for one kill");
                    helper.assertValueEqual(lockedCardsShown(helper, vat), 1, "locked cards on the screen");
                    helper.assertValueEqual(cardNoteShown(helper, vat, GelVat.UPGRADE_FIRST),
                            VatCardNote.NEEDS_RESEARCH, "the locked card's note");
                    helper.assertValueEqual(cardNoteShown(helper, vat, GelVat.UPGRADE_FIRST + 1), VatCardNote.NONE,
                            "an empty slot's note");
                    grant(helper, owner, "mobs/output_3");
                }).thenWaitUntil(() -> helper.assertValueEqual(vat.kills(), 8, "kills once researched"))
                .thenExecute(() -> {
                    helper.assertValueEqual(vat.lockedCards(), 0, "no card is locked");
                    helper.assertValueEqual(lockedCardsShown(helper, vat), 0, "locked cards on the screen");
                    helper.assertValueEqual(cardNoteShown(helper, vat, GelVat.UPGRADE_FIRST), VatCardNote.NONE,
                            "the researched card's note");
                    int before = RollGameTests.count(hub, Items.BEEF);
                    passNow(helper);
                    int beef = RollGameTests.count(hub, Items.BEEF) - before;
                    helper.assertTrue(beef >= 8 && beef <= 24, "eight cows' beef, got " + beef);
                    helper.assertValueEqual(hub.storage().tank().amount(), 2000 - 9 * perKill,
                            "nutrient for eight more kills");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - 9 * muPerKill, "MU for eight more kills");
                }).thenSucceed();
    }

    /**
     * Speed upgrade III (the second row) counts nothing until its cell is researched: the cow cycles at the normal
     * time; the completion starts the shorter cycle at once, as putting the card in does.
     */
    private static void speedCard(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "cow", owner);
        vat.slots().set(GelVat.UPGRADE_FIRST + 1, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 3));
        int cycle = RollGameTests.cycle();
        int fast = cycle * 100 / FarmsServerConfig.upgradesSpeedPercent(3);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.assertValueEqual(vat.lockedCards(), 2, "the second slot's card is locked");
                    helper.assertValueEqual(vat.speedPercent(), 100, "speed without the card");
                    long left = vat.nextRoll() - helper.getLevel().getGameTime();
                    helper.assertTrue(left > cycle - 20, "a normal cycle: " + left + " ticks left of " + cycle);
                    grant(helper, owner, "mobs/speed_2");
                }).thenWaitUntil(() -> helper.assertValueEqual(vat.speedPercent(), 500, "speed once researched"))
                .thenExecute(() -> {
                    long left = vat.nextRoll() - helper.getLevel().getGameTime();
                    helper.assertTrue(left <= fast, "the shorter cycle started: " + left + " ticks left of " + fast);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "nothing rolled early");
                }).thenSucceed();
    }

    /**
     * The GameTest data pack disables an entry that lists {@code speed_5}: speed V is open for a team without any
     * research, while speed IV in the same vat stays locked.
     */
    private static void disabledEntry(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "cow", UUID.randomUUID());
        vat.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 5));
        vat.slots().set(GelVat.UPGRADE_FIRST + 1, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 4));
        helper.assertValueEqual(vat.lockedCards(), 2, "only speed IV is locked");
        helper.assertValueEqual(vat.speedPercent(), FarmsServerConfig.upgradesSpeedPercent(5), "speed V counts");
        helper.succeed();
    }

    /** Two owners, one lab: the team that completed class III runs, the other's vat stays paused. */
    private static void secondTeam(GameTestHelper helper) {
        lab(helper, NutrientFluids.ENRICHED_SOURCE.get());
        UUID first = UUID.randomUUID();
        GelVat researched = ownedVat(helper, RollGameTests.VAT, "iron_golem", first);
        GelVat other = ownedVat(helper, RollGameTests.VAT_2, "iron_golem", UUID.randomUUID());
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(waits(researched, "class_3"), "the first vat waits");
            helper.assertTrue(waits(other, "class_3"), "the second vat waits");
        }).thenExecute(() -> grant(helper, first, "mobs/containment_2"))
                .thenWaitUntil(() -> helper.assertTrue(researched.nextRoll() >= 0, "the first team's vat runs"))
                .thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(VatStatus.of(other), VatStatus.NEEDS_RESEARCH, "the other team's status");
                    helper.assertValueEqual(other.nextRoll(), -1L, "the other team's vat has no cycle");
                    helper.assertTrue(waits(other, "class_3"), "the other team's vat still waits");
                    passNow(helper);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "only one specimen rolled");
                }).thenSucceed();
    }

    /** A paused vat saved and loaded keeps its owner, pauses again and runs once the owner's team has the class. */
    private static void savedPaused(GameTestHelper helper) {
        lab(helper, NutrientFluids.ENRICHED_SOURCE.get());
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "iron_golem", owner);
        GelVat[] loaded = new GelVat[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(waits(vat, "class_3"), "the vat waits"))
                .thenExecute(() -> {
                    loaded[0] = RollGameTests.reload(helper, vat,
                            saved -> helper.assertTrue(saved.contains("owner"), "the owner is saved"));
                    helper.assertFalse(waits(vat, "class_3"), "an unloaded vat waits no more");
                }).thenWaitUntil(() -> helper.assertTrue(waits(loaded[0], "class_3"), "the loaded vat waits"))
                .thenExecute(() -> {
                    helper.assertValueEqual(loaded[0].ownerRecord().owner(), owner, "owner after the load");
                    helper.assertValueEqual(VatStatus.of(loaded[0]), VatStatus.NEEDS_RESEARCH, "status after the load");
                    grant(helper, owner, "mobs/containment_2");
                }).thenWaitUntil(() -> helper.assertTrue(loaded[0].nextRoll() >= 0, "the loaded vat runs"))
                .thenSucceed();
    }

    /** A vat a player places belongs to that player. */
    private static void placedBy(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        try {
            helper.setBlock(RollGameTests.HUB, Blocks.STONE);
            RollGameTests.use(helper, player, new ItemStack(FarmsContent.VAT_CONTROLLER_ITEM.get()), RollGameTests.HUB);
            GelVat vat = RollGameTests.vat(helper, RollGameTests.HUB.above());
            helper.assertValueEqual(vat.ownerRecord().owner(), player.getUUID(), "owner of a placed vat");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** Research off: an unowned vat cultures class III and counts its batch card. */
    private static void off(GameTestHelper helper) {
        LabHubBlockEntity hub = lab(helper, NutrientFluids.ENRICHED_SOURCE.get());
        GelVat vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "iron_golem");
        vat.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 3));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.assertValueEqual(FarmsResearch.setting(), ResearchSetting.OFF, "the setting");
                    helper.assertValueEqual(VatStatus.of(vat), VatStatus.RUNNING, "status");
                    helper.assertValueEqual(vat.lockedCards(), 0, "no card is locked");
                    helper.assertValueEqual(cardNoteShown(helper, vat, GelVat.UPGRADE_FIRST), VatCardNote.NONE,
                            "no note with research off");
                    helper.assertValueEqual(vat.kills(), 8, "the batch card counts");
                    long nutrient = hub.storage().tank().amount();
                    passNow(helper);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "the specimen rolled");
                    helper.assertValueEqual(nutrient - hub.storage().tank().amount(),
                            8 * FarmsServerConfig.rollsNutrientPerRoll()
                                    * FarmsServerConfig.rollsCostPercent(DangerClass.III) / 100,
                            "nutrient of eight class III kills");
                }).thenSucceed();
    }

    /**
     * Milestones only: batch I (second row) and batch III (third row) are both locked at first; the second row's
     * milestone frees batch I without its cell, and the third row stays locked until its own milestone.
     */
    private static void milestones(GameTestHelper helper) {
        RollGameTests.lab(helper, 2000, 5000);
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "cow", owner);
        vat.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 1));
        vat.slots().set(GelVat.UPGRADE_FIRST + 1, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 3));
        vat.slots().set(GelVat.UPGRADE_FIRST + 2, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 2));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.assertValueEqual(FarmsResearch.setting(), ResearchSetting.MILESTONES, "the setting");
                    helper.assertValueEqual(vat.lockedCards(), 3, "both batch cards are locked");
                    helper.assertValueEqual(vat.kills(), 1, "kills without the cards");
                    helper.assertValueEqual(vat.speedPercent(), FarmsServerConfig.upgradesSpeedPercent(2),
                            "the first row needs no milestone");
                    // The cell alone opens nothing here: only rows count.
                    grant(helper, owner, "mobs/output_3");
                }).thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(vat.lockedCards(), 3, "a completed cell opens nothing");
                    grant(helper, owner, "mobs/milestone_2");
                }).thenWaitUntil(() -> helper.assertValueEqual(vat.lockedCards(), 2, "the second row is open"))
                .thenExecute(() -> {
                    helper.assertValueEqual(vat.kills(), 2, "batch I counts, batch III does not");
                    grant(helper, owner, "mobs/milestone_3");
                }).thenWaitUntil(() -> helper.assertValueEqual(vat.lockedCards(), 0, "the third row is open"))
                .thenExecute(() -> helper.assertValueEqual(vat.kills(), 10, "both batch cards count")).thenSucceed();
    }

    /**
     * A vat waiting for class III whose team has the second row's milestone but not the cell: a config change from tree
     * to milestones wakes the lab and the vat runs, with nothing granted in between.
     */
    private static void reload(GameTestHelper helper) {
        lab(helper, NutrientFluids.ENRICHED_SOURCE.get());
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "iron_golem", owner);
        grant(helper, owner, "mobs/milestone_2");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(waits(vat, "class_3"), "the vat waits"))
                .thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(vat.nextRoll(), -1L, "no cycle with the tree on");
                    FarmsServerConfig.setTestOverrides(
                            Map.of("success.curve", "1=100", "success.maxPercent", 100, "research.mode", "milestones"));
                }).thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "the config change started a cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(VatStatus.of(vat), VatStatus.RUNNING, "status with milestones only");
                    helper.assertFalse(waits(vat, "class_3"), "the vat no longer waits for the cell");
                }).thenSucceed();
    }

    /**
     * A vat waiting for class III: research turning off opens every gate, which wakes the lab, and the vat runs with
     * nothing granted.
     */
    private static void turnOff(GameTestHelper helper) {
        lab(helper, NutrientFluids.ENRICHED_SOURCE.get());
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "iron_golem", UUID.randomUUID());
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(waits(vat, "class_3"), "the vat waits"))
                .thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(vat.nextRoll(), -1L, "no cycle with the tree on");
                    FarmsServerConfig.setTestOverrides(
                            Map.of("success.curve", "1=100", "success.maxPercent", 100, "research.mode", "off"));
                }).thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "turning research off started a cycle"))
                .thenExecute(() -> {
                    helper.assertValueEqual(VatStatus.of(vat), VatStatus.RUNNING, "status with research off");
                    helper.assertFalse(waits(vat, "class_3"), "the vat no longer waits");
                }).thenSucceed();
    }

    /**
     * A vat waiting for class III wakes when its owner joins a team that has the cell: the team source answers for the
     * owner only, and {@code Teams.changed} is what a team mod calls.
     */
    private static void teamJoin(GameTestHelper helper) {
        lab(helper, NutrientFluids.ENRICHED_SOURCE.get());
        UUID owner = UUID.randomUUID();
        UUID friend = UUID.randomUUID();
        UUID team = Teams.teamOf(friend);
        TeamSource source = player -> player.equals(owner) ? Optional.of(team) : Optional.empty();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "iron_golem", owner);
        grant(helper, friend, "mobs/containment_2");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(waits(vat, "class_3"), "the vat waits"))
                .thenIdle(5).thenExecute(() -> {
                    helper.assertValueEqual(vat.nextRoll(), -1L, "no cycle on the owner's own team");
                    Teams.register(source);
                    Teams.changed(owner);
                }).thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "joining the team started a cycle"))
                .thenExecute(() -> {
                    Teams.unregister(source);
                    helper.assertValueEqual(VatStatus.of(vat), VatStatus.RUNNING, "status on the new team");
                    helper.assertFalse(waits(vat, "class_3"), "the vat waits no more");
                }).thenSucceed();
    }

    /**
     * Two locked cards, a batch card (first slot, needs {@code mobs/output_3}) and a speed card (second slot, needs
     * {@code mobs/speed_2}): researching the second one first still wakes the vat, which counts the speed card and not
     * the batch card with no pass run by hand; then the batch cell opens the batch card.
     */
    private static void twoCards(GameTestHelper helper) {
        RollGameTests.lab(helper, 2000, 5000);
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "cow", owner);
        vat.slots().set(GelVat.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.BATCH, 3));
        vat.slots().set(GelVat.UPGRADE_FIRST + 1, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 3));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.assertValueEqual(vat.lockedCards(), 3, "both cards are locked");
                    helper.assertValueEqual(vat.speedPercent(), 100, "speed without the card");
                    grant(helper, owner, "mobs/speed_2");
                }).thenIdle(10).thenExecute(() -> {
                    // The cycle is far longer than the wait: only the completion's wake can have shown this.
                    helper.assertTrue(vat.nextRoll() - helper.getLevel().getGameTime() > 20, "mid-cycle");
                    helper.assertValueEqual(vat.speedPercent(), 500, "speed once researched");
                    helper.assertValueEqual(vat.lockedCards(), 1, "only the batch card is locked");
                    helper.assertValueEqual(vat.kills(), 1, "kills without the batch card");
                    grant(helper, owner, "mobs/output_3");
                }).thenWaitUntil(() -> helper.assertValueEqual(vat.kills(), 8, "kills once researched"))
                .thenExecute(() -> helper.assertValueEqual(vat.lockedCards(), 0, "no card is locked")).thenSucceed();
    }

    /**
     * A vat saved on Boost whose owner lacks the rate runs Normal: the cycle and the nutrient are Normal's, the screen
     * says why, and the switch refuses the rate. Completing the cell wakes the vat, which starts a boosted cycle by
     * itself.
     */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static void rateLocked(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 2000, 5000);
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "cow", owner);
        vat.setChosenRate(RateMode.BOOST);
        int cycle = RollGameTests.cycle();
        int fast = cycle * 100 / FarmsServerConfig.ratesBoostSpeedPercent();
        long normal = FarmsServerConfig.rollsNutrientPerRoll() * FarmsServerConfig.rollsCostPercent(DangerClass.I)
                / 100;
        long[] before = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.assertValueEqual(vat.chosenRate(), RateMode.BOOST, "the saved rate is kept");
                    helper.assertValueEqual(vat.rateMode(), RateMode.NORMAL, "the vat runs Normal");
                    helper.assertTrue(vat.isRateLocked(), "the vat says the rate is locked");
                    helper.assertFalse(vat.isBoosting(), "not boosting");
                    helper.assertTrue(waits(vat, "rate_boost"), "the vat waits for the rate");
                    long left = vat.nextRoll() - helper.getLevel().getGameTime();
                    helper.assertTrue(left > cycle - 20 && left <= cycle, "a normal cycle: " + left + " of " + cycle);
                    helper.assertValueEqual(rateNoteShown(helper, vat), VatRateNote.BOOST_LOCKED,
                            "the rate line on the screen");
                    vat.setRateMode(RateMode.AUTO);
                    helper.assertValueEqual(vat.chosenRate(), RateMode.BOOST, "the switch refuses a locked rate");
                    before[0] = hub.storage().tank().amount();
                    passNow(helper);
                    helper.assertValueEqual(before[0] - hub.storage().tank().amount(), normal,
                            "the nutrient of a Normal cycle");
                    grant(helper, owner, "mobs/output_2");
                })
                .thenWaitUntil(
                        () -> helper.assertValueEqual(vat.rateMode(), RateMode.BOOST, "the rate once researched"))
                .thenExecute(() -> {
                    helper.assertFalse(vat.isRateLocked(), "no longer locked");
                    helper.assertFalse(waits(vat, "rate_boost"), "the vat waits no more");
                    helper.assertTrue(vat.isBoosting(), "the next cycle is boosted");
                    long left = vat.nextRoll() - helper.getLevel().getGameTime();
                    helper.assertTrue(left <= fast, "the boosted cycle started: " + left + " of " + fast);
                    helper.assertValueEqual(rateNoteShown(helper, vat), VatRateNote.BOOSTING, "the rate line");
                    before[0] = hub.storage().tank().amount();
                    passNow(helper);
                    helper.assertValueEqual(before[0] - hub.storage().tank().amount(),
                            normal * FarmsServerConfig.ratesBoostNutrientPercent() / 100,
                            "the nutrient of a boosted cycle");
                }).thenSucceed();
    }

    /**
     * Without the experience store a vat's kills store none; the completion wakes the vat and the next cycle stores
     * what the cow's kill is worth.
     */
    private static void xpStore(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 2000, 5000);
        UUID owner = UUID.randomUUID();
        GelVat vat = ownedVat(helper, RollGameTests.VAT, "cow", owner);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.assertFalse(vat.storesXp(), "the vat stores no experience");
                    helper.assertTrue(waits(vat, "xp_store"), "the vat waits for the store");
                    passNow(helper);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "the cycle rolled");
                    helper.assertValueEqual(hub.storedXp(), 0, "no experience while locked");
                    grant(helper, owner, "mobs/output_3");
                }).thenWaitUntil(() -> helper.assertTrue(vat.storesXp(), "the store is researched")).thenExecute(() -> {
                    helper.assertFalse(waits(vat, "xp_store"), "the vat waits no more");
                    passNow(helper);
                    helper.assertTrue(hub.storedXp() > 0, "experience once researched, got " + hub.storedXp());
                }).thenSucceed();
    }

    /**
     * A sampler holding scan speed II and range III acts as the highest tier its holder's team has researched: none,
     * then II of both once the sampling cell is done (it grants range II and scan speed I and II). The sample in
     * progress keeps the duration it started with.
     */
    private static void samplerUpgrade(GameTestHelper helper) {
        ServerPlayer player = RollGameTests.player(helper);
        try {
            ItemStack sampler = new ItemStack(FarmsContent.SAMPLER.get());
            SamplerUpgrades.setTier(sampler, SamplerUpgrades.Kind.SPEED, 2);
            SamplerUpgrades.setTier(sampler, SamplerUpgrades.Kind.RANGE, 3);
            player.setPos(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
            player.setItemInHand(InteractionHand.MAIN_HAND, sampler);
            // A mock player is not ticked: let it take the range upgrade's attribute modifier.
            AttributeInstance range = player.getAttributes().getInstance(Attributes.ENTITY_INTERACTION_RANGE);
            if (range == null) {
                throw new net.minecraft.gametest.framework.GameTestAssertException("no interaction range");
            }
            range.addTransientModifier(new AttributeModifier(MaxtechFarms.id("sampler_range_upgrade"),
                    SamplerUpgrades.rangeBonusPercent(3) / 100.0, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
            player.getInventory().setItem(1, new ItemStack(FarmsContent.VIAL.get(), 4));
            Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(3.5, 1, 1.5));
            // Base reach is 3: tier I (+50%) reaches 4.5, tier II (+100%) 6. The far zombie is between.
            Zombie far = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(7.0, 1, 1.5));
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, SamplerUpgrades.Kind.RANGE, 3), 1,
                    "range tier before research: only the first has no gate");
            helper.assertFalse(
                    SamplerItem.startSampling(player, InteractionHand.MAIN_HAND, far, false).consumesAction(),
                    "far mob refused while the range cell is locked");
            helper.assertValueEqual(started(helper, player, zombie), SamplerItem.BASE_USE_TICKS,
                    "scan duration before research");
            grant(helper, player.getUUID(), "mobs/sampling_2");
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, SamplerUpgrades.Kind.RANGE, 3), 2,
                    "range tier once II is researched");
            helper.assertValueEqual(SamplerUpgrades.researchedTier(player, SamplerUpgrades.Kind.SPEED, 2), 2,
                    "scan speed tier once researched");
            helper.assertValueEqual(started(helper, player, zombie), SamplerUpgrades.useTicks(sampler, 2),
                    "scan duration once researched");
            helper.assertValueEqual(started(helper, player, far), SamplerUpgrades.useTicks(sampler, 2),
                    "far mob sampled once the range cell is researched");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** Starts a sample of {@code zombie} and returns its duration; stops it again. */
    private static int started(GameTestHelper helper, ServerPlayer player, Zombie zombie) {
        player.stopUsingItem();
        helper.assertTrue(SamplerItem.startSampling(player, InteractionHand.MAIN_HAND, zombie, false).consumesAction(),
                "sampling started");
        int ticks = player.getUseItem().getUseDuration(player);
        player.stopUsingItem();
        return ticks;
    }

    /**
     * The tree's registry holds every shipped entry as written, each cell of rows II and III requires the cell above
     * it, and the index grants each gated unlock from its cell.
     */
    private static void registry(GameTestHelper helper) {
        Registry<ResearchEntry> registry = helper.getLevel().registryAccess()
                .registryOrThrow(FarmsResearch.TREE.registryKey());
        Map<ResourceLocation, ResearchEntry> shipped = ResearchEntries.all();
        helper.assertValueEqual(shipped.size(), 56, "shipped entries, Mobs, Minerals, Crops and Animals");
        for (Map.Entry<ResourceLocation, ResearchEntry> entry : shipped.entrySet()) {
            helper.assertValueEqual(registry.get(entry.getKey()), entry.getValue(), "entry " + entry.getKey());
        }
        ResearchTree index = Research.data(helper.getLevel().getServer(), FarmsResearch.TREE).index();
        for (String column : ResearchEntries.COLUMNS) {
            for (int row = FarmsResearch.FIRST_ROW + 1; row <= FarmsResearch.LAST_ROW; row++) {
                ResearchTree.Entry cell = index.entry(ResearchEntries.cell(ResearchEntries.MOBS, column, row))
                        .orElseThrow();
                List<ResourceLocation> requires = cell.requires().stream().map(ResearchTree.Entry::id).toList();
                helper.assertTrue(requires.contains(ResearchEntries.cell(ResearchEntries.MOBS, column, row - 1)),
                        cell.id() + " requires the cell above");
                helper.assertTrue(requires.contains(FarmsGate.milestone(ResearchEntries.MOBS, row)),
                        cell.id() + " requires its row's milestone");
                helper.assertFalse(cell.start(), cell.id() + " is not complete from the start");
            }
            helper.assertTrue(index.entry(ResearchEntries.cell(ResearchEntries.MOBS, column, FarmsResearch.FIRST_ROW))
                    .orElseThrow().start(), "the first row of " + column + " is complete from the start");
        }
        helper.assertValueEqual(
                index.granting(MaxtechFarms.id("class_3")).stream().map(ResearchTree.Entry::id).toList(),
                List.of(MaxtechFarms.id("mobs/containment_2")), "what grants class III");
        helper.assertValueEqual(
                index.granting(MaxtechFarms.id("batch_4")).stream().map(ResearchTree.Entry::id).toList(),
                List.of(MaxtechFarms.id("mobs/output_3")), "what grants batch IV");
        helper.assertValueEqual(
                index.granting(MaxtechFarms.id("mineral_advanced")).stream().map(ResearchTree.Entry::id).toList(),
                List.of(MaxtechFarms.id("minerals/containment_3")), "what grants End minerals");
        helper.assertValueEqual(
                index.granting(MaxtechFarms.id("mineral_enriched")).stream().map(ResearchTree.Entry::id).toList(),
                List.of(MaxtechFarms.id("minerals/containment_2")), "what grants Nether minerals");
        helper.succeed();
    }

    /** A lab as {@link RollGameTests#lab}, with {@code medium} in the hub's tank. */
    private static LabHubBlockEntity lab(GameTestHelper helper, Fluid medium) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 0, 100_000);
        hub.storage().tank().set(FluidKey.of(medium), 8000);
        return hub;
    }

    private static GelVat ownedVat(GameTestHelper helper, BlockPos pos, String mob, UUID owner) {
        GelVat vat = RollGameTests.vatAt(helper, pos, mob);
        ItemStack specimen = vat.take();
        vat.setOwner(GelVat.ownedBy(owner));
        vat.setSpecimen(specimen);
        return vat;
    }

    /** Completes {@code entry} for {@code owner}'s team as the grant command does. */
    private static void grant(GameTestHelper helper, UUID owner, String entry) {
        Research.Result result = Research.grant(Research.team(helper.getLevel().getServer(), FarmsResearch.TREE, owner),
                MaxtechFarms.id(entry));
        helper.assertValueEqual(result, Research.Result.DONE, "granting " + entry);
    }

    private static boolean waits(GelVat vat, String unlock) {
        return Waiters.isWaiting(ResearchTrees.gate(FarmsResearch.TREE, MaxtechFarms.id(unlock)), vat);
    }

    /** Runs one pass of the lab now with every vat due. */
    private static void passNow(GameTestHelper helper) {
        LabRolls rolls = RollGameTests.rolls(helper);
        long now = helper.getLevel().getGameTime();
        rolls.setNextRolls(now);
        rolls.runNow(now);
    }

    /** The rate line a client's vat screen gets. */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static VatRateNote rateNoteShown(GameTestHelper helper, GelVat vat) {
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        try (MenuTesting.Session<GelVat> session = MenuTesting.open(VatMenu.SWITCH.definition, player, vat)) {
            session.tick();
            return session.clientValues().get(VatMenu.SWITCH.rateNote);
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    /** The note of upgrade slot {@code slot} a client's vat screen gets. */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static VatCardNote cardNoteShown(GameTestHelper helper, GelVat vat, int slot) {
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        try (MenuTesting.Session<GelVat> session = MenuTesting.open(VatMenu.SWITCH.definition, player, vat)) {
            session.tick();
            return VatMenu.SWITCH.cardNotes.get(session.clientValues(), slot);
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    /** The locked card count a client's vat screen gets. */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static int lockedCardsShown(GameTestHelper helper, GelVat vat) {
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        try (MenuTesting.Session<GelVat> session = MenuTesting.open(VatMenu.SWITCH.definition, player, vat)) {
            session.tick();
            return session.clientValues().get(VatMenu.SWITCH.lockedCards);
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }
}
