package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.neoforge.SamplerScanSync;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.sampler.SamplerScan;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgradeRecipe;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.lib.api.energy.EnergyNetworks;
import dev.silencebound.maxtech.farms.neoforge.SamplerEnergyHandler;
import dev.silencebound.maxtech.lib.api.energy.FeRate;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import net.neoforged.neoforge.event.EventHooks;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import dev.silencebound.maxtech.lib.shim.transfer.access.ItemAccess;
import dev.silencebound.maxtech.lib.shim.transfer.energy.EnergyHandler;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;

/**
 * The sampler on a zombie next to a mock player: a finished sample gives a fresh specimen and costs MU, refusals and
 * cancels cost nothing and let the entity's own interaction happen, fresh samples of one mob stack, a full inventory
 * drops the specimen, and other mods' FE chargers fill it without creating energy at an uneven rate.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class SamplerGameTests {
    private static final int VIAL_SLOT = 20;
    private static final int VIALS = 8;
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("sampler_takes_specimen", SamplerGameTests::takesSpecimen),
            Map.entry("sampler_refuses_boss_and_player", SamplerGameTests::refusesBossAndPlayer),
            Map.entry("sampler_refuses_baby", SamplerGameTests::refusesBaby),
            Map.entry("sampler_refuses_without_charge", SamplerGameTests::refusesWithoutCharge),
            Map.entry("sampler_cancel_costs_nothing", SamplerGameTests::cancelCostsNothing),
            Map.entry("sampler_fresh_specimens_stack", SamplerGameTests::freshSpecimensStack),
            Map.entry("sampler_charges_from_fe", SamplerGameTests::chargesFromFe),
            Map.entry("sampler_charges_at_uneven_rate", SamplerGameTests::chargesAtUnevenRate),
            Map.entry("sampler_full_inventory_drops", SamplerGameTests::fullInventoryDrops),
            Map.entry("sampler_scan_payloads", SamplerGameTests::scanPayloads),
            Map.entry("sampler_uses_one_vial", SamplerGameTests::usesOneVial),
            Map.entry("sampler_refuses_without_vial", SamplerGameTests::refusesWithoutVial),
            Map.entry("sampler_upgrade_recipe", SamplerGameTests::upgradeRecipe),
            Map.entry("recipes_sync_to_clients", SamplerGameTests::recipesSyncToClients),
            Map.entry("sampler_upgrade_effects", SamplerGameTests::upgradeEffects),
            Map.entry("sampler_fast_scan_payloads", SamplerGameTests::fastScanPayloads));

    private SamplerGameTests() {
    }

    /** The test functions, registered on the mod bus; the GameTest source set only exists in dev runs. */
    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                    MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("sampler"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(ResourceKey.create(
                            dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(name)), new TestData<>(environment, STRUCTURE, 20, 0, true)));
        }
    }

    private static void takesSpecimen(GameTestHelper helper) {
        Player player = player(helper);
        Zombie zombie = zombie(helper);
        float health = zombie.getHealth();
        helper.assertValueEqual(sample(helper, player, zombie), true, "sampled");
        ItemStack specimen = player.getInventory().getItem(1);
        helper.assertValueEqual(Objects.<Object>requireNonNullElse(SpecimenItem.data(specimen), "none"),
                Specimen.fresh(SpecimenKind.MOB, EntityType.getKey(EntityType.ZOMBIE))
                        .withSize(EntityType.ZOMBIE.getWidth(), EntityType.ZOMBIE.getHeight()),
                "specimen");
        helper.assertValueEqual(specimen.getCount(), 1, "specimens");
        helper.assertValueEqual(SamplerItem.charge(sampler(player)),
                SamplerItem.capacity() - SamplerItem.costPerSample(), "charge after one sample");
        helper.assertTrue(zombie.isAlive() && zombie.getHealth() == health, "the mob is unharmed");
        helper.succeed();
    }

    private static void refusesBossAndPlayer(GameTestHelper helper) {
        Player player = player(helper);
        Entity wither = EntityType.WITHER.create(helper.getLevel());
        if (wither == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("no wither");
        }
        wither.setPos(player.position().add(1, 0, 0));
        assertRefused(helper, player, wither, SamplerItem.Refusal.BOSS);
        Player other = player(helper);
        assertRefused(helper, player, other, SamplerItem.Refusal.PLAYER);
        Entity minecart = EntityType.MINECART.create(helper.getLevel());
        if (minecart == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("no minecart");
        }
        minecart.setPos(player.position().add(1, 0, 0));
        assertRefused(helper, player, minecart, SamplerItem.Refusal.NOT_A_MOB);
        helper.succeed();
    }

    private static void refusesBaby(GameTestHelper helper) {
        Player player = player(helper);
        Cow baby = helper.spawnWithNoFreeWill(EntityType.COW, new Vec3(3.5, 1, 1.5));
        baby.setBaby(true);
        assertRefused(helper, player, baby, SamplerItem.Refusal.BABY);
        helper.assertValueEqual(countSpecimens(player), 0, "no sample from a baby");
        baby.discard();
        Zombie adult = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(3.5, 1, 1.5));
        helper.assertValueEqual(sample(helper, player, adult), true, "an adult is sampled");
        helper.assertValueEqual(countSpecimens(player), 1, "one sample from an adult");
        helper.succeed();
    }

    private static int countSpecimens(Player player) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.getItem() instanceof SpecimenItem) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static void refusesWithoutCharge(GameTestHelper helper) {
        Player player = player(helper);
        Zombie zombie = zombie(helper);
        SamplerItem.setCharge(sampler(player), 0);
        assertRefused(helper, player, zombie, SamplerItem.Refusal.NO_CHARGE);
        SamplerItem.setCharge(sampler(player), SamplerItem.costPerSample() - 1);
        assertRefused(helper, player, zombie, SamplerItem.Refusal.NO_CHARGE);
        helper.succeed();
    }

    private static void cancelCostsNothing(GameTestHelper helper) {
        Player player = player(helper);
        Zombie zombie = zombie(helper);
        start(helper, player, zombie);
        player.releaseUsingItem();
        helper.assertFalse(player.isUsingItem(), "released");
        helper.assertFalse(SamplerItem.complete(player, sampler(player)), "no sample after release");

        start(helper, player, zombie);
        zombie.discard();
        helper.assertFalse(SamplerItem.complete(player, sampler(player)), "no sample of a removed mob");
        player.stopUsingItem();

        Zombie far = zombie(helper);
        start(helper, player, far);
        far.setPos(player.position().add(20, 0, 0));
        helper.assertFalse(SamplerItem.complete(player, sampler(player)), "no sample out of reach");

        helper.assertTrue(player.getInventory().getItem(1).isEmpty(), "no specimen");
        helper.assertValueEqual(SamplerItem.charge(sampler(player)), SamplerItem.capacity(), "charge");
        helper.assertValueEqual(SamplerItem.vials(player), VIALS, "vials");
        helper.succeed();
    }

    private static void freshSpecimensStack(GameTestHelper helper) {
        Player player = player(helper);
        Zombie zombie = zombie(helper);
        helper.assertValueEqual(sample(helper, player, zombie), true, "first sample");
        helper.assertValueEqual(sample(helper, player, zombie), true, "second sample");
        helper.assertValueEqual(player.getInventory().getItem(1).getCount(), 2, "stacked specimens");
        helper.assertTrue(player.getInventory().getItem(2).isEmpty(), "no second stack");
        helper.succeed();
    }

    private static void chargesFromFe(GameTestHelper helper) {
        Player player = player(helper);
        SamplerItem.setCharge(sampler(player), 0);
        EnergyHandler battery = ItemAccess.forPlayerSlot(player, 0).getCapability(Capabilities.Energy.ITEM);
        if (battery == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException(
                    "no item energy capability on the sampler");
        }
        long capacityFe = EnergyNetworks.feRate().toFe(SamplerItem.capacity());
        helper.assertValueEqual(battery.getCapacityAsLong(), capacityFe, "capacity in FE");
        int inserted;
        try (Transaction transaction = Transaction.openRoot()) {
            inserted = battery.insert(Integer.MAX_VALUE, transaction);
            transaction.commit();
        }
        helper.assertValueEqual((long) inserted, capacityFe, "FE taken");
        helper.assertValueEqual(SamplerItem.charge(sampler(player)), SamplerItem.capacity(), "full after charging");
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(battery.insert(1000, transaction), 0, "a full sampler takes nothing");
            helper.assertValueEqual(battery.extract(1000, transaction), 0, "chargers draw nothing");
        }
        helper.succeed();
    }

    /**
     * Lib's configured FE rate is set by Lib alone, so the handler gets 3 FE : 2 MU passed in: 10 FE make 6 MU for 9
     * FE, a single FE makes no whole MU and is refused, and the FE shown is the charge's worth rounded down.
     */
    private static void chargesAtUnevenRate(GameTestHelper helper) {
        Player player = player(helper);
        SamplerItem.setCharge(sampler(player), 0);
        FeRate rate = new FeRate(3, 2);
        SamplerEnergyHandler battery = new SamplerEnergyHandler(ItemAccess.forPlayerSlot(player, 0), () -> rate);
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(battery.insert(10, transaction), 9, "FE taken for 6 MU");
            transaction.commit();
        }
        helper.assertValueEqual(SamplerItem.charge(sampler(player)), 6L, "MU after 10 FE");
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(battery.insert(1, transaction), 0, "one FE makes no whole MU");
            helper.assertValueEqual(battery.insert(2, transaction), 2, "two FE make one MU");
            transaction.commit();
        }
        helper.assertValueEqual(SamplerItem.charge(sampler(player)), 7L, "MU after 2 more FE");
        helper.assertValueEqual(battery.getAmountAsLong(), 10L, "7 MU shown as FE, rounded down");
        helper.succeed();
    }

    private static void fullInventoryDrops(GameTestHelper helper) {
        Player player = player(helper);
        Zombie zombie = zombie(helper);
        for (int slot = 1; slot < player.getInventory().getContainerSize(); slot++) {
            player.getInventory().setItem(slot, new ItemStack(Items.STONE, 64));
        }
        player.getInventory().setItem(VIAL_SLOT, new ItemStack(FarmsContent.VIAL.get(), 2));
        helper.assertValueEqual(sample(helper, player, zombie), true, "sampled");
        Specimen fresh = Specimen.fresh(SpecimenKind.MOB, EntityType.getKey(EntityType.ZOMBIE))
                .withSize(EntityType.ZOMBIE.getWidth(), EntityType.ZOMBIE.getHeight());
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                player.getBoundingBox().inflate(2), drop -> fresh.equals(SpecimenItem.data(drop.getItem())));
        helper.assertValueEqual(drops.size(), 1, "dropped specimens");
        helper.succeed();
    }

    private static void usesOneVial(GameTestHelper helper) {
        Player player = player(helper);
        Zombie zombie = zombie(helper);
        helper.assertValueEqual(sample(helper, player, zombie), true, "first sample");
        helper.assertValueEqual(SamplerItem.vials(player), VIALS - 1, "vials after one sample");
        helper.assertValueEqual(sample(helper, player, zombie), true, "second sample");
        helper.assertValueEqual(SamplerItem.vials(player), VIALS - 2, "vials after two samples");
        helper.assertValueEqual(player.getInventory().getItem(1).getCount(), 2, "one specimen per vial");
        // A sample with a failing precondition keeps its vial: out of charge, then the mob leaving reach.
        SamplerItem.setCharge(sampler(player), 0);
        helper.assertFalse(SamplerItem.complete(player, sampler(player)), "no sample without charge");
        SamplerItem.setCharge(sampler(player), SamplerItem.capacity());
        start(helper, player, zombie);
        zombie.setPos(player.position().add(20, 0, 0));
        helper.assertFalse(SamplerItem.complete(player, sampler(player)), "no sample out of reach");
        player.stopUsingItem();
        helper.assertValueEqual(SamplerItem.vials(player), VIALS - 2, "vials after failed samples");
        // The last vial of a stack is used up too.
        player.getInventory().setItem(VIAL_SLOT, new ItemStack(FarmsContent.VIAL.get(), 1));
        zombie.setPos(helper.absoluteVec(new Vec3(3.5, 1, 1.5)));
        helper.assertValueEqual(sample(helper, player, zombie), true, "sample with the last vial");
        helper.assertValueEqual(SamplerItem.vials(player), 0, "no vials left");
        helper.assertTrue(player.getInventory().getItem(VIAL_SLOT).isEmpty(), "the stack is gone");
        helper.succeed();
    }

    private static void refusesWithoutVial(GameTestHelper helper) {
        Player player = player(helper);
        Zombie zombie = zombie(helper);
        player.getInventory().setItem(VIAL_SLOT, ItemStack.EMPTY);
        assertRefused(helper, player, zombie, SamplerItem.Refusal.NO_VIAL);
        helper.assertFalse(SamplerItem.complete(player, sampler(player)), "no sample without a vial");
        SamplerItem.setCharge(sampler(player), 0);
        assertRefused(helper, player, zombie, SamplerItem.Refusal.NO_CHARGE);
        helper.assertTrue(player.getInventory().getItem(1).isEmpty(), "no specimen");
        helper.succeed();
    }

    private static void upgradeRecipe(GameTestHelper helper) {
        SamplerUpgradeRecipe recipe = new SamplerUpgradeRecipe();
        ItemStack sampler = new ItemStack(FarmsContent.SAMPLER.get());
        SamplerItem.setCharge(sampler, 1234);
        SamplerUpgrades.setTier(sampler, SamplerUpgrades.Kind.SPEED, 2);
        ItemStack range2 = new ItemStack(FarmsContent.upgrade(SamplerUpgrades.Kind.RANGE, 2).get());
        CraftingInput input = CraftingInput.of(2, 2, List.of(ItemStack.EMPTY, range2, sampler, ItemStack.EMPTY));
        helper.assertTrue(recipe.matches(input, helper.getLevel()), "sampler and upgrade match");
        ItemStack result = recipe.assemble(input, helper.getLevel().registryAccess());
        helper.assertValueEqual(SamplerUpgrades.tier(result, SamplerUpgrades.Kind.RANGE), 2, "range tier");
        helper.assertValueEqual(SamplerUpgrades.tier(result, SamplerUpgrades.Kind.SPEED), 2, "speed tier is kept");
        helper.assertValueEqual(SamplerItem.charge(result), 1234L, "charge is kept");
        helper.assertTrue(
                sampler.is(FarmsContent.SAMPLER.get())
                        && SamplerUpgrades.tier(sampler, SamplerUpgrades.Kind.RANGE) == 0,
                "the input sampler is untouched");

        ItemStack speed1 = new ItemStack(FarmsContent.upgrade(SamplerUpgrades.Kind.SPEED, 1).get());
        helper.assertFalse(recipe.matches(CraftingInput.of(2, 1, List.of(sampler, speed1)), helper.getLevel()),
                "a lower tier than the sampler has");
        helper.assertFalse(recipe.matches(CraftingInput.of(1, 1, List.of(sampler)), helper.getLevel()), "no upgrade");
        helper.assertFalse(recipe.matches(CraftingInput.of(2, 1, List.of(range2, range2)), helper.getLevel()),
                "no sampler");
        helper.assertFalse(recipe.matches(CraftingInput.of(3, 1, List.of(sampler, range2, new ItemStack(Items.STONE))),
                helper.getLevel()), "something else in the grid");
        helper.assertFalse(recipe.matches(CraftingInput.of(3, 1, List.of(sampler, range2, range2)), helper.getLevel()),
                "two upgrades");
        helper.succeed();
    }

    private static void upgradeEffects(GameTestHelper helper) {
        ItemStack sampler = new ItemStack(FarmsContent.SAMPLER.get());
        helper.assertValueEqual(SamplerUpgrades.useTicks(sampler), SamplerItem.BASE_USE_TICKS, "base duration");
        helper.assertTrue(rangeBonus(sampler) == 0, "no range bonus");
        int[] speed = {27, 20, 13};
        double[] range = {0.5, 1.0, 2.0};
        for (int tier = 1; tier <= 3; tier++) {
            SamplerUpgrades.setTier(sampler, SamplerUpgrades.Kind.SPEED, tier);
            SamplerUpgrades.setTier(sampler, SamplerUpgrades.Kind.RANGE, tier);
            helper.assertValueEqual(SamplerUpgrades.useTicks(sampler), speed[tier - 1], "duration at tier " + tier);
            helper.assertValueEqual(sampler.getUseDuration(helper.makeMockPlayer(GameType.SURVIVAL)), speed[tier - 1],
                    "use duration at tier " + tier);
            helper.assertTrue(rangeBonus(sampler) == range[tier - 1], "range bonus at tier " + tier);
        }
        helper.succeed();
    }

    /** The interaction range bonus (a fraction of the base) the stack's attribute modifiers give; 0 for none. */
    private static double rangeBonus(ItemStack sampler) {
        double[] bonus = {0};
        sampler.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.is(Attributes.ENTITY_INTERACTION_RANGE)
                    && modifier.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE) {
                bonus[0] += modifier.amount();
            }
        });
        return bonus[0];
    }

    /** A speed 2 sampler's 20 tick sample still sends five payloads, and the last one holds everything. */
    private static void fastScanPayloads(GameTestHelper helper) {
        List<SamplerScan> sent = new ArrayList<>();
        SamplerScanSync.sendTo((to, scan) -> sent.add(scan));
        try {
            Player player = player(helper);
            Zombie zombie = zombie(helper);
            SamplerUpgrades.setTier(sampler(player), SamplerUpgrades.Kind.SPEED, 2);
            start(helper, player, zombie);
            int total = player.getUseItem().getUseDuration(player);
            helper.assertValueEqual(total, 20, "scan length");
            for (int remaining = total; remaining >= 1; remaining--) {
                EventHooks.onItemUseTick(player, player.getUseItem(), remaining);
            }
            int id = zombie.getId();
            int danger = SamplerItem.dangerLevel(zombie);
            helper.assertValueEqual(sent,
                    List.of(new SamplerScan(id, 0, false, 1, 0, 0, 0, 0, danger),
                            new SamplerScan(id, 5, false, 1, 1, 0, 0, 0, danger),
                            new SamplerScan(id, 10, false, 1, 1, 1, 0, 0, danger),
                            new SamplerScan(id, 15, false, 1, 1, 1, 1, 0, danger),
                            new SamplerScan(id, 20, true, 1, 1, 1, 1, 0, danger)),
                    "payloads of a fast sample");
            player.stopUsingItem();
        } finally {
            SamplerScanSync.sendTo(null);
        }
        helper.succeed();
    }

    /**
     * The screen's payloads go out only while sampling: five over one sample (every ten ticks, then the completing
     * tick), the values found one by one and everything in the last; none before or after, or for a refused mob.
     */
    private static void scanPayloads(GameTestHelper helper) {
        List<SamplerScan> sent = new ArrayList<>();
        SamplerScanSync.sendTo((to, scan) -> sent.add(scan));
        try {
            Player player = player(helper);
            Zombie zombie = zombie(helper);
            EventHooks.onItemUseTick(player, sampler(player), SamplerItem.BASE_USE_TICKS);
            helper.assertValueEqual(sent.size(), 0, "payloads before sampling");

            start(helper, player, zombie);
            for (int remaining = SamplerItem.BASE_USE_TICKS; remaining >= 1; remaining--) {
                EventHooks.onItemUseTick(player, player.getUseItem(), remaining);
            }
            int id = zombie.getId();
            int danger = SamplerItem.dangerLevel(zombie);
            helper.assertValueEqual(sent,
                    List.of(new SamplerScan(id, 0, false, 1, 0, 0, 0, 0, danger),
                            new SamplerScan(id, 10, false, 1, 1, 0, 0, 0, danger),
                            new SamplerScan(id, 20, false, 1, 1, 1, 0, 0, danger),
                            new SamplerScan(id, 30, false, 1, 1, 1, 1, 0, danger),
                            new SamplerScan(id, SamplerItem.BASE_USE_TICKS, true, 1, 1, 1, 1, 0, danger)),
                    "payloads of one sample");

            player.releaseUsingItem();
            EventHooks.onItemUseTick(player, sampler(player), 10);
            helper.assertValueEqual(sent.size(), 5, "payloads after releasing");

            start(helper, player, zombie);
            SamplerItem.setCharge(sampler(player), 0);
            EventHooks.onItemUseTick(player, player.getUseItem(), 1);
            helper.assertValueEqual(sent.size(), 5, "no completing payload for a sample that will fail");
            player.stopUsingItem();
        } finally {
            SamplerScanSync.sendTo(null);
        }
        helper.succeed();
    }

    /** A survival mock player at (1, 1, 1) holding a full sampler in slot 0. */
    private static Player player(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        player.getInventory().setItem(0, new ItemStack(FarmsContent.SAMPLER.get()));
        player.getInventory().selected = 0;
        player.getInventory().setItem(VIAL_SLOT, new ItemStack(FarmsContent.VIAL.get(), VIALS));
        return player;
    }

    private static Zombie zombie(GameTestHelper helper) {
        return helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(3.5, 1, 1.5));
    }

    private static ItemStack sampler(Player player) {
        return player.getInventory().getItem(0);
    }

    private static void start(GameTestHelper helper, Player player, Entity target) {
        InteractionResult result = SamplerItem.startSampling(player, InteractionHand.MAIN_HAND, target);
        helper.assertTrue(result.consumesAction(), "sampling starts");
        helper.assertTrue(player.isUsingItem(), "using the sampler");
    }

    /** Starts sampling and finishes it the way the game does after {@link SamplerItem#BASE_USE_TICKS}. */
    private static boolean sample(GameTestHelper helper, Player player, Entity target) {
        start(helper, player, target);
        long before = SamplerItem.charge(sampler(player));
        player.getUseItem().finishUsingItem(helper.getLevel(), player);
        player.stopUsingItem();
        return SamplerItem.charge(sampler(player)) == before - SamplerItem.costPerSample();
    }

    private static void assertRefused(GameTestHelper helper, Player player, Entity target,
            SamplerItem.Refusal expected) {
        long before = SamplerItem.charge(sampler(player));
        helper.assertTrue(SamplerItem.refusal(player, sampler(player), target) == expected, "refusal " + expected);
        InteractionResult result = SamplerItem.startSampling(player, InteractionHand.MAIN_HAND, target);
        helper.assertTrue(result == InteractionResult.PASS, "a refusal passes to the entity's own interaction");
        helper.assertFalse(player.isUsingItem(), "not using the sampler");
        helper.assertValueEqual(SamplerItem.charge(sampler(player)), before, "charge unchanged");
    }

    /**
     * Every loaded recipe goes into the packet a joining player gets; a recipe whose stream codec refuses its own
     * recipes disconnects every player (the sampler upgrade recipe did on 1.21.1).
     */
    private static void recipesSyncToClients(GameTestHelper helper) {
        ClientboundUpdateRecipesPacket packet = new ClientboundUpdateRecipesPacket(
                helper.getLevel().getRecipeManager().getRecipes());
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                helper.getLevel().registryAccess());
        try {
            ClientboundUpdateRecipesPacket.STREAM_CODEC.encode(buf, packet);
            ClientboundUpdateRecipesPacket.STREAM_CODEC.decode(buf);
        } finally {
            buf.release();
        }
        helper.succeed();
    }
}
