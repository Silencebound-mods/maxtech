package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabRolls;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.vat.VatCage;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.VatClassLine;
import dev.silencebound.maxtech.farms.vat.VatMenu;
import dev.silencebound.maxtech.farms.vat.VatStatus;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.menu.FilterValue;
import dev.silencebound.maxtech.lib.api.menu.MenuTesting;
import dev.silencebound.maxtech.lib.api.menu.MenuValueView;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.transfer.PortFilter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import dev.silencebound.maxtech.lib.shim.saving.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The gel vat's screen: its layout, slots and values, the status line, filter edits, the filter discarding drops at an
 * unchanged cost, and the vat keeping its filter across a save and on its dropped item.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class VatMenuGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final BlockPos VAT = RollGameTests.VAT;
    /** The menu's slots: the vat's, then the player's main inventory and hotbar. */
    private static final int MENU_SLOTS = GelVat.SIZE + 36;
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("vat_menu_opens", VatMenuGameTests::opens),
            Map.entry("vat_menu_values_sync", VatMenuGameTests::valuesSync),
            Map.entry("vat_menu_status", VatMenuGameTests::status),
            Map.entry("vat_menu_filter_edits", VatMenuGameTests::filterEdits),
            Map.entry("vat_menu_hand_opens", VatMenuGameTests::handOpens),
            Map.entry("vat_filter_discards_at_same_cost", VatMenuGameTests::filterDiscards),
            Map.entry("vat_filter_allow_tag", VatMenuGameTests::filterAllowTag),
            Map.entry("vat_filter_save_load", VatMenuGameTests::filterSaveLoad));

    private VatMenuGameTests() {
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
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechFarms.id("vat_menu"),
                FarmsConfigEnvironment.alwaysSucceeds("vat_menu"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name), new FunctionGameTestInstance(
                    ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(name)),
                    new TestData<>(environment, STRUCTURE, 3 * RollGameTests.cycle() + 200, 0, true)));
        }
    }

    /** What a test does with the open menu, within one tick. */
    private interface Body {
        void run(ServerPlayer player, MenuTesting.Session<GelVat> session);
    }

    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static void withMenu(GameTestHelper helper, GelVat vat, Body body) {
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        try (MenuTesting.Session<GelVat> session = MenuTesting.open(VatMenu.SWITCH.definition, player, vat)) {
            body.run(player, session);
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    /**
     * The layout passes Lib's checks; the menu shows the specimen and upgrade slots; shift-clicks put a specimen into
     * its slot; the upgrade slots take nothing yet.
     */
    private static void opens(GameTestHelper helper) {
        helper.assertValueEqual(VatMenu.SWITCH.definition.problems(), List.of(), "layout problems");
        GelVat vat = RollGameTests.vatAt(helper, VAT, null);
        withMenu(helper, vat, (player, session) -> {
            AbstractContainerMenu menu = session.menu();
            helper.assertValueEqual(menu.slots.size(), MENU_SLOTS, "slots");
            player.getInventory().setItem(0, RollGameTests.specimen("silverfish").copyWithCount(2));
            session.shiftClickPlayerSlot(27);
            helper.assertTrue(ItemStack.isSameItemSameComponents(vat.specimen(), RollGameTests.specimen("silverfish")),
                    "shift-clicked specimen in the vat");
            helper.assertValueEqual(vat.specimen().getCount(), 1, "one specimen");
            helper.assertValueEqual(player.getInventory().getItem(0).getCount(), 1, "one left");
            helper.assertTrue(menu.getSlot(GelVat.SPECIMEN).getItem().is(FarmsContent.SPECIMEN.get()),
                    "specimen shown");
            for (int slot = GelVat.UPGRADE_FIRST; slot < GelVat.CATALYST; slot++) {
                helper.assertFalse(vat.slots().accepts(slot, new ItemStack(Items.REDSTONE)), "upgrade slot takes");
                helper.assertFalse(vat.slots().accepts(slot, RollGameTests.specimen("cow")), "upgrade slot takes");
            }
        });
        helper.succeed();
    }

    /** Class, chance, cycle and cost of the specimen reach a client menu; they hide without a specimen. */
    private static void valuesSync(GameTestHelper helper) {
        GelVat vat = RollGameTests.vatAt(helper, VAT, null);
        withMenu(helper, vat, (player, session) -> {
            session.tick();
            helper.assertValueEqual(session.clientValues().get(VatMenu.SWITCH.dangerClass), VatClassLine.NONE,
                    "class, empty");
            helper.assertValueEqual(session.clientValues().get(VatMenu.SWITCH.culturing), 0, "lines hidden");
            vat.setSpecimen(RollGameTests.specimen("cow"));
            session.tick();
            MenuValueView view = session.clientValues();
            helper.assertValueEqual(view.get(VatMenu.SWITCH.dangerClass), VatClassLine.I, "class of a cow");
            helper.assertValueEqual(view.get(VatMenu.SWITCH.culturing), 1, "lines shown");
            helper.assertValueEqual(view.get(VatMenu.SWITCH.chancePercent), 100, "chance (every cycle succeeds here)");
            helper.assertValueEqual(view.get(VatMenu.SWITCH.cycleSeconds),
                    (FarmsServerConfig.rollsCycleTicks(DangerClass.I) + 10) / 20, "cycle");
            helper.assertValueEqual((long) view.get(VatMenu.SWITCH.nutrient), FarmsServerConfig.rollsNutrientPerRoll(),
                    "nutrient per cycle");
            helper.assertValueEqual((long) view.get(VatMenu.SWITCH.mu), FarmsServerConfig.rollsMuPerRoll(),
                    "MU per cycle");
        });
        helper.succeed();
    }

    /** Empty, then no lab, no medium, a class the medium refuses, and culturing. */
    private static void status(GameTestHelper helper) {
        GelVat vat = RollGameTests.vatAt(helper, VAT, null);
        helper.assertValueEqual(VatStatus.of(vat), VatStatus.EMPTY, "empty");
        vat.setSpecimen(RollGameTests.specimen("cow"));
        helper.assertValueEqual(VatStatus.of(vat), VatStatus.NO_LAB, "no lab");
        RollGameTests.lab(helper, 0, 5000);
        GelVat[] big = new GelVat[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.lab().isPresent(), "joined"))
                .thenExecute(() -> {
                    helper.assertValueEqual(VatStatus.of(vat), VatStatus.NO_MEDIUM, "no medium");
                    LabHubBlockEntity hub = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                            .getBlockEntity(helper, new BlockPos(1, 1, 1), LabHubBlockEntity.class);
                    hub.storage().tank().set(FluidKey.of(NutrientFluids.BASIC_SOURCE.get()), 1000);
                    helper.assertValueEqual(VatStatus.of(vat), VatStatus.RUNNING, "culturing");
                    vat.setSpecimen(RollGameTests.specimen("warden"));
                    helper.assertValueEqual(VatStatus.of(vat), VatStatus.WRONG_SIZE, "a warden in 1x1x1");
                    // A warden is 3x3x4 (its model): a new box north and east of the tube, its controller in the
                    // middle of its south side.
                    vat.take();
                    GelVat warden = RollGameTests.cage(helper, VAT, 3, 4, 1, -1);
                    warden.setSpecimen(RollGameTests.specimen("warden"));
                    big[0] = warden;
                }).thenWaitUntil(() -> helper.assertTrue(big[0] != null && big[0].lab().isPresent(), "joined"))
                .thenExecute(() -> helper.assertValueEqual(VatStatus.of(big[0]), VatStatus.CLASS_TOO_HIGH,
                        "a warden in basic medium"))
                .thenSucceed();
    }

    /** Ghost slot and tag clicks with a carried item, the mode toggle and a clear all reach the vat. */
    private static void filterEdits(GameTestHelper helper) {
        GelVat vat = RollGameTests.vatAt(helper, VAT, null);
        withMenu(helper, vat, (player, session) -> {
            session.menu().setCarried(new ItemStack(Items.BEEF));
            helper.assertTrue(session.clickFilterSlot(VatMenu.SWITCH.filter, 2, false), "ghost click taken");
            helper.assertValueEqual(vat.filter().key(2), Optional.of(ItemKey.of(Items.BEEF)), "beef named");
            helper.assertValueEqual(session.menu().getCarried().getCount(), 1, "the carried beef stays");
            helper.assertTrue(session.clickFilterTag(VatMenu.SWITCH.filter, 0, false), "tag click taken");
            helper.assertTrue(vat.filter().tag(0).isPresent(), "a tag of beef named");
            helper.assertTrue(session.pressFilterMode(VatMenu.SWITCH.filter, true), "mode click taken");
            helper.assertValueEqual(vat.filter().mode(), PortFilter.Mode.ALLOW, "allow list");
            session.tick();
            helper.assertValueEqual(session.clientValues().filter(VatMenu.SWITCH.filter), vat.filter(),
                    "client filter");
            session.menu().setCarried(ItemStack.EMPTY);
            helper.assertTrue(session.clickFilterSlot(VatMenu.SWITCH.filter, 2, true), "clear taken");
            helper.assertTrue(vat.filter().key(2).isEmpty(), "cleared");
        });
        helper.succeed();
    }

    /** An empty hand opens the screen; sneaking with an empty hand takes the specimen out instead. */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static void handOpens(GameTestHelper helper) {
        GelVat vat = RollGameTests.vatAt(helper, VAT, "cow");
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        List<GelVat> opened = new ArrayList<>();
        VatCage.openScreenWith((who, which) -> opened.add(which));
        try {
            use(helper, player);
            helper.assertValueEqual(opened, List.of(vat), "screens opened by an empty hand");
            player.setShiftKeyDown(true);
            use(helper, player);
            helper.assertValueEqual(opened.size(), 1, "sneaking opens nothing");
            helper.assertTrue(vat.specimen().isEmpty(), "taken out");
        } finally {
            VatCage.openScreenWith(null);
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** A deny list naming beef discards a cow's beef; the cycle costs what an unfiltered one does. */
    private static void filterDiscards(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        GelVat vat = RollGameTests.vatAt(helper, VAT, "cow");
        vat.setFilter(GelVat.NO_FILTER.withKey(0, ItemKey.of(Items.BEEF)));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "rolled"))
                .thenExecute(() -> {
                    LabRolls rolls = RollGameTests.rolls(helper);
                    helper.assertValueEqual(RollGameTests.count(hub, Items.BEEF), 0, "beef in the output");
                    helper.assertTrue(rolls.discarded() >= 1, "beef discarded: " + rolls.discarded());
                    helper.assertValueEqual(hub.storage().tank().amount(),
                            1000 - FarmsServerConfig.rollsNutrientPerRoll(), "nutrient paid");
                    helper.assertValueEqual(hub.energy().stored(), 5000 - FarmsServerConfig.rollsMuPerRoll(),
                            "MU paid");
                }).thenSucceed();
    }

    /** An allow list with only a tag beef is in keeps the beef and discards the leather. */
    private static void filterAllowTag(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 16_000, 100_000);
        GelVat vat = RollGameTests.vatAt(helper, VAT, "cow");
        ResourceLocation tag = null;
        for (ResourceLocation choice : FilterValue.tagChoices(new ItemStack(Items.BEEF))) {
            if (!new ItemStack(Items.LEATHER).is(TagKey.create(Registries.ITEM, choice))) {
                tag = choice;
                break;
            }
        }
        if (tag == null) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("beef has no tag without leather");
        }
        vat.setFilter(GelVat.NO_FILTER.withTag(0, tag).withMode(PortFilter.Mode.ALLOW));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecute(() -> {
                    // Eight passes at once, so leather (0 to 2 per cow) surely drops at least once.
                    LabRolls rolls = RollGameTests.rolls(helper);
                    long now = helper.getLevel().getGameTime();
                    for (int pass = 0; pass < 8; pass++) {
                        rolls.setNextRolls(now);
                        rolls.runNow(now);
                    }
                    helper.assertValueEqual(rolls.rolled(), 8L, "rolled");
                }).thenExecute(() -> {
                    helper.assertTrue(RollGameTests.count(hub, Items.BEEF) >= 8, "beef kept");
                    helper.assertValueEqual(RollGameTests.count(hub, Items.LEATHER), 0, "leather in the output");
                    helper.assertTrue(RollGameTests.rolls(helper).discarded() > 0, "leather discarded");
                }).thenSucceed();
    }

    /** A vat saved and loaded again keeps its specimen and filter. */
    private static void filterSaveLoad(GameTestHelper helper) {
        GelVat vat = RollGameTests.vatAt(helper, VAT, "cow");
        SlotFilter<ItemKey> filter = GelVat.NO_FILTER.withKey(3, ItemKey.of(Items.LEATHER))
                .withTag(1, ResourceLocation.withDefaultNamespace("wool")).withMode(PortFilter.Mode.ALLOW);
        vat.setFilter(filter);
        GelVat loaded = RollGameTests.reload(helper, vat);
        helper.assertValueEqual(loaded.filter(), filter, "filter after the load");
        helper.assertTrue(ItemStack.isSameItemSameComponents(loaded.specimen(), RollGameTests.specimen("cow")),
                "specimen after the load");
        helper.succeed();
    }

    private static void use(GameTestHelper helper, ServerPlayer player) {
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        BlockPos absolute = helper.absolutePos(VAT);
        player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false));
    }
}
