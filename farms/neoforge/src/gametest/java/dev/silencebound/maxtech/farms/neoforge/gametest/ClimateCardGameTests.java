package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.booster.BoosterContent;
import dev.silencebound.maxtech.farms.booster.Boosters;
import dev.silencebound.maxtech.farms.booster.ClimateCardItem;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.stall.StallBlockEntity;
import dev.silencebound.maxtech.farms.stall.StallRowControllerBlockEntity;
import dev.silencebound.maxtech.farms.research.FarmsResearch;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biomes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Climate cards (FM7 item 5b): a blank card used in the test world's plains records {@code c:is_plains}; a loot entry
 * behind a biome condition drops with a card whose tag meets the biome and not without a card or with another (the test
 * pack gives silverfish sand in plains, ocelots an emerald in {@code #c:is_jungle}); a stall row's card reaches every
 * stall. Passes are run directly, as in {@link CatalystGameTests}.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class ClimateCardGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final String VAT = "success.curve;success.maxPercent;rolls.nutrientPerRoll;rolls.muPerRoll;"
            + "danger.basicMaxClass";
    private static final String VAT_VALUES = "1=100;100;0;0;5";
    /** Kills per cycle of batch upgrade IV, the preset's 16. */
    private static final int KILLS = 16;
    private static final BlockPos STALL = new BlockPos(4, 1, 1);
    private static final String STALLS = "success.curve;success.maxPercent";
    private static final String STALL_VALUES = "1=100;100";

    private record Test(Consumer<GameTestHelper> function, String options, String values) {
    }

    private static final Map<String, Test> TESTS = Map.ofEntries(
            Map.entry("climate_card_records_plains", new Test(ClimateCardGameTests::recordsPlains, "", "")),
            Map.entry("climate_card_biome_drop", new Test(ClimateCardGameTests::biomeDrop, VAT, VAT_VALUES)),
            Map.entry("climate_card_research_gate",
                    new Test(ClimateCardGameTests::researchGate, VAT + ";research.mode", VAT_VALUES + ";tree")),
            Map.entry("climate_card_row_all_plots", new Test(ClimateCardGameTests::rowAllPlots, STALLS, STALL_VALUES)));

    private ClimateCardGameTests() {
    }

    @SubscribeEvent
    static void registerFunctions(RegisterEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            Consumer<GameTestHelper> function = test.getValue().function();
            event.register(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(test.getKey()), () -> function);
        }
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        for (Map.Entry<String, Test> test : TESTS.entrySet()) {
            String name = test.getKey();
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id(name),
                    new FarmsConfigEnvironment(name, test.getValue().options(), test.getValue().values()));
            event.registerTest(MaxtechFarms.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechFarms.id(name)),
                            new TestData<>(environment, STRUCTURE, 400, 0, true)));
        }
    }

    /**
     * Using one of two blank cards in the plains of the test world keeps one blank and puts a card of
     * {@code c:is_plains} (its most specific tag) in the inventory; using a recorded card does nothing; a blank card
     * does not go in a climate slot, a recorded one does.
     */
    private static void recordsPlains(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1, 1.5)));
        helper.assertTrue(helper.getLevel().getBiome(player.blockPosition()).is(Biomes.PLAINS), "the test world");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BoosterContent.CLIMATE_CARD.get(), 2));
        ItemStack kept = player.getItemInHand(InteractionHand.MAIN_HAND)
                .use(helper.getLevel(), player, InteractionHand.MAIN_HAND).getObject();
        helper.assertValueEqual(kept.getCount(), 1, "one blank card left");
        helper.assertTrue(ClimateCardItem.climate(kept) == null, "still blank");
        ItemStack recorded = ItemStack.EMPTY;
        for (ItemStack stack : player.getInventory().items) {
            if (ClimateCardItem.climate(stack) != null) {
                recorded = stack;
            }
        }
        helper.assertValueEqual(ClimateCardItem.climate(recorded), Tags.Biomes.IS_PLAINS, "the recorded tag");
        helper.assertFalse(Boosters.isClimateCard(kept), "a blank card does not go in a climate slot");
        helper.assertTrue(Boosters.isClimateCard(recorded), "a recorded one does");
        player.setItemInHand(InteractionHand.MAIN_HAND, recorded.copy());
        helper.assertValueEqual(
                player.getItemInHand(InteractionHand.MAIN_HAND)
                        .use(helper.getLevel(), player, InteractionHand.MAIN_HAND).getResult(),
                InteractionResult.PASS, "a recorded card does nothing when used");
        helper.succeed();
    }

    /**
     * Silverfish drop sand only in plains: none without a card (though the vat stands in plains), none with an ocean
     * card, and one per kill with a plains card ({@code c:is_plains} holds {@code minecraft:plains}); their string
     * drops every time.
     */
    private static void biomeDrop(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        GelVat vat = DropTierGameTests.vat(helper, RollGameTests.VAT, "silverfish", 0);
        DropTierGameTests.whenRolling(helper, hub, () -> {
            Map<net.minecraft.world.item.Item, Integer> none = DropTierGameTests.passes(helper, hub, 2);
            helper.assertValueEqual(none.getOrDefault(Items.SAND, 0), 0,
                    "no sand without a card, though the vat stands in plains");
            helper.assertValueEqual(none.getOrDefault(Items.STRING, 0), 2 * KILLS, "string every kill");
            vat.slots().set(GelVat.CLIMATE, ClimateCardItem.recorded(Tags.Biomes.IS_OCEAN));
            helper.assertValueEqual(DropTierGameTests.passes(helper, hub, 2).getOrDefault(Items.SAND, 0), 0,
                    "no sand with an ocean card");
            vat.slots().set(GelVat.CLIMATE, ClimateCardItem.recorded(Tags.Biomes.IS_PLAINS));
            helper.assertValueEqual(DropTierGameTests.passes(helper, hub, 2).getOrDefault(Items.SAND, 0), 2 * KILLS,
                    "sand every kill with a plains card");
        });
    }

    /**
     * With research on, a plains card in a vat of a team without Containment II does nothing (no sand); the Mobs tab's
     * Containment II cell makes it count.
     */
    private static void researchGate(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 0);
        UUID team = UUID.randomUUID();
        GelVat vat = DropTierGameTests.vat(helper, RollGameTests.VAT, "silverfish", 0);
        vat.setOwner(GelVat.ownedBy(team));
        vat.slots().set(GelVat.CLIMATE, ClimateCardItem.recorded(Tags.Biomes.IS_PLAINS));
        DropTierGameTests.whenRolling(helper, hub, () -> {
            helper.assertValueEqual(DropTierGameTests.passes(helper, hub, 2).getOrDefault(Items.SAND, 0), 0,
                    "no sand from an unresearched card");
            helper.assertValueEqual(
                    Research.grant(Research.team(helper.getLevel().getServer(), FarmsResearch.TREE, team),
                            MaxtechFarms.id("mobs/containment_2")),
                    Research.Result.DONE, "granting mobs/containment_2");
            helper.assertValueEqual(DropTierGameTests.passes(helper, hub, 2).getOrDefault(Items.SAND, 0),
                    2 * vat.kills(), "sand every kill once researched");
        });
    }

    /**
     * Two ocelot stalls in one row with a jungle card in the controller: each stall's cycle drops the emerald behind
     * {@code #c:is_jungle}; without the card neither does.
     */
    private static void rowAllPlots(GameTestHelper helper) {
        LabHubBlockEntity hub = MineralVatGameTests.lab(helper, MediumTier.BASIC, 1_000_000, 10_000_000);
        StallRowControllerBlockEntity row = StallRowGameTests.rowWith(helper,
                StallRowGameTests.animal(EntityType.OCELOT, null));
        StallRowGameTests.place(helper, STALL.east());
        StallBlockEntity second = StallRowGameTests.stall(helper, STALL.east());
        second.setSpecimen(StallRowGameTests.animal(EntityType.OCELOT, null));
        DropTierGameTests.whenRolling(helper, hub, () -> {
            helper.assertValueEqual(row.plots().size(), 2, "two stalls in the row");
            helper.assertValueEqual(DropTierGameTests.passes(helper, hub, 2).getOrDefault(Items.EMERALD, 0), 0,
                    "no emerald without a card");
            row.slots().set(row.climateSlot(), ClimateCardItem.recorded(Tags.Biomes.IS_JUNGLE));
            helper.assertValueEqual(DropTierGameTests.passes(helper, hub, 3).getOrDefault(Items.EMERALD, 0), 6,
                    "an emerald per cycle of each stall");
        });
    }
}
