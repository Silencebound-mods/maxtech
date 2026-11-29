package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.config.FarmsServerConfig;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.lab.LabRolls;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.specimen.DangerClass;
import dev.silencebound.maxtech.farms.vat.GelVatBlock;
import dev.silencebound.maxtech.farms.vat.GelVatBlockEntity;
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
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x2x3");
    private static final BlockPos VAT = RollGameTests.VAT;
    /** The menu's slots: the vat's, then the player's main inventory and hotbar. */
    private static final int MENU_SLOTS = GelVatBlockEntity.SIZE + 36;
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("vat_menu_opens", VatMenuGameTests::opens),
            Map.entry("vat_menu_values_sync", VatMenuGameTests::valuesSync),
            Map.entry("vat_menu_status", VatMenuGameTests::status),
            Map.entry("vat_menu_filter_edits", VatMenuGameTests::filterEdits),
            Map.entry("vat_menu_hand_opens", VatMenuGameTests::handOpens),
            Map.entry("vat_filter_discards_at_same_cost", VatMenuGameTests::filterDiscards),
            Map.entry("vat_filter_allow_tag", VatMenuGameTests::filterAllowTag),
            Map.entry("vat_filter_save_load", VatMenuGameTests::filterSaveLoad),
            Map.entry("vat_drops_filter", VatMenuGameTests::dropsFilter));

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
        void run(ServerPlayer player, MenuTesting.Session<GelVatBlockEntity> session);
    }

    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static void withMenu(GameTestHelper helper, GelVatBlockEntity vat, Body body) {
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        try (MenuTesting.Session<GelVatBlockEntity> session = MenuTesting.open(VatMenu.SWITCH.definition, player,
                vat)) {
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
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, VAT, null);
        withMenu(helper, vat, (player, session) -> {
            AbstractContainerMenu menu = session.menu();
            helper.assertValueEqual(menu.slots.size(), MENU_SLOTS, "slots");
            player.getInventory().setItem(0, RollGameTests.specimen("cow").copyWithCount(2));
            session.shiftClickPlayerSlot(27);
            helper.assertTrue(ItemStack.isSameItemSameComponents(vat.specimen(), RollGameTests.specimen("cow")),
                    "shift-clicked specimen in the vat");
            helper.assertValueEqual(vat.specimen().getCount(), 1, "one specimen");
            helper.assertValueEqual(player.getInventory().getItem(0).getCount(), 1, "one left");
            helper.assertTrue(menu.getSlot(GelVatBlockEntity.SPECIMEN).getItem().is(FarmsContent.SPECIMEN.get()),
                    "specimen shown");
            for (int slot = GelVatBlockEntity.UPGRADE_FIRST; slot < GelVatBlockEntity.SIZE; slot++) {
                helper.assertFalse(vat.slots().accepts(slot, new ItemStack(Items.REDSTONE)), "upgrade slot takes");
                helper.assertFalse(vat.slots().accepts(slot, RollGameTests.specimen("cow")), "upgrade slot takes");
            }
        });
        helper.succeed();
    }

    /** Class, chance, cycle and cost of the specimen reach a client menu; they hide without a specimen. */
    private static void valuesSync(GameTestHelper helper) {
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, VAT, null);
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
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, VAT, null);
        helper.assertValueEqual(VatStatus.of(vat), VatStatus.EMPTY, "empty");
        vat.setSpecimen(RollGameTests.specimen("cow"));
        helper.assertValueEqual(VatStatus.of(vat), VatStatus.NO_LAB, "no lab");
        RollGameTests.lab(helper, 0, 5000);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.lab().isPresent(), "joined"))
                .thenExecute(() -> {
                    helper.assertValueEqual(VatStatus.of(vat), VatStatus.NO_MEDIUM, "no medium");
                    LabHubBlockEntity hub = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                            .getBlockEntity(helper, new BlockPos(1, 1, 1), LabHubBlockEntity.class);
                    hub.storage().tank().set(FluidKey.of(NutrientFluids.BASIC_SOURCE.get()), 1000);
                    helper.assertValueEqual(VatStatus.of(vat), VatStatus.RUNNING, "culturing");
                    vat.setSpecimen(RollGameTests.specimen("warden"));
                    helper.assertValueEqual(VatStatus.of(vat), VatStatus.CLASS_TOO_HIGH, "a warden in basic medium");
                }).thenSucceed();
    }

    /** Ghost slot and tag clicks with a carried item, the mode toggle and a clear all reach the vat. */
    private static void filterEdits(GameTestHelper helper) {
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, VAT, null);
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
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, VAT, "cow");
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        List<GelVatBlockEntity> opened = new ArrayList<>();
        GelVatBlock.openScreenWith((who, which) -> opened.add(which));
        try {
            use(helper, player);
            helper.assertValueEqual(opened, List.of(vat), "screens opened by an empty hand");
            player.setShiftKeyDown(true);
            use(helper, player);
            helper.assertValueEqual(opened.size(), 1, "sneaking opens nothing");
            helper.assertTrue(vat.specimen().isEmpty(), "taken out");
        } finally {
            GelVatBlock.openScreenWith(null);
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** A deny list naming beef discards a cow's beef; the cycle costs what an unfiltered one does. */
    private static void filterDiscards(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, VAT, "cow");
        vat.setFilter(GelVatBlockEntity.NO_FILTER.withKey(0, ItemKey.of(Items.BEEF)));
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
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, VAT, "cow");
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
        vat.setFilter(GelVatBlockEntity.NO_FILTER.withTag(0, tag).withMode(PortFilter.Mode.ALLOW));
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
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, VAT, "cow");
        SlotFilter<ItemKey> filter = GelVatBlockEntity.NO_FILTER.withKey(3, ItemKey.of(Items.LEATHER))
                .withTag(1, ResourceLocation.withDefaultNamespace("wool")).withMode(PortFilter.Mode.ALLOW);
        vat.setFilter(filter);
        CompoundTag saved = vat.saveCustomOnly(helper.getLevel().registryAccess());
        helper.setBlock(VAT, Blocks.AIR);
        helper.setBlock(VAT, FarmsContent.GEL_VAT.get());
        GelVatBlockEntity loaded = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper,
                VAT, GelVatBlockEntity.class);
        loaded.loadWithComponents(saved, helper.getLevel().registryAccess());
        helper.assertValueEqual(loaded.filter(), filter, "filter after the load");
        helper.assertTrue(ItemStack.isSameItemSameComponents(loaded.specimen(), RollGameTests.specimen("cow")),
                "specimen after the load");
        helper.succeed();
    }

    /** A broken vat drops itself with its filter, which comes back when it is placed; a new vat drops plain. */
    private static void dropsFilter(GameTestHelper helper) {
        GelVatBlockEntity vat = RollGameTests.vatAt(helper, VAT, null);
        helper.assertTrue(vat.isPristine(), "a new vat is pristine");
        SlotFilter<ItemKey> filter = GelVatBlockEntity.NO_FILTER.withKey(0, ItemKey.of(Items.BEEF));
        vat.setFilter(filter);
        helper.assertFalse(vat.isPristine(), "a filter is worth keeping");
        helper.getLevel().destroyBlock(helper.absolutePos(VAT), true);
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(VAT)).inflate(3),
                entity -> entity.getItem().is(FarmsContent.GEL_VAT_ITEM.get()));
        helper.assertValueEqual(drops.size(), 1, "dropped vats");
        ItemStack item = drops.get(0).getItem().copy();
        drops.get(0).discard();
        BlockPos place = new BlockPos(5, 1, 1);
        helper.setBlock(place.below(), Blocks.STONE);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        BlockPos below = helper.absolutePos(place.below());
        item.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(below), Direction.UP, below, false)));
        GelVatBlockEntity placed = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers.getBlockEntity(helper,
                place, GelVatBlockEntity.class);
        helper.assertValueEqual(placed.filter(), filter, "the filter came back");
        helper.succeed();
    }

    private static void use(GameTestHelper helper, ServerPlayer player) {
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        BlockPos absolute = helper.absolutePos(VAT);
        player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false));
    }
}
