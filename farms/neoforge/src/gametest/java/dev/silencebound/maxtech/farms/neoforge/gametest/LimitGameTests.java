package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.CycleNumbers;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.vat.GelVatBlockEntity;
import dev.silencebound.maxtech.farms.vat.VatStatus;
import dev.silencebound.maxtech.farms.vat.VatUpgradeItem;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Server limits (Farms PRD 9), each off by default and each tested on: diminishing returns lower the yield of the
 * second vat on one mob, the most vats per lab refuses the newest vat with a state line, the cycle floor clamps short
 * cycles, the yield multiplier scales the drops, experience drops as orbs when on and not by default, and player-kill
 * drops off disable the player-kill upgrades. The vial count is a config value too. Rolls are free and always succeed,
 * and passes run directly with batch upgrade IV (16 kills), so the counts are large.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class LimitGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final String OPTIONS = "success.curve;success.maxPercent;rolls.nutrientPerRoll;rolls.muPerRoll;"
            + "danger.basicMaxClass";
    private static final String VALUES = "1=100;100;0;0;5";
    /** Passes the statistical tests run: 20 passes of 16 kills of a cow, 2 beef a kill on average. */
    private static final int PASSES = 20;
    private static final ResourceLocation VIAL_RECIPE = MaxtechFarms.id("vial_from_iron_nugget");
    private static final Map<String, Test> TESTS = Map.ofEntries(
            Map.entry("limits_off_by_default", new Test(LimitGameTests::offByDefault, "", "")),
            Map.entry("limits_diminishing_returns",
                    new Test(LimitGameTests::diminishingReturns, ";limits.diminishingPercent", ";50")),
            Map.entry("limits_max_vats_per_lab",
                    new Test(LimitGameTests::maxVatsPerLab, ";limits.maxVatsPerLab", ";1")),
            Map.entry("limits_cycle_floor", new Test(LimitGameTests::cycleFloor, ";limits.minCycleSeconds", ";60")),
            Map.entry("limits_yield_multiplier",
                    new Test(LimitGameTests::yieldMultiplier, ";limits.yieldMultiplier", ";2.0")),
            Map.entry("limits_xp_drops", new Test(LimitGameTests::xpDrops, ";limits.xpDrops", ";true")),
            Map.entry("limits_player_kill_off",
                    new Test(LimitGameTests::playerKillOff, ";limits.playerKillDrops;upgrades.playerKillPercent",
                            ";false;10")),
            Map.entry("limits_vials_per_craft",
                    new Test(LimitGameTests::vialsPerCraft, ";sampler.vialsPerCraft", ";6")));

    private LimitGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            Consumer<GameTestHelper> function = test.getValue().function();
            event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                    MaxtechFarms.id(test.getKey()), () -> function);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            String name = test.getKey();
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(name),
                    new FarmsConfigEnvironment(name, OPTIONS + test.getValue().options(),
                            VALUES + test.getValue().values()));
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(ResourceKey.create(
                            dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(name)), new TestData<>(environment, STRUCTURE, 200, 0, true)));
        }
    }

    /**
     * With the presets' limits: two cows yield the same (about 1280 beef in 20 passes), a speed V cycle is not clamped,
     * no experience drops, the second vat runs and vials come four to a craft.
     */
    private static void offByDefault(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        GelVatBlockEntity first = DropTierGameTests.vat(helper, RollGameTests.VAT, "cow", 0);
        GelVatBlockEntity second = DropTierGameTests.vat(helper, RollGameTests.VAT_2, "cow", 0);
        DropTierGameTests.whenRolling(helper, hub, () -> {
            int beef = DropTierGameTests.passes(helper, hub, PASSES).getOrDefault(Items.BEEF, 0);
            // 640 kills at 2 beef each on average, standard deviation about 21.
            helper.assertTrue(beef >= 1150 && beef <= 1410, "beef of two full cows, got " + beef);
            helper.assertValueEqual(RollGameTests.rolls(helper).xpAwarded(), 0L, "experience");
            helper.assertTrue(orbs(helper).isEmpty(), "no experience orb");
            helper.assertValueEqual(VatStatus.of(second), VatStatus.RUNNING, "the second vat's state");
            helper.assertValueEqual(VatStatus.of(first), VatStatus.RUNNING, "the first vat's state");
            helper.assertValueEqual(CycleNumbers.cycleTicks(DangerClass.I, false, 2000, 1), 20, "speed V's cycle");
            helper.assertValueEqual(vials(helper), 4, "vials per craft");
        });
    }

    /** At 50 %, the second cow yields half: about 960 beef in 20 passes, where two full cows give about 1280. */
    private static void diminishingReturns(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        DropTierGameTests.vat(helper, RollGameTests.VAT, "cow", 0);
        DropTierGameTests.vat(helper, RollGameTests.VAT_2, "cow", 0);
        DropTierGameTests.whenRolling(helper, hub, () -> {
            int beef = DropTierGameTests.passes(helper, hub, PASSES).getOrDefault(Items.BEEF, 0);
            helper.assertTrue(beef >= 860 && beef <= 1060, "beef of one and a half cows, got " + beef);
        });
    }

    /** With at most one vat, the vat added second shows the lab full and never rolls. */
    private static void maxVatsPerLab(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        GelVatBlockEntity first = DropTierGameTests.vat(helper, RollGameTests.VAT, "cow", 0);
        GelVatBlockEntity[] second = new GelVatBlockEntity[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(first.lab().isPresent(), "the first vat joined"))
                .thenExecute(() -> second[0] = DropTierGameTests.vat(helper, RollGameTests.VAT_2, "chicken", 0))
                .thenWaitUntil(() -> helper.assertTrue(second[0].lab().isPresent(), "the second vat joined"))
                .thenExecute(() -> {
                    helper.assertValueEqual(VatStatus.of(second[0]), VatStatus.LAB_FULL, "the second vat's state");
                    helper.assertValueEqual(VatStatus.of(first), VatStatus.RUNNING, "the first vat's state");
                    long before = RollGameTests.rolls(helper).rolled();
                    Map<Item, Integer> drops = DropTierGameTests.passes(helper, hub, 3);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled() - before, 3L, "one vat rolled");
                    helper.assertValueEqual(drops.getOrDefault(Items.CHICKEN, 0), 0, "chicken of the refused vat");
                    helper.assertTrue(drops.getOrDefault(Items.BEEF, 0) > 0, "beef of the first vat");
                }).thenSucceed();
    }

    /** A 60 s floor clamps a class I cycle (400 ticks, 20 with speed V) to 1200 ticks, on the screen and in the lab. */
    private static void cycleFloor(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 0);
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, RollGameTests.VAT, "cow");
        vat.slots().set(GelVatBlockEntity.UPGRADE_FIRST, UpgradeGameTests.upgrade(VatUpgradeItem.Kind.SPEED, 5));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    helper.assertValueEqual(CycleNumbers.cycleTicks(DangerClass.I, false, vat.speedPercent(), 1), 1200,
                            "the clamped cycle");
                    long left = vat.nextRoll() - helper.getLevel().getGameTime();
                    helper.assertTrue(left > 400 && left <= 1200, "the lab's cycle is clamped, " + left + " left");
                }).thenSucceed();
    }

    /** At 2.0, one cow's 16 kills become 32: about 1280 beef in 20 passes instead of 640. */
    private static void yieldMultiplier(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        DropTierGameTests.vat(helper, RollGameTests.VAT, "cow", 0);
        DropTierGameTests.whenRolling(helper, hub, () -> {
            int beef = DropTierGameTests.passes(helper, hub, PASSES).getOrDefault(Items.BEEF, 0);
            helper.assertTrue(beef >= 1150 && beef <= 1410, "beef of 32 kills a pass, got " + beef);
        });
    }

    /** Experience on: 16 cow kills a pass give 1 to 3 each, as orbs above the hub. */
    private static void xpDrops(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        DropTierGameTests.vat(helper, RollGameTests.VAT, "cow", 0);
        DropTierGameTests.whenRolling(helper, hub, () -> {
            DropTierGameTests.passes(helper, hub, 2);
            long xp = RollGameTests.rolls(helper).xpAwarded();
            helper.assertTrue(xp >= 32 && xp <= 96, "experience of 32 cow kills, got " + xp);
            helper.assertTrue(!orbs(helper).isEmpty(), "experience orbs above the hub");
        });
    }

    /** Player-kill drops off: three cards at 10 % roll no skull in 800 kills, where about 80 would come. */
    private static void playerKillOff(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        DropTierGameTests.vat(helper, RollGameTests.VAT, "wither_skeleton", 3);
        DropTierGameTests.whenRolling(helper, hub, () -> {
            Map<Item, Integer> drops = DropTierGameTests.passes(helper, hub, 50);
            helper.assertValueEqual(drops.getOrDefault(Items.WITHER_SKELETON_SKULL, 0), 0, "skulls");
            helper.assertTrue(drops.getOrDefault(Items.BONE, 0) > 0, "bones roll");
        });
    }

    /** The vial recipe makes the configured six. */
    private static void vialsPerCraft(GameTestHelper helper) {
        helper.assertValueEqual(FarmsServerConfig.samplerVialsPerCraft(), 6, "the config");
        helper.assertValueEqual(vials(helper), 6, "vials per craft");
        helper.succeed();
    }

    /** The count the iron vial recipe gives for a glass bottle and an iron nugget, after checking it matches. */
    private static int vials(GameTestHelper helper) {
        RecipeHolder<?> holder = helper.getLevel().getServer().getRecipeManager().byKey(VIAL_RECIPE).orElseThrow();
        if (!(holder.value() instanceof CraftingRecipe recipe)) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("not a crafting recipe: " + holder);
        }
        CraftingInput input = CraftingInput.of(2, 1,
                List.of(new ItemStack(Items.GLASS_BOTTLE), new ItemStack(Items.IRON_NUGGET)));
        helper.assertTrue(recipe.matches(input, helper.getLevel()), "the recipe matches");
        ItemStack result = recipe.assemble(input, helper.getLevel().registryAccess());
        helper.assertValueEqual(result.getCount(), recipe.getResultItem(helper.getLevel().registryAccess()).getCount(),
                "shown and made");
        return result.getCount();
    }

    private static List<ExperienceOrb> orbs(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ExperienceOrb.class,
                new AABB(helper.absolutePos(RollGameTests.VAT)).inflate(16));
    }

    private record Test(Consumer<GameTestHelper> function, String options, String values) {
    }
}
