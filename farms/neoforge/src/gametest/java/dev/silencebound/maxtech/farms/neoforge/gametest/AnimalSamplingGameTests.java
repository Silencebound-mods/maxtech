package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.sampler.SamplerItem;
import dev.silencebound.maxtech.farms.sampler.SamplerUpgrades;
import dev.silencebound.maxtech.farms.specimen.Animals;
import dev.silencebound.maxtech.farms.specimen.Specimen;
import dev.silencebound.maxtech.farms.specimen.SpecimenItem;
import dev.silencebound.maxtech.farms.specimen.SpecimenKind;
import dev.silencebound.maxtech.farms.specimen.SpecimenTooltip;
import dev.silencebound.maxtech.lib.api.text.TooltipLayout;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The sampler on animals (FM6 item 1): with the husbandry upgrade a cow, a sheep or a cod gives an {@code ANIMAL}
 * specimen; without it they are refused; a hostile mob and an entity in {@code maxtech_farms:not_animals} stay mobs; a
 * baby is refused with the action bar line; the animal's specimen card.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class AnimalSamplingGameTests {
    private static final int VIAL_SLOT = 20;
    private static final int VIALS = 8;
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("animal_sampling_cow_and_sheep", AnimalSamplingGameTests::cowAndSheep),
            Map.entry("animal_sampling_cod", AnimalSamplingGameTests::cod),
            Map.entry("animal_sampling_without_upgrade", AnimalSamplingGameTests::withoutUpgrade),
            Map.entry("animal_sampling_hostile_stays_mob", AnimalSamplingGameTests::hostileStaysMob),
            Map.entry("animal_sampling_baby_refused", AnimalSamplingGameTests::babyRefused),
            Map.entry("animal_sampling_excluded_tag", AnimalSamplingGameTests::excludedTag),
            Map.entry("animal_sampling_card", AnimalSamplingGameTests::card));

    private AnimalSamplingGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechFarms.id("animal_sampling"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 20, 0, true)));
        }
    }

    /**
     * A cow and a sheep give {@code ANIMAL} specimens named after them, the sheep's with its wool colour, at the usual
     * cost; the animal stays.
     */
    private static void cowAndSheep(GameTestHelper helper) {
        Player player = player(helper, true);
        for (EntityType<? extends Mob> type : List.of(EntityType.COW, EntityType.SHEEP)) {
            Mob animal = helper.spawnWithNoFreeWill(type, new Vec3(3.5, 1, 1.5));
            helper.assertTrue(Animals.isAnimal(type), type + " is an animal");
            long charge = SamplerItem.charge(sampler(player));
            helper.assertValueEqual(sample(helper, player, animal), true, "sampled " + type);
            helper.assertValueEqual(SamplerItem.charge(sampler(player)), charge - SamplerItem.costPerSample(),
                    "charge");
            helper.assertTrue(animal.isAlive(), "the animal stays");
            animal.discard();
        }
        helper.assertValueEqual(specimen(player, 0),
                Specimen.fresh(SpecimenKind.ANIMAL, EntityType.getKey(EntityType.COW))
                        .withSize(EntityType.COW.getWidth(), EntityType.COW.getHeight()),
                "cow specimen");
        helper.assertValueEqual(specimen(player, 1),
                Specimen.fresh(SpecimenKind.ANIMAL, EntityType.getKey(EntityType.SHEEP))
                        .withSize(EntityType.SHEEP.getWidth(), EntityType.SHEEP.getHeight())
                        .withColour(net.minecraft.world.item.DyeColor.WHITE),
                "sheep specimen, with its colour");
        helper.assertValueEqual(SamplerItem.vials(player), VIALS - 2, "two vials");
        helper.succeed();
    }

    /** A cod, a water creature, is an animal too. */
    private static void cod(GameTestHelper helper) {
        Player player = player(helper, true);
        Mob cod = helper.spawnWithNoFreeWill(EntityType.COD, new Vec3(3.5, 1, 1.5));
        helper.assertValueEqual(sample(helper, player, cod), true, "sampled");
        helper.assertValueEqual(specimen(player, 0).kind(), SpecimenKind.ANIMAL, "kind");
        helper.assertValueEqual(specimen(player, 0).target(), EntityType.getKey(EntityType.COD), "target");
        helper.succeed();
    }

    /**
     * Without the upgrade a cow is refused with the husbandry line (owner 2026-12-10: animals go in stalls, not gel
     * vats): no use, vial, MU or specimen.
     */
    private static void withoutUpgrade(GameTestHelper helper) {
        Player player = player(helper, false);
        Mob cow = helper.spawnWithNoFreeWill(EntityType.COW, new Vec3(3.5, 1, 1.5));
        helper.assertTrue(SamplerItem.refusal(player, sampler(player), cow) == SamplerItem.Refusal.NO_HUSBANDRY_UPGRADE,
                "refusal");
        helper.assertValueEqual(Objects.requireNonNull(SamplerItem.Refusal.NO_HUSBANDRY_UPGRADE.translationKey()),
                "message.maxtech_farms.sampler.no_husbandry_upgrade", "action bar line");
        helper.assertTrue(SamplerItem.startSampling(player, InteractionHand.MAIN_HAND, cow) == InteractionResult.PASS,
                "a refusal passes");
        helper.assertFalse(player.isUsingItem(), "not sampling");
        helper.assertValueEqual(SamplerItem.vials(player), VIALS, "vials");
        helper.assertValueEqual(specimens(player), 0, "specimens");
        helper.succeed();
    }

    /** A zombie stays a mob with the upgrade. */
    private static void hostileStaysMob(GameTestHelper helper) {
        Player player = player(helper, true);
        Mob zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(3.5, 1, 1.5));
        helper.assertFalse(Animals.isAnimal(EntityType.ZOMBIE), "a zombie is no animal");
        helper.assertValueEqual(sample(helper, player, zombie), true, "sampled");
        helper.assertValueEqual(specimen(player, 0).kind(), SpecimenKind.MOB, "kind");
        helper.succeed();
    }

    /** A baby cow is refused with the baby line, with the upgrade too: no use, vial, MU or specimen. */
    private static void babyRefused(GameTestHelper helper) {
        Player player = player(helper, true);
        Cow baby = helper.spawnWithNoFreeWill(EntityType.COW, new Vec3(3.5, 1, 1.5));
        baby.setBaby(true);
        helper.assertTrue(SamplerItem.refusal(player, sampler(player), baby) == SamplerItem.Refusal.BABY, "refusal");
        helper.assertValueEqual(Objects.requireNonNull(SamplerItem.Refusal.BABY.translationKey()),
                "message.maxtech_farms.sampler.baby", "action bar line");
        helper.assertTrue(SamplerItem.startSampling(player, InteractionHand.MAIN_HAND, baby) == InteractionResult.PASS,
                "a refusal passes");
        helper.assertFalse(player.isUsingItem(), "not sampling");
        helper.assertValueEqual(SamplerItem.charge(sampler(player)), SamplerItem.capacity(), "charge");
        helper.assertValueEqual(SamplerItem.vials(player), VIALS, "vials");
        helper.assertValueEqual(specimens(player), 0, "specimens");
        helper.succeed();
    }

    /** A creature-category entity in {@code maxtech_farms:not_animals} (the wandering trader) stays a mob. */
    private static void excludedTag(GameTestHelper helper) {
        Player player = player(helper, true);
        helper.assertTrue(EntityType.WANDERING_TRADER.getCategory() == net.minecraft.world.entity.MobCategory.CREATURE,
                "a creature by category");
        helper.assertTrue(EntityType.WANDERING_TRADER.is(Animals.NOT_ANIMALS), "in the exclude tag");
        helper.assertFalse(Animals.isAnimal(EntityType.WANDERING_TRADER), "not an animal");
        Mob trader = helper.spawnWithNoFreeWill(EntityType.WANDERING_TRADER, new Vec3(3.5, 1, 1.5));
        helper.assertValueEqual(sample(helper, player, trader), true, "sampled");
        helper.assertValueEqual(specimen(player, 0).kind(), SpecimenKind.MOB, "kind");
        helper.succeed();
    }

    /** The card shows the animal's portrait, a grey Animal tag, no danger class, and the name of the animal. */
    private static void card(GameTestHelper helper) {
        Specimen cow = Specimen.fresh(SpecimenKind.ANIMAL, EntityType.getKey(EntityType.COW));
        ItemStack stack = SpecimenItem.of(cow);
        TooltipLayout layout = SpecimenTooltip.card(cow, stack).build();
        helper.assertValueEqual(layout.portrait().orElseThrow().entity().orElse(null), EntityType.COW,
                "portrait: the cow");
        List<String> tags = new ArrayList<>();
        for (TooltipLayout.Row row : layout.rows(0)) {
            if (row instanceof TooltipLayout.Tag tag) {
                tags.add(((TranslatableContents) tag.text().getContents()).getKey() + " "
                        + Integer.toHexString(tag.argb()));
            }
        }
        helper.assertValueEqual(tags, List.of("specimen.maxtech_farms.kind.animal ffaaaaaa"), "grey Animal tag");
        TranslatableContents name = (TranslatableContents) stack.getHoverName().getContents();
        helper.assertValueEqual(name.getKey(), "item.maxtech_farms.specimen.named", "name key");
        helper.assertValueEqual(
                ((TranslatableContents) ((net.minecraft.network.chat.Component) name.getArgs()[0]).getContents())
                        .getKey(),
                EntityType.COW.getDescriptionId(), "named after the cow");
        helper.succeed();
    }

    /** A survival mock player at (1, 1, 1) holding a full sampler in slot 0, with the husbandry upgrade or not. */
    private static Player player(GameTestHelper helper, boolean husbandry) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        ItemStack sampler = new ItemStack(FarmsContent.SAMPLER.get());
        if (husbandry) {
            SamplerUpgrades.setTier(sampler, SamplerUpgrades.Kind.HUSBANDRY, 1);
        }
        player.getInventory().setItem(0, sampler);
        player.getInventory().selected = 0;
        player.getInventory().setItem(VIAL_SLOT, new ItemStack(FarmsContent.VIAL.get(), VIALS));
        return player;
    }

    private static ItemStack sampler(Player player) {
        return player.getInventory().getItem(0);
    }

    /** Starts sampling {@code target} and finishes it the way the game does; whether it cost the MU of a sample. */
    private static boolean sample(GameTestHelper helper, Player player, Entity target) {
        InteractionResult result = SamplerItem.startSampling(player, InteractionHand.MAIN_HAND, target);
        helper.assertTrue(result.consumesAction(), "sampling starts");
        long before = SamplerItem.charge(sampler(player));
        player.getUseItem().finishUsingItem(helper.getLevel(), player);
        player.stopUsingItem();
        return SamplerItem.charge(sampler(player)) == before - SamplerItem.costPerSample();
    }

    /** The {@code index}th specimen in the player's inventory, in slot order. */
    private static Specimen specimen(Player player, int index) {
        int seen = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.getItem() instanceof SpecimenItem) {
                Specimen data = Objects.requireNonNull(SpecimenItem.data(stack));
                if (seen++ == index) {
                    return data;
                }
            }
        }
        throw new net.minecraft.gametest.framework.GameTestAssertException("no specimen " + index);
    }

    private static int specimens(Player player) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.getItem() instanceof SpecimenItem) {
                count += stack.getCount();
            }
        }
        return count;
    }
}
