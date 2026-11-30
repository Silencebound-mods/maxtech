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
import java.util.UUID;
import java.util.function.Consumer;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.VialRecipe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Server limits (Farms PRD 9), each off by default and each tested on: diminishing returns lower the yield of the
 * second vat on one mob, the most vats per lab refuses the newest vat with a state line, the cycle floor clamps short
 * cycles, the yield multiplier scales the drops, experience is stored in the hub when on (capped, taken by a sneaking
 * player) and not by default, and player-kill drops off disable the player-kill upgrades. The vial count is a config
 * value too. Rolls are free and always succeed, and passes run directly with batch upgrade IV (16 kills), so the counts
 * are large.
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
                    new Test(LimitGameTests::vialsPerCraft, ";sampler.vialsPerCraft", ";6")),
            Map.entry("limits_xp_capacity",
                    new Test(LimitGameTests::xpCapacity, ";limits.xpDrops;limits.xpCapacity", ";true;40")),
            Map.entry("limits_player_kill_default",
                    new Test(LimitGameTests::playerKillDefault, ";upgrades.playerKillPercent", ";10")),
            Map.entry("limits_same_mob_owner_ranks", new Test(LimitGameTests::sameMobOwnerRanks, "", "")),
            Map.entry("limits_max_vats_save_load",
                    new Test(LimitGameTests::maxVatsSaveLoad, ";limits.maxVatsPerLab", ";2")),
            Map.entry("limits_config_change_wakes_lab",
                    new Test(LimitGameTests::configChangeWakesLab, ";limits.maxVatsPerLab", ";1")),
            Map.entry("limits_vial_codec_round_trip", new Test(LimitGameTests::vialCodecRoundTrip, "", "")));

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
            helper.assertValueEqual(hub.storedXp(), 0, "stored experience");
            helper.assertTrue(orbs(helper).isEmpty(), "no experience orb");
            helper.assertTrue(FarmsServerConfig.limitsPlayerKillDrops(), "player-kill drops on by default");
            helper.assertValueEqual(VatStatus.of(second), VatStatus.RUNNING, "the second vat's state");
            helper.assertValueEqual(VatStatus.of(first), VatStatus.RUNNING, "the first vat's state");
            helper.assertValueEqual(CycleNumbers.cycleTicks(DangerClass.I, false, 2000, 1), 20, "speed V's cycle");
            helper.assertValueEqual(vials(helper), 4, "vials per craft");
        });
    }

    /** At 50 %, the second cow yields half: about 960 beef in 20 passes, where two full cows give about 1280. */
    private static void diminishingReturns(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        // An owner of their own: cows of other tests' structures, left in the level, are unowned.
        UUID owner = UUID.randomUUID();
        DropTierGameTests.vat(helper, RollGameTests.VAT, "cow", 0).setOwner(owner);
        DropTierGameTests.vat(helper, RollGameTests.VAT_2, "cow", 0).setOwner(owner);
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

    /**
     * Experience on: 16 cow kills a pass give 1 to 3 each, stored in the hub with no orb in the world, saved with it,
     * and a sneaking player with an empty hand takes it all.
     */
    private static void xpDrops(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        DropTierGameTests.vat(helper, RollGameTests.VAT, "cow", 0);
        DropTierGameTests.whenRolling(helper, hub, () -> {
            DropTierGameTests.passes(helper, hub, 2);
            int xp = hub.storedXp();
            helper.assertTrue(xp >= 32 && xp <= 96, "experience of 32 cow kills, got " + xp);
            helper.assertValueEqual((long) xp, RollGameTests.rolls(helper).xpAwarded(), "all of it stored");
            helper.assertTrue(orbs(helper).isEmpty(), "no experience orb");
            helper.assertValueEqual(hub.saveCustomOnly(helper.getLevel().registryAccess()).getInt("xp"), xp,
                    "the saved experience");
            ServerPlayer player = RollGameTests.player(helper);
            player.setShiftKeyDown(true);
            RollGameTests.use(helper, player, ItemStack.EMPTY, RollGameTests.HUB);
            helper.assertValueEqual(player.totalExperience, xp, "the player's experience");
            helper.assertValueEqual(hub.storedXp(), 0, "the hub's experience after");
        });
    }

    /** A hub stores at most limits.xpCapacity: 64 or more points of 64 kills fill 40 and the rest is lost. */
    private static void xpCapacity(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        DropTierGameTests.vat(helper, RollGameTests.VAT, "cow", 0);
        DropTierGameTests.whenRolling(helper, hub, () -> {
            DropTierGameTests.passes(helper, hub, 4);
            helper.assertValueEqual(hub.storedXp(), 40, "stored experience at the cap");
        });
    }

    /** With the default switch, three cards at 10 % roll skulls (about 80 in 800 kills). */
    private static void playerKillDefault(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        DropTierGameTests.vat(helper, RollGameTests.VAT, "wither_skeleton", 3);
        DropTierGameTests.whenRolling(helper, hub, () -> {
            int skulls = DropTierGameTests.passes(helper, hub, 50).getOrDefault(Items.WITHER_SKELETON_SKULL, 0);
            helper.assertTrue(skulls >= 45 && skulls <= 125, "skulls with the switch on, got " + skulls);
        });
    }

    /**
     * Ranks count an owner's vats on one mob in placement order across labs (a vat in no lab too), apart for another
     * mob or owner, and follow removal and emptying.
     */
    private static void sameMobOwnerRanks(GameTestHelper helper) {
        UUID a = UUID.fromString("00000000-0000-0000-0000-00000000000a");
        UUID b = UUID.fromString("00000000-0000-0000-0000-00000000000b");
        RollGameTests.lab(helper, 1000, 0);
        GelVatBlockEntity[] vats = new GelVatBlockEntity[5];
        helper.startSequence().thenExecute(() -> vats[0] = owned(helper, RollGameTests.VAT, "cow", a)).thenIdle(1)
                .thenExecute(() -> vats[1] = owned(helper, new BlockPos(5, 1, 2), "cow", a)).thenIdle(1)
                .thenExecute(() -> {
                    vats[2] = owned(helper, RollGameTests.VAT_2, "cow", a);
                    vats[3] = owned(helper, new BlockPos(5, 1, 0), "chicken", a);
                    vats[4] = owned(helper, new BlockPos(6, 1, 1), "cow", b);
                }).thenIdle(1).thenExecute(() -> {
                    helper.assertValueEqual(vats[0].sameMobRank(), 0, "the first cow");
                    helper.assertValueEqual(vats[1].sameMobRank(), 1, "the second cow, in no lab");
                    helper.assertValueEqual(vats[2].sameMobRank(), 2, "the third cow");
                    helper.assertValueEqual(vats[3].sameMobRank(), 0, "a chicken");
                    helper.assertValueEqual(vats[4].sameMobRank(), 0, "another owner's cow");
                    helper.setBlock(RollGameTests.VAT, Blocks.AIR);
                    helper.assertValueEqual(vats[1].sameMobRank(), 0, "the second cow after the first is gone");
                    helper.assertValueEqual(vats[2].sameMobRank(), 1, "the third cow after the first is gone");
                    vats[1].setSpecimen(ItemStack.EMPTY);
                    helper.assertValueEqual(vats[2].sameMobRank(), 0, "the third cow after the second is emptied");
                }).thenSucceed();
    }

    /**
     * At most two vats: the third placed is the one refused, and still after the three are saved and loaded again in
     * the other order (the lab orders by placement, not by where it finds them).
     */
    private static void maxVatsSaveLoad(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 0);
        BlockPos third = new BlockPos(2, 1, 0);
        BlockPos[] at = {RollGameTests.VAT, RollGameTests.VAT_2, third};
        GelVatBlockEntity[] vats = new GelVatBlockEntity[3];
        CompoundTag[] saved = new CompoundTag[3];
        helper.startSequence().thenExecute(() -> vats[0] = RollGameTests.vatAt(helper, at[0], "cow")).thenIdle(1)
                .thenExecute(() -> vats[1] = RollGameTests.vatAt(helper, at[1], "cow")).thenIdle(1)
                .thenExecute(() -> vats[2] = RollGameTests.vatAt(helper, at[2], "cow"))
                .thenWaitUntil(() -> helper.assertTrue(vats[2].lab().isPresent(), "the third vat joined"))
                .thenExecute(() -> {
                    assertStates(vats, "before the reload");
                    for (int i = 0; i < 3; i++) {
                        saved[i] = vats[i].saveWithFullMetadata(helper.getLevel().registryAccess());
                        helper.setBlock(at[i], Blocks.AIR);
                    }
                    for (int i = 2; i >= 0; i--) {
                        helper.setBlock(at[i], FarmsContent.GEL_VAT.get());
                        BlockPos pos = helper.absolutePos(at[i]);
                        BlockEntity loaded = BlockEntity.loadStatic(pos, helper.getLevel().getBlockState(pos), saved[i],
                                helper.getLevel().registryAccess());
                        helper.getLevel().setBlockEntity(java.util.Objects.requireNonNull(loaded, "a vat"));
                    }
                }).thenWaitUntil(() -> {
                    for (int i = 0; i < 3; i++) {
                        vats[i] = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper,
                                at[i], GelVatBlockEntity.class);
                        helper.assertTrue(vats[i].lab().isPresent(), "vat " + i + " joined again");
                    }
                }).thenExecute(() -> assertStates(vats, "after the reload")).thenSucceed();
    }

    private static void assertStates(GelVatBlockEntity[] vats, String when) {
        for (int i = 0; i < 3; i++) {
            VatStatus expected = i < 2 ? VatStatus.RUNNING : VatStatus.LAB_FULL;
            if (VatStatus.of(vats[i]) != expected) {
                throw new net.minecraft.gametest.framework.GameTestAssertException(
                        "vat " + i + " " + when + ": " + VatStatus.of(vats[i]) + ", expected " + expected);
            }
        }
    }

    /**
     * A lab whose only allowed vat is empty waits for an event; raising limits.maxVatsPerLab wakes it, and the second
     * vat starts its cycle.
     */
    private static void configChangeWakesLab(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 0);
        GelVatBlockEntity empty = RollGameTests.vatAt(helper, RollGameTests.VAT, null);
        GelVatBlockEntity[] cow = new GelVatBlockEntity[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(empty.lab().isPresent(), "the empty vat joined"))
                .thenIdle(1).thenExecute(() -> cow[0] = RollGameTests.vatAt(helper, RollGameTests.VAT_2, "cow"))
                .thenWaitUntil(() -> helper.assertTrue(cow[0].lab().isPresent(), "the cow joined")).thenIdle(20)
                .thenExecute(() -> {
                    helper.assertValueEqual(cow[0].nextRoll(), -1L, "no cycle beyond the limit");
                    Map<String, Object> raised = new java.util.HashMap<>();
                    String[] paths = OPTIONS.split(";", -1);
                    String[] values = VALUES.split(";", -1);
                    for (int i = 0; i < paths.length; i++) {
                        raised.put(paths[i], i == 0 ? values[i] : Integer.parseInt(values[i]));
                    }
                    raised.put("limits.maxVatsPerLab", 0);
                    FarmsServerConfig.setTestOverrides(raised);
                }).thenWaitUntil(() -> helper.assertTrue(cow[0].nextRoll() >= 0, "the cow's cycle started"))
                .thenSucceed();
    }

    /** The vial recipe survives the JSON and network codecs as a vial recipe with its inputs. */
    private static void vialCodecRoundTrip(GameTestHelper helper) {
        RecipeHolder<?> holder = helper.getLevel().getServer().getRecipeManager().byKey(VIAL_RECIPE).orElseThrow();
        Recipe<?> recipe = holder.value();
        helper.assertTrue(recipe instanceof VialRecipe, "a vial recipe: " + recipe);
        var registries = helper.getLevel().registryAccess();
        com.google.gson.JsonElement json = Recipe.CODEC
                .encodeStart(registries.createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), recipe)
                .getOrThrow();
        helper.assertValueEqual(json.getAsJsonObject().get("type").getAsString(), "maxtech_farms:vial", "type");
        Recipe<?> fromJson = Recipe.CODEC
                .parse(registries.createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), json)
                .getOrThrow();
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), registries);
        Recipe.STREAM_CODEC.encode(buf, recipe);
        Recipe<?> fromNetwork = Recipe.STREAM_CODEC.decode(buf);
        for (Recipe<?> copy : List.of(fromJson, fromNetwork)) {
            helper.assertTrue(copy instanceof VialRecipe, "decoded as a vial recipe: " + copy);
            helper.assertValueEqual(copy.getIngredients().size(), 2, "ingredients");
            helper.assertTrue(copy.getIngredients().get(1).test(new ItemStack(Items.IRON_NUGGET)), "the nugget");
            helper.assertValueEqual(copy.getResultItem(registries).getCount(), 4, "vials per craft");
        }
        helper.succeed();
    }

    private static GelVatBlockEntity owned(GameTestHelper helper, BlockPos pos, String mob, UUID owner) {
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, pos, mob);
        vat.setOwner(owner);
        return vat;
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
