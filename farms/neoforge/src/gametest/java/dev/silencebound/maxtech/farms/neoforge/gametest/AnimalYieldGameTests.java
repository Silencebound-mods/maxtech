package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.animal.AnimalContent;
import dev.silencebound.maxtech.farms.animal.AnimalProduct;
import dev.silencebound.maxtech.farms.animal.AnimalProducts;
import dev.silencebound.maxtech.farms.animal.AnimalYield;
import dev.silencebound.maxtech.farms.animal.ToolCardItem;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Animal yields (FM6 item 2): each shipped vanilla product with its card and not without, sheep wool by colour, milk
 * and honey as fluid without empties and filled with them, stew only with a bowl, a GameTest datapack's entries (a new
 * animal, a product added to a vanilla one, stale ids skipped), an animal with no entry giving loot only, and the
 * products preview.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class AnimalYieldGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final int ROLLS = 32;
    private static final AnimalYield.Containers PLENTY = (empty, count) -> count;
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("animal_vanilla_products", AnimalYieldGameTests::vanillaProducts),
            Map.entry("animal_sheep_colour", AnimalYieldGameTests::sheepColour),
            Map.entry("animal_milk_fluid_without_bucket", AnimalYieldGameTests::milkFluid),
            Map.entry("animal_milk_into_bucket", AnimalYieldGameTests::milkIntoBucket),
            Map.entry("animal_stew_needs_bowl", AnimalYieldGameTests::stewNeedsBowl),
            Map.entry("animal_datapack_entries", AnimalYieldGameTests::datapackEntries),
            Map.entry("animal_stale_entries_skipped", AnimalYieldGameTests::staleEntries),
            Map.entry("animal_no_entry_loot_only", AnimalYieldGameTests::noEntryLootOnly),
            Map.entry("animal_products_preview", AnimalYieldGameTests::preview));

    private AnimalYieldGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Consumer<GameTestHelper>> test : TESTS.entrySet()) {
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), test::getValue);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("animal"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 20, 0, true)));
        }
    }

    /**
     * Every shipped entry: with all cards and empties each animal makes its product, and with every card but the one it
     * names it makes none of it. Eggs and turtle scutes need no card.
     */
    private static void vanillaProducts(GameTestHelper helper) {
        gated(helper, EntityType.SHEEP, Items.WHITE_WOOL, ToolCardItem.Kind.SHEARS, 1, 3);
        gated(helper, EntityType.COW, Items.MILK_BUCKET, ToolCardItem.Kind.BUCKET, 1, 1);
        gated(helper, EntityType.GOAT, Items.MILK_BUCKET, ToolCardItem.Kind.BUCKET, 1, 1);
        gated(helper, EntityType.MOOSHROOM, Items.MILK_BUCKET, ToolCardItem.Kind.BUCKET, 1, 1);
        gated(helper, EntityType.MOOSHROOM, Items.MUSHROOM_STEW, ToolCardItem.Kind.BOWL, 1, 1);
        gated(helper, EntityType.ARMADILLO, Items.ARMADILLO_SCUTE, ToolCardItem.Kind.BRUSH, 1, 1);
        gated(helper, EntityType.BEE, Items.HONEY_BOTTLE, ToolCardItem.Kind.BOTTLE, 1, 1);
        gated(helper, EntityType.BEE, Items.HONEYCOMB, ToolCardItem.Kind.SHEARS, 3, 3);
        ungated(helper, EntityType.CHICKEN, Items.EGG);
        ungated(helper, EntityType.TURTLE, Items.TURTLE_SCUTE);
        helper.succeed();
    }

    /** A sheep's wool is its colour; a fresh roll sheep is white. */
    private static void sheepColour(GameTestHelper helper) {
        Sheep sheep = (Sheep) animal(helper, EntityType.SHEEP);
        helper.assertValueEqual(sheep.getColor(), DyeColor.WHITE, "a fresh roll sheep");
        helper.assertTrue(made(sheep, allCards(), PLENTY).containsKey(Items.WHITE_WOOL), "white wool");
        sheep.setColor(DyeColor.BLACK);
        Map<Item, Integer> black = made(sheep, allCards(), PLENTY);
        helper.assertTrue(black.containsKey(Items.BLACK_WOOL) && !black.containsKey(Items.WHITE_WOOL),
                "a black sheep gives black wool, not white: " + black);
        helper.succeed();
    }

    /** Without empty buckets a cow's milk comes out as 1000 mB of NeoForge's milk; no bucket item, none used. */
    private static void milkFluid(GameTestHelper helper) {
        AnimalYield.Cycle cycle = cycle(helper, EntityType.COW, cards(ToolCardItem.Kind.BUCKET),
                AnimalYield.Containers.NONE);
        helper.assertTrue(cycle.products.isEmpty(), "no milk bucket without a bucket: " + cycle.products);
        helper.assertTrue(cycle.containersUsed.isEmpty(), "no bucket used");
        helper.assertValueEqual(cycle.fluids.size(), 1, "one fluid product");
        helper.assertTrue(cycle.fluids.get(0).is(NeoForgeMod.MILK.get()), "the fluid is milk");
        helper.assertValueEqual(cycle.fluids.get(0).getAmount(), AnimalContent.MILK_PER_BUCKET, "mB of milk");
        helper.assertTrue(cycle.skipped.isEmpty(), "nothing skipped");
        // Bees' honey the same way, in Farms' honey fluid.
        AnimalYield.Cycle bee = cycle(helper, EntityType.BEE, cards(ToolCardItem.Kind.BOTTLE),
                AnimalYield.Containers.NONE);
        helper.assertValueEqual(bee.fluids.size(), 1, "one honey fluid product");
        helper.assertTrue(bee.fluids.get(0).is(AnimalContent.HONEY.get()), "the fluid is honey");
        helper.assertValueEqual(bee.fluids.get(0).getAmount(), AnimalContent.HONEY_PER_BOTTLE, "mB of honey");
        helper.succeed();
    }

    /** With an empty bucket offered the row fills it: one milk bucket, one bucket used, no fluid. */
    private static void milkIntoBucket(GameTestHelper helper) {
        int[] offered = {1};
        AnimalYield.Containers oneBucket = (empty, count) -> {
            if (!empty.equals(Items.BUCKET)) {
                return 0;
            }
            int took = Math.min(count, offered[0]);
            offered[0] -= took;
            return took;
        };
        AnimalYield.Cycle cycle = cycle(helper, EntityType.COW, cards(ToolCardItem.Kind.BUCKET), oneBucket);
        helper.assertValueEqual(cycle.products.size(), 1, "one product");
        helper.assertTrue(cycle.products.get(0).is(Items.MILK_BUCKET), "a milk bucket");
        helper.assertValueEqual(cycle.products.get(0).getCount(), 1, "one milk bucket");
        helper.assertValueEqual(cycle.containersUsed.size(), 1, "one container stack used");
        helper.assertTrue(cycle.containersUsed.get(0).is(Items.BUCKET), "the bucket");
        helper.assertValueEqual(cycle.containersUsed.get(0).getCount(), 1, "one bucket");
        helper.assertValueEqual(offered[0], 0, "the offered bucket taken");
        helper.assertTrue(cycle.fluids.isEmpty(), "no milk fluid when the bucket is filled");
        helper.succeed();
    }

    /** A mooshroom's stew takes a bowl: without one it is skipped (its milk still comes out as fluid). */
    private static void stewNeedsBowl(GameTestHelper helper) {
        Set<Item> cards = cards(ToolCardItem.Kind.BOWL, ToolCardItem.Kind.BUCKET);
        AnimalYield.Cycle none = cycle(helper, EntityType.MOOSHROOM, cards, AnimalYield.Containers.NONE);
        helper.assertTrue(none.products.isEmpty(), "no stew without a bowl: " + none.products);
        helper.assertValueEqual(none.skipped.size(), 1, "one product skipped");
        helper.assertTrue(none.skipped.get(0).item().equals(Items.MUSHROOM_STEW), "the stew skipped");
        helper.assertValueEqual(none.skipReasons.get(0), AnimalYield.Outcome.NO_CONTAINER, "for want of a bowl");
        helper.assertValueEqual(none.fluids.size(), 1, "the milk as fluid");
        AnimalYield.Containers bowls = (empty, count) -> empty.equals(Items.BOWL) ? count : 0;
        AnimalYield.Cycle withBowl = cycle(helper, EntityType.MOOSHROOM, cards, bowls);
        helper.assertValueEqual(count(withBowl, Items.MUSHROOM_STEW), 1, "a stew with a bowl");
        helper.assertTrue(withBowl.skipped.isEmpty(), "nothing skipped with a bowl");
        helper.succeed();
    }

    /**
     * The GameTest pack's entries: a pig, which has none shipped, makes two brown mushrooms with shears; a goat horn
     * with a brush is added to the goat's shipped milk, not in its place.
     */
    private static void datapackEntries(GameTestHelper helper) {
        gated(helper, EntityType.PIG, Items.BROWN_MUSHROOM, ToolCardItem.Kind.SHEARS, 2, 2);
        gated(helper, EntityType.GOAT, Items.GOAT_HORN, ToolCardItem.Kind.BRUSH, 1, 1);
        Map<Item, Integer> goat = made(animal(helper, EntityType.GOAT), allCards(), PLENTY);
        helper.assertTrue(goat.containsKey(Items.MILK_BUCKET) && goat.containsKey(Items.GOAT_HORN),
                "the pack adds to the shipped goat entry: " + goat);
        helper.succeed();
    }

    /**
     * The pack's fox entry names a missing item, a missing container and a missing fluid; each of those products is
     * skipped with a log line and the fox keeps the one valid product. The pack's entry for a missing animal does not
     * stop the file: its pig entry loaded.
     */
    private static void staleEntries(GameTestHelper helper) {
        List<AnimalProducts.Product> fox = AnimalProducts.of(EntityType.FOX);
        helper.assertValueEqual(fox.size(), 1, "only the valid fox product");
        helper.assertTrue(fox.get(0).item().equals(Items.SWEET_BERRIES) && fox.get(0).container() == null,
                "the valid one: " + fox.get(0));
        helper.assertValueEqual(made(animal(helper, EntityType.FOX), Set.of(), PLENTY),
                Map.of(Items.SWEET_BERRIES, 2 * ROLLS), "the fox makes its berries");
        helper.assertFalse(AnimalProducts.of(EntityType.PIG).isEmpty(), "the same file's pig entry loaded");
        List<AnimalProducts.Product> resolved = AnimalProducts.resolve(ResourceLocation.parse("missingmod:yak"),
                List.of(AnimalProduct.of(ResourceLocation.parse("missingmod:yak_hair"), 1, 1),
                        AnimalProduct.of(ResourceLocation.withDefaultNamespace("white_wool"), 1, 1)));
        helper.assertValueEqual(resolved.size(), 1, "a missing item skipped, the rest kept");
        helper.succeed();
    }

    /** A rabbit has no entry: it rolls its loot table and makes no products, fluids or skips. */
    private static void noEntryLootOnly(GameTestHelper helper) {
        helper.assertTrue(AnimalProducts.of(EntityType.RABBIT).isEmpty(), "no rabbit entry");
        Entity rabbit = animal(helper, EntityType.RABBIT);
        AnimalYield.Cycle cycle = new AnimalYield.Cycle();
        RandomSource random = RandomSource.create(7);
        Set<Item> looted = new HashSet<>();
        for (int i = 0; i < ROLLS; i++) {
            AnimalYield.roll(helper.getLevel(), rabbit, allCards(), PLENTY, random, cycle);
            for (ItemStack drop : cycle.loot) {
                helper.assertFalse(drop.isEmpty(), "no empty loot stacks");
                looted.add(drop.getItem());
            }
            helper.assertTrue(cycle.products.isEmpty() && cycle.fluids.isEmpty() && cycle.skipped.isEmpty(),
                    "loot only");
        }
        helper.assertTrue(looted.contains(Items.RABBIT_HIDE) || looted.contains(Items.RABBIT),
                "the rabbit's loot table rolled: " + looted);
        helper.assertTrue(AnimalYield.preview(rabbit, allCards(), item -> 64).isEmpty(), "nothing to preview");
        // A cow rolls its loot as well as its products.
        Entity cow = animal(helper, EntityType.COW);
        Set<Item> cowLoot = new HashSet<>();
        for (int i = 0; i < ROLLS; i++) {
            AnimalYield.roll(helper.getLevel(), cow, allCards(), PLENTY, random, cycle);
            for (ItemStack drop : cycle.loot) {
                cowLoot.add(drop.getItem());
            }
        }
        helper.assertTrue(cowLoot.contains(Items.BEEF), "a cow's loot rolls too: " + cowLoot);
        helper.succeed();
    }

    /**
     * The preview names each product as a cycle would make it: locked without its card, fluid without empties, filled
     * with them, a stew without a bowl skipped, an egg as an item, a black sheep's wool black.
     */
    private static void preview(GameTestHelper helper) {
        Entity cow = animal(helper, EntityType.COW);
        AnimalYield.Preview locked = single(helper, AnimalYield.preview(cow, Set.of(), item -> 0));
        helper.assertValueEqual(locked.outcome(), AnimalYield.Outcome.NO_CARD, "no bucket card");
        helper.assertFalse(locked.made(), "a locked product is not made");
        AnimalYield.Preview fluid = single(helper,
                AnimalYield.preview(cow, cards(ToolCardItem.Kind.BUCKET), item -> 0));
        helper.assertValueEqual(fluid.outcome(), AnimalYield.Outcome.FLUID, "milk as fluid without buckets");
        helper.assertTrue(fluid.fluid().is(NeoForgeMod.MILK.get()), "the preview's fluid is milk");
        helper.assertTrue(fluid.icon().is(Items.MILK_BUCKET), "its icon is the milk bucket");
        AnimalYield.Preview filled = single(helper,
                AnimalYield.preview(cow, cards(ToolCardItem.Kind.BUCKET), item -> item.equals(Items.BUCKET) ? 3 : 0));
        helper.assertValueEqual(filled.outcome(), AnimalYield.Outcome.FILLED, "filled with buckets offered");
        List<AnimalYield.Preview> mooshroom = AnimalYield.preview(animal(helper, EntityType.MOOSHROOM),
                cards(ToolCardItem.Kind.BOWL, ToolCardItem.Kind.BUCKET), item -> 0);
        helper.assertValueEqual(mooshroom.size(), 2, "milk and stew");
        helper.assertValueEqual(mooshroom.get(1).outcome(), AnimalYield.Outcome.NO_CONTAINER, "stew needs a bowl");
        AnimalYield.Preview egg = single(helper,
                AnimalYield.preview(animal(helper, EntityType.CHICKEN), Set.of(), item -> 0));
        helper.assertValueEqual(egg.outcome(), AnimalYield.Outcome.ITEM, "an egg needs nothing");
        helper.assertTrue(egg.made() && egg.icon().is(Items.EGG), "the egg is made");
        Sheep sheep = (Sheep) animal(helper, EntityType.SHEEP);
        sheep.setColor(DyeColor.BLACK);
        AnimalYield.Preview wool = single(helper, AnimalYield.preview(sheep, allCards(), item -> 0));
        helper.assertTrue(wool.icon().is(Items.BLACK_WOOL), "a black sheep previews black wool");
        helper.assertValueEqual(wool.min(), 1, "wool min");
        helper.assertValueEqual(wool.max(), 3, "wool max");
        helper.succeed();
    }

    private static AnimalYield.Preview single(GameTestHelper helper, List<AnimalYield.Preview> previews) {
        helper.assertValueEqual(previews.size(), 1, "one product");
        return previews.get(0);
    }

    /** {@code type} makes {@code product}, {@code min} to {@code max} per cycle, with its card and none without it. */
    private static void gated(GameTestHelper helper, EntityType<?> type, Item product, ToolCardItem.Kind card, int min,
            int max) {
        Entity animal = animal(helper, type);
        Map<Item, Integer> with = made(animal, allCards(), PLENTY);
        int count = with.getOrDefault(product, 0);
        helper.assertTrue(count >= min * ROLLS && count <= max * ROLLS,
                type + " makes " + product + " with its card: " + with);
        Set<Item> without = allCards();
        without.remove(AnimalContent.card(card).get());
        Map<Item, Integer> locked = made(animal, without, PLENTY);
        helper.assertFalse(locked.containsKey(product), type + " makes no " + product + " without its card: " + locked);
    }

    private static void ungated(GameTestHelper helper, EntityType<?> type, Item product) {
        helper.assertValueEqual(made(animal(helper, type), Set.of(), PLENTY), Map.of(product, ROLLS),
                type + " makes " + product + " with no card");
    }

    /** What {@code animal}'s products make in {@link #ROLLS} cycles, items and fluids' filled items alike. */
    private static Map<Item, Integer> made(Entity animal, Set<Item> cards, AnimalYield.Containers containers) {
        AnimalYield.Cycle cycle = new AnimalYield.Cycle();
        RandomSource random = RandomSource.create(42);
        Map<Item, Integer> out = new HashMap<>();
        for (int i = 0; i < ROLLS; i++) {
            cycle.clear();
            AnimalYield.rollProducts(animal, cards, containers, random, cycle);
            for (ItemStack stack : cycle.products) {
                out.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }
        return out;
    }

    private static AnimalYield.Cycle cycle(GameTestHelper helper, EntityType<?> type, Set<Item> cards,
            AnimalYield.Containers containers) {
        AnimalYield.Cycle cycle = new AnimalYield.Cycle();
        AnimalYield.roll(helper.getLevel(), animal(helper, type), cards, containers, RandomSource.create(1), cycle);
        return cycle;
    }

    private static int count(AnimalYield.Cycle cycle, Item item) {
        int count = 0;
        for (ItemStack stack : cycle.products) {
            if (stack.is(item)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static Entity animal(GameTestHelper helper, EntityType<?> type) {
        return Objects.requireNonNull(AnimalYield.rollEntity(helper.getLevel(), type), "roll entity");
    }

    private static Set<Item> allCards() {
        return cards(ToolCardItem.Kind.values());
    }

    private static Set<Item> cards(ToolCardItem.Kind... kinds) {
        Set<Item> cards = new HashSet<>();
        for (ToolCardItem.Kind kind : kinds) {
            cards.add(AnimalContent.card(kind).get());
        }
        return cards;
    }
}
