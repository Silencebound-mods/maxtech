package dev.silencebound.maxtech.farms.neoforge.gametest;

import dev.silencebound.maxtech.farms.MaxtechFarms;
import dev.silencebound.maxtech.farms.forge.BioForgeBlockEntity;
import dev.silencebound.maxtech.farms.forge.BioForgeContent;
import dev.silencebound.maxtech.farms.forge.BioForgeMenu;
import dev.silencebound.maxtech.farms.forge.BioForgeStatus;
import dev.silencebound.maxtech.farms.hub.LabHubBlockEntity;
import dev.silencebound.maxtech.farms.machine.HologramMode;
import dev.silencebound.maxtech.farms.machine.MachineDisplay;
import dev.silencebound.maxtech.farms.machine.MachineTabs;
import dev.silencebound.maxtech.farms.machine.PanelSide;
import dev.silencebound.maxtech.farms.lab.LabRolls;
import dev.silencebound.maxtech.farms.material.MineralBed;
import dev.silencebound.maxtech.farms.nutrient.MediumTier;
import dev.silencebound.maxtech.farms.mineral.MineralVatBlockEntity;
import dev.silencebound.maxtech.farms.mineral.MineralVatContent;
import dev.silencebound.maxtech.farms.mineral.MineralVatMenu;
import dev.silencebound.maxtech.farms.mineral.MineralVatStatus;
import dev.silencebound.maxtech.farms.nutrient.NutrientFluids;
import dev.silencebound.maxtech.farms.registry.FarmsContent;
import dev.silencebound.maxtech.farms.vat.GelVat;
import dev.silencebound.maxtech.farms.vat.VatControllerBlockEntity;
import dev.silencebound.maxtech.farms.vat.VatMenu;
import dev.silencebound.maxtech.farms.vat.VatSettings;
import dev.silencebound.maxtech.farms.vat.VatStatus;
import dev.silencebound.maxtech.lib.api.machine.MachineLabel;
import dev.silencebound.maxtech.lib.api.machine.PulseOverflow;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.lib.api.menu.CycleAction;
import dev.silencebound.maxtech.lib.api.menu.MenuDefinition;
import dev.silencebound.maxtech.lib.api.menu.MenuTab;
import dev.silencebound.maxtech.lib.api.menu.MenuTesting;
import dev.silencebound.maxtech.lib.api.menu.OnOff;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.transfer.PortFaceMode;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The machines' settings tabs (owner 2026-12-08): the hologram is off on a new machine, and the display settings,
 * redstone mode and label survive a break and a placement and reach clients; the tabs each machine declares; redstone
 * stops a gel vat and a bio-forge; the bio-forge's Sides tab sets which faces pipes and hoppers can use.
 */
@EventBusSubscriber(modid = MaxtechFarms.MOD_ID)
public final class MachineSettingsGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechFarms.id("empty_7x5x4");
    private static final BlockPos VAT = RollGameTests.VAT;
    private static final BlockPos MINERAL = new BlockPos(1, 1, 2);
    private static final BlockPos FORGE = new BlockPos(5, 1, 2);
    private static final MachineDisplay SHOWN = new MachineDisplay(true, HologramMode.ALWAYS, PanelSide.LEFT, false);
    private static final MachineLabel LABEL = new MachineLabel("Cows", DyeColor.LIME);
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
            Map.entry("vat_settings_kept", MachineSettingsGameTests::vatSettingsKept),
            Map.entry("vat_settings_tabs", MachineSettingsGameTests::vatTabs),
            Map.entry("vat_settings_redstone_with_signal", MachineSettingsGameTests::vatRedstone),
            Map.entry("mineral_settings_kept", MachineSettingsGameTests::mineralSettingsKept),
            Map.entry("bio_forge_settings_redstone", MachineSettingsGameTests::forgeRedstone),
            Map.entry("bio_forge_settings_sides", MachineSettingsGameTests::forgeSides),
            Map.entry("bio_forge_settings_kept", MachineSettingsGameTests::forgeSettingsKept),
            Map.entry("vat_settings_redstone_stops_cycle", MachineSettingsGameTests::vatRedstoneStopsCycle),
            Map.entry("mineral_settings_redstone", MachineSettingsGameTests::mineralRedstone),
            Map.entry("bio_forge_settings_redstone_keeps_progress", MachineSettingsGameTests::forgeKeepsProgress),
            Map.entry("vat_settings_pulse_drop", MachineSettingsGameTests::vatPulseDrop),
            Map.entry("vat_settings_pulse_unpaid", MachineSettingsGameTests::vatPulseUnpaid),
            Map.entry("vat_settings_pulse_queue", MachineSettingsGameTests::vatPulseQueue),
            Map.entry("mineral_settings_pulse", MachineSettingsGameTests::mineralPulse),
            Map.entry("bio_forge_settings_pulse_drop", MachineSettingsGameTests::forgePulseDrop),
            Map.entry("bio_forge_settings_pulse_queue", MachineSettingsGameTests::forgePulseQueue),
            Map.entry("settings_old_save_defaults", MachineSettingsGameTests::oldSaveDefaults));

    private MachineSettingsGameTests() {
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
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(
                MaxtechFarms.id("machine_settings"), FarmsConfigEnvironment.alwaysSucceeds("machine_settings"));
        for (String name : TESTS.keySet()) {
            event.registerTest(MaxtechFarms.id(name), new FunctionGameTestInstance(
                    ResourceKey.create(dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION,
                            MaxtechFarms.id(name)),
                    new TestData<>(environment, STRUCTURE, 4 * RollGameTests.cycle() + 400, 0, true)));
        }
    }

    /**
     * A new vat's hologram is off; the display, redstone mode and label it was given travel to clients with the look,
     * drop on the controller's item and come back on the vat the item forms.
     */
    private static void vatSettingsKept(GameTestHelper helper) {
        GelVat vat = RollGameTests.vatAt(helper, VAT, "cow");
        helper.assertValueEqual(vat.display(), MachineDisplay.DEFAULT, "a new vat's display");
        helper.assertFalse(vat.display().hologram(), "a new vat's hologram is off");
        helper.assertTrue(vat.settings().isEmpty(), "a new vat keeps no settings");
        vat.setDisplay(SHOWN);
        vat.redstone().setMode(RedstoneMode.PULSE);
        vat.redstone().setOverflow(PulseOverflow.QUEUE);
        vat.setLabel(LABEL);
        VatControllerBlockEntity controller = GameTestHelpers.getBlockEntity(helper, VAT,
                VatControllerBlockEntity.class);
        CompoundTag update = controller.getUpdateTag(helper.getLevel().registryAccess());
        helper.assertValueEqual(MachineDisplay.read(update.getCompound("display")), SHOWN, "the display on the wire");
        helper.getLevel().destroyBlock(helper.absolutePos(VAT), true);
        VatSettings expected = new VatSettings(GelVat.NO_FILTER, vat.chosenRate(), SHOWN, RedstoneMode.PULSE,
                PulseOverflow.QUEUE, LABEL);
        ItemStack item = takeDrop(helper, stack -> stack.is(FarmsContent.VAT_CONTROLLER_ITEM.get()));
        helper.assertValueEqual(item.get(FarmsContent.VAT_SETTINGS.get()), expected, "the controller item's settings");
        place(helper, helper.makeMockPlayer(GameType.SURVIVAL), item, VAT);
        GelVat placed = RollGameTests.vat(helper, VAT);
        helper.assertTrue(placed != vat, "a new vat");
        helper.assertValueEqual(placed.display(), SHOWN, "the display came back");
        helper.assertValueEqual(placed.redstone().mode(), RedstoneMode.PULSE, "the redstone mode came back");
        helper.assertValueEqual(placed.redstone().overflow(), PulseOverflow.QUEUE, "the overflow came back");
        helper.assertValueEqual(placed.label(), LABEL, "the label came back");
        helper.succeed();
    }

    /**
     * The gel vat's screen has the Hologram, Machine, Label and Guide tabs and passes Lib's checks; its rows set the
     * vat's display and redstone mode, which reach the client values.
     */
    @SuppressWarnings("removal") // GameTestHelper's only way to a ServerPlayer with a connection; no replacement yet
    private static void vatTabs(GameTestHelper helper) {
        assertTabs(helper, VatMenu.SWITCH.definition, List.of(MachineTabs.HOLOGRAM_TAB_KEY, MachineTabs.MACHINE_TAB_KEY,
                "gui.maxtech_lib.tab.label", "gui.maxtech_lib.tab.guide"));
        assertTabs(helper, MineralVatMenu.SWITCH.definition, List.of(MachineTabs.HOLOGRAM_TAB_KEY,
                MachineTabs.MACHINE_TAB_KEY, "gui.maxtech_lib.tab.label", "gui.maxtech_lib.tab.guide"));
        assertTabs(helper, BioForgeMenu.MENU, List.of(MachineTabs.MACHINE_TAB_KEY, "gui.maxtech_lib.faces.tab",
                "gui.maxtech_lib.tab.label", "gui.maxtech_lib.tab.guide"));
        GelVat vat = RollGameTests.vatAt(helper, VAT, "cow");
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        VatMenu menu = VatMenu.SWITCH;
        try (MenuTesting.Session<GelVat> session = MenuTesting.open(menu.definition, player, vat)) {
            helper.assertTrue(session.pressCycleButton(menu.hologram.show(), OnOff.ON), "show the hologram");
            helper.assertTrue(session.pressCycleButton(menu.hologram.side(), PanelSide.BACK), "the back");
            helper.assertTrue(session.pressCycleButton(menu.machine.redstone(), RedstoneMode.WITHOUT_SIGNAL),
                    "without signal");
            CycleAction<OnOff> inside = menu.machine.inside();
            if (inside == null) {
                throw new GameTestAssertException("the gel vat has no inside view row");
            }
            helper.assertTrue(session.pressCycleButton(inside, OnOff.OFF), "inside view off");
            session.tick();
            helper.assertValueEqual(session.clientValues().get(menu.hologram.show().value()), OnOff.ON, "mirror");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.assertValueEqual(vat.display(), new MachineDisplay(true, HologramMode.LOOKED_AT, PanelSide.BACK, false),
                "the vat's display");
        helper.assertValueEqual(vat.redstone().mode(), RedstoneMode.WITHOUT_SIGNAL, "the vat's redstone mode");
        helper.succeed();
    }

    private static void assertTabs(GameTestHelper helper, MenuDefinition<?> definition, List<String> expected) {
        helper.assertTrue(definition.problems().isEmpty(), "problems: " + definition.problems());
        List<String> declared = new ArrayList<>();
        for (MenuTab tab : definition.tabs()) {
            declared.add(tab.titleKey());
        }
        helper.assertValueEqual(declared, expected, "tabs in column order");
    }

    /**
     * With the redstone mode on With signal, a vat whose controller gets no signal does not roll and says so; a
     * redstone block beside the controller starts it.
     */
    private static void vatRedstone(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        GelVat vat = RollGameTests.vatAt(helper, VAT, "cow");
        vat.redstone().setMode(RedstoneMode.WITH_SIGNAL);
        helper.startSequence().thenExecuteAfter(2 * RollGameTests.cycle() + 40, () -> {
            helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "rolls without a signal");
            helper.assertValueEqual(VatStatus.of(vat), VatStatus.REDSTONE_OFF, "status without a signal");
            helper.setBlock(VAT.above(), Blocks.REDSTONE_BLOCK);
        }).thenWaitUntil(() -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "rolls with a signal"))
                .thenExecute(() -> {
                    helper.assertTrue(vat.redstone().powered(), "the controller reads the signal");
                    helper.assertTrue(RollGameTests.count(hub, Items.BEEF) >= 1, "cow loot");
                }).thenSucceed();
    }

    /**
     * A new mineral vat's hologram is off; its display, redstone mode and label drop on its item and come back, and the
     * placed vat's front is the side that faced the placer.
     */
    private static void mineralSettingsKept(GameTestHelper helper) {
        helper.setBlock(MINERAL, MineralVatContent.MINERAL_VAT.get());
        MineralVatBlockEntity vat = GameTestHelpers.getBlockEntity(helper, MINERAL, MineralVatBlockEntity.class);
        helper.assertValueEqual(vat.display(), MachineDisplay.DEFAULT, "a new vat's display");
        helper.assertTrue(vat.isPristine(), "a new vat is pristine");
        vat.setDisplay(SHOWN);
        vat.redstone().setMode(RedstoneMode.PULSE);
        vat.redstone().setOverflow(PulseOverflow.QUEUE);
        vat.setLabel(LABEL);
        ItemStack item = vat.toItemStack(helper.getLevel().registryAccess());
        helper.setBlock(MINERAL, Blocks.AIR);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setYRot(90F);
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        BlockPos at = helper.absolutePos(MINERAL);
        item.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false)));
        MineralVatBlockEntity placed = GameTestHelpers.getBlockEntity(helper, MINERAL, MineralVatBlockEntity.class);
        helper.assertValueEqual(placed.display(), SHOWN, "the display came back");
        helper.assertValueEqual(placed.redstone().mode(), RedstoneMode.PULSE, "the redstone mode came back");
        helper.assertValueEqual(placed.redstone().overflow(), PulseOverflow.QUEUE, "the overflow came back");
        helper.assertValueEqual(placed.label(), LABEL, "the label came back");
        helper.assertValueEqual(placed.front(), Direction.EAST, "the front faces the placer, who looked west");
        helper.succeed();
    }

    /** With signal: a forge with a smelt ready does not start without a signal, and does with one. */
    private static void forgeRedstone(GameTestHelper helper) {
        BioForgeBlockEntity forge = forge(helper);
        forge.redstone().setMode(RedstoneMode.WITH_SIGNAL);
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST, new ItemStack(Items.COPPER_INGOT));
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST + 1, new ItemStack(Items.BONE_MEAL));
        forge.slots().set(BioForgeBlockEntity.FUEL, new ItemStack(BioForgeContent.BIOMASS.get()));
        helper.startSequence().thenExecuteAfter(20, () -> {
            helper.assertValueEqual(forge.status(), BioForgeStatus.REDSTONE_OFF, "status without a signal");
            helper.assertValueEqual(forge.progress(), 0, "no progress without a signal");
            helper.setBlock(FORGE.above(), Blocks.REDSTONE_BLOCK);
        }).thenWaitUntil(() -> helper.assertValueEqual(
                forge.slots().stack(BioForgeBlockEntity.RESULT).is(BioForgeContent.BIO_BRONZE_INGOT.get()), true,
                "smelted with a signal")).thenSucceed();
    }

    /**
     * The default faces are In on top and the sides and Out below; a face set off in the Sides tab has no item
     * capability, and one set Out gives results.
     */
    // removal: GameTestHelper's only way to a ServerPlayer with a connection; ReferenceEquality: which view a face
    // gets is the point
    @SuppressWarnings({"removal", "ReferenceEquality"})
    private static void forgeSides(GameTestHelper helper) {
        BioForgeBlockEntity forge = forge(helper);
        for (Direction face : Direction.values()) {
            helper.assertValueEqual(forge.port().settings().mode(ResourceTypes.ITEM, face),
                    face == Direction.DOWN ? PortFaceMode.PUSH : PortFaceMode.PULL, "default " + face);
        }
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        try (MenuTesting.Session<BioForgeBlockEntity> session = MenuTesting.open(BioForgeMenu.MENU, player, forge)) {
            helper.assertTrue(
                    session.pressFace(BioForgeMenu.SIDES, ResourceTypes.ITEM, Direction.EAST, PortFaceMode.OFF),
                    "east off");
            helper.assertTrue(
                    session.pressFace(BioForgeMenu.SIDES, ResourceTypes.ITEM, Direction.WEST, PortFaceMode.PUSH),
                    "west out");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        BlockPos at = helper.absolutePos(FORGE);
        helper.assertTrue(helper.getLevel().getCapability(Capabilities.Item.BLOCK, at, Direction.EAST) == null,
                "no capability on an off face");
        helper.assertTrue(forge.itemHandler(Direction.WEST) == forge.itemHandler(Direction.DOWN), "west gives results");
        helper.assertTrue(forge.itemHandler(Direction.UP) != forge.itemHandler(Direction.DOWN), "top takes inputs");
        helper.succeed();
    }

    /** The forge's redstone mode, label and faces drop on its item and come back. */
    private static void forgeSettingsKept(GameTestHelper helper) {
        BioForgeBlockEntity forge = forge(helper);
        helper.assertTrue(forge.isPristine(), "a new forge is pristine");
        forge.redstone().setMode(RedstoneMode.PULSE);
        forge.redstone().setOverflow(PulseOverflow.QUEUE);
        forge.setLabel(LABEL);
        forge.port()
                .setSettings(forge.port().settings().withMode(ResourceTypes.ITEM, Direction.NORTH, PortFaceMode.OFF));
        helper.assertFalse(forge.isPristine(), "a set forge keeps its settings");
        ItemStack item = forge.toItemStack(helper.getLevel().registryAccess());
        helper.setBlock(FORGE, Blocks.AIR);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        BlockPos at = helper.absolutePos(FORGE);
        item.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false)));
        BioForgeBlockEntity placed = GameTestHelpers.getBlockEntity(helper, FORGE, BioForgeBlockEntity.class);
        helper.assertValueEqual(placed.redstone().mode(), RedstoneMode.PULSE, "the redstone mode came back");
        helper.assertValueEqual(placed.redstone().overflow(), PulseOverflow.QUEUE, "the overflow came back");
        helper.assertValueEqual(placed.label(), LABEL, "the label came back");
        helper.assertValueEqual(placed.port().settings().mode(ResourceTypes.ITEM, Direction.NORTH), PortFaceMode.OFF,
                "the faces came back");
        helper.succeed();
    }

    /**
     * A vat stopped by redstone in the middle of a cycle drops that cycle, rolls nothing while stopped, and starts a
     * whole new cycle when the signal comes: one roll in all.
     */
    private static void vatRedstoneStopsCycle(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        GelVat vat = RollGameTests.vatAt(helper, VAT, "cow");
        long[] powered = new long[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecuteAfter(RollGameTests.cycle() / 4, () -> {
                    vat.redstone().setMode(RedstoneMode.WITH_SIGNAL);
                    helper.assertValueEqual(vat.nextRoll(), -1L, "the stopped vat's cycle is dropped");
                }).thenExecuteAfter(RollGameTests.cycle() + 20, () -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "rolls while stopped");
                    powered[0] = helper.getLevel().getGameTime();
                    helper.setBlock(VAT.above(), Blocks.REDSTONE_BLOCK);
                }).thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a new cycle started"))
                .thenExecute(() -> {
                    helper.assertTrue(vat.nextRoll() >= powered[0] + RollGameTests.cycle() - 5,
                            "the new cycle is a whole one");
                    rollNow(helper);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one roll in all");
                }).thenSucceed();
    }

    /** A mineral vat stopped by redstone mid-cycle drops the cycle and rolls once after the signal comes. */
    private static void mineralRedstone(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        MineralVatBlockEntity vat = MineralVatGameTests.mineralVat(helper, VAT, MineralBed.PHOSPHORITE);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a cycle started"))
                .thenExecuteAfter(20, () -> {
                    vat.redstone().setMode(RedstoneMode.WITH_SIGNAL);
                    helper.assertValueEqual(vat.nextRoll(), -1L, "the stopped vat's cycle is dropped");
                }).thenExecuteAfter(40, () -> {
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "rolls while stopped");
                    helper.assertValueEqual(MineralVatStatus.of(vat), MineralVatStatus.REDSTONE_OFF, "status");
                    helper.setBlock(VAT.above(), Blocks.REDSTONE_BLOCK);
                }).thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "a new cycle started"))
                .thenExecute(() -> {
                    rollNow(helper);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one roll in all");
                }).thenSucceed();
    }

    /** A smelt stopped mid-run keeps its progress and finishes after the signal comes. */
    private static void forgeKeepsProgress(GameTestHelper helper) {
        BioForgeBlockEntity forge = forge(helper);
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST, new ItemStack(Items.COPPER_INGOT));
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST + 1, new ItemStack(Items.BONE_MEAL));
        forge.slots().set(BioForgeBlockEntity.FUEL, new ItemStack(BioForgeContent.BIOMASS.get(), 8));
        int[] kept = new int[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(forge.progress() >= 10, "the smelt runs"))
                .thenExecute(() -> forge.redstone().setMode(RedstoneMode.WITH_SIGNAL)).thenExecuteAfter(3, () -> {
                    helper.assertValueEqual(forge.status(), BioForgeStatus.REDSTONE_OFF, "stopped");
                    kept[0] = forge.progress();
                    helper.assertTrue(kept[0] >= 10, "progress kept, " + kept[0]);
                }).thenExecuteAfter(40, () -> {
                    helper.assertValueEqual(forge.progress(), kept[0], "progress while stopped");
                    helper.setBlock(FORGE.above(), Blocks.REDSTONE_BLOCK);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        forge.slots().stack(BioForgeBlockEntity.RESULT).is(BioForgeContent.BIO_BRONZE_INGOT.get()),
                        "smelted after the signal"))
                .thenSucceed();
    }

    /**
     * Pulse on a gel vat: nothing without a pulse, one cycle per edge, a pulse during the run is dropped, and the
     * signal staying on counts nothing more.
     */
    private static void vatPulseDrop(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        GelVat vat = RollGameTests.vatAt(helper, VAT, "cow");
        vat.redstone().setMode(RedstoneMode.PULSE);
        helper.startSequence().thenExecuteAfter(40, () -> {
            helper.assertValueEqual(vat.nextRoll(), -1L, "a cycle without a pulse");
            helper.assertValueEqual(VatStatus.of(vat), VatStatus.REDSTONE_OFF, "status without a pulse");
            helper.setBlock(VAT.above(), Blocks.REDSTONE_BLOCK);
        }).thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "the pulse started a cycle"))
                .thenExecute(() -> helper.setBlock(VAT.above(), Blocks.AIR))
                .thenExecuteAfter(2, () -> helper.setBlock(VAT.above(), Blocks.REDSTONE_BLOCK))
                .thenExecuteAfter(2, () -> {
                    helper.assertValueEqual(vat.redstone().pendingPulses(), 0, "a pulse during the run is dropped");
                    rollNow(helper);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle per pulse");
                    helper.assertValueEqual(vat.nextRoll(), -1L, "no cycle after the run");
                    helper.assertFalse(vat.redstone().pulseRunning(), "the run ended");
                }).thenExecuteAfter(40, () -> {
                    helper.assertValueEqual(vat.nextRoll(), -1L, "a held signal started another cycle");
                    helper.setBlock(VAT.above(), Blocks.AIR);
                }).thenExecuteAfter(2, () -> helper.setBlock(VAT.above(), Blocks.REDSTONE_BLOCK))
                .thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "the second pulse started a cycle"))
                .thenExecute(() -> {
                    rollNow(helper);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 2L, "two pulses, two cycles");
                }).thenSucceed();
    }

    /** A pulse's cycle that could not roll (an empty tank) does not use the pulse up; filling the tank rolls once. */
    private static void vatPulseUnpaid(GameTestHelper helper) {
        LabHubBlockEntity hub = RollGameTests.lab(helper, 1000, 5000);
        GelVat vat = RollGameTests.vatAt(helper, VAT, "cow");
        vat.redstone().setMode(RedstoneMode.PULSE);
        FluidKey nutrient = FluidKey.of(NutrientFluids.BASIC_SOURCE.get());
        helper.startSequence().thenExecute(() -> helper.setBlock(VAT.above(), Blocks.REDSTONE_BLOCK))
                .thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "the pulse started a cycle"))
                .thenExecute(() -> {
                    hub.storage().tank().set(nutrient, 0);
                    rollNow(helper);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 0L, "rolled without nutrient");
                    helper.assertTrue(vat.redstone().pulseRunning(), "the pulse is still held");
                    hub.storage().tank().set(nutrient, 1000);
                    rollNow(helper);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "rolled once with nutrient");
                    helper.assertFalse(vat.redstone().pulseRunning(), "the run ended");
                }).thenSucceed();
    }

    /** With Queue a pulse during the run waits and starts the next cycle when the run ends. */
    private static void vatPulseQueue(GameTestHelper helper) {
        RollGameTests.lab(helper, 1000, 5000);
        GelVat vat = RollGameTests.vatAt(helper, VAT, "cow");
        vat.redstone().setMode(RedstoneMode.PULSE);
        vat.redstone().setOverflow(PulseOverflow.QUEUE);
        helper.startSequence().thenExecute(() -> helper.setBlock(VAT.above(), Blocks.REDSTONE_BLOCK))
                .thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "the pulse started a cycle"))
                .thenExecute(() -> helper.setBlock(VAT.above(), Blocks.AIR))
                .thenExecuteAfter(2, () -> helper.setBlock(VAT.above(), Blocks.REDSTONE_BLOCK))
                .thenExecuteAfter(2, () -> {
                    helper.assertValueEqual(vat.redstone().pendingPulses(), 1, "the pulse waits");
                    rollNow(helper);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "first cycle");
                    helper.assertTrue(vat.nextRoll() >= 0, "the queued pulse started the next cycle");
                    helper.assertValueEqual(vat.redstone().pendingPulses(), 0, "the queue is used");
                    rollNow(helper);
                    helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 2L, "second cycle");
                    helper.assertValueEqual(vat.nextRoll(), -1L, "nothing more queued");
                }).thenSucceed();
    }

    /** Pulse on a mineral vat: one cycle per edge. */
    private static void mineralPulse(GameTestHelper helper) {
        MineralVatGameTests.lab(helper, MediumTier.BASIC, 1000, 5000);
        MineralVatBlockEntity vat = MineralVatGameTests.mineralVat(helper, VAT, MineralBed.PHOSPHORITE);
        vat.redstone().setMode(RedstoneMode.PULSE);
        helper.startSequence().thenExecuteAfter(40, () -> {
            helper.assertValueEqual(vat.nextRoll(), -1L, "a cycle without a pulse");
            helper.setBlock(VAT.above(), Blocks.REDSTONE_BLOCK);
        }).thenWaitUntil(() -> helper.assertTrue(vat.nextRoll() >= 0, "the pulse started a cycle")).thenExecute(() -> {
            rollNow(helper);
            helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "one cycle per pulse");
            helper.assertValueEqual(vat.nextRoll(), -1L, "no cycle after the run");
        }).thenExecuteAfter(40,
                () -> helper.assertValueEqual(RollGameTests.rolls(helper).rolled(), 1L, "a held signal rolled again"))
                .thenSucceed();
    }

    /** Pulse on the forge: one smelt per pulse, and a pulse during the smelt is dropped. */
    private static void forgePulseDrop(GameTestHelper helper) {
        BioForgeBlockEntity forge = pulseForge(helper, PulseOverflow.DROP);
        helper.startSequence().thenExecuteAfter(20, () -> {
            helper.assertValueEqual(forge.status(), BioForgeStatus.REDSTONE_OFF, "status without a pulse");
            helper.assertValueEqual(forge.progress(), 0, "progress without a pulse");
            helper.setBlock(FORGE.above(), Blocks.REDSTONE_BLOCK);
        }).thenWaitUntil(() -> helper.assertTrue(forge.progress() >= 10, "the pulse started a smelt"))
                .thenExecute(() -> helper.setBlock(FORGE.above(), Blocks.AIR))
                .thenExecuteAfter(2, () -> helper.setBlock(FORGE.above(), Blocks.REDSTONE_BLOCK))
                .thenWaitUntil(() -> helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.RESULT).getCount() == 1,
                        "one smelt done"))
                .thenExecuteAfter(120, () -> {
                    helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.RESULT).getCount(), 1,
                            "a second smelt without a pulse");
                    helper.assertValueEqual(forge.status(), BioForgeStatus.REDSTONE_OFF, "waits for a pulse");
                }).thenSucceed();
    }

    /** With Queue a pulse during the smelt starts the next smelt at once. */
    private static void forgePulseQueue(GameTestHelper helper) {
        BioForgeBlockEntity forge = pulseForge(helper, PulseOverflow.QUEUE);
        helper.startSequence().thenExecuteAfter(5, () -> helper.setBlock(FORGE.above(), Blocks.REDSTONE_BLOCK))
                .thenWaitUntil(() -> helper.assertTrue(forge.progress() >= 10, "the pulse started a smelt"))
                .thenExecute(() -> helper.setBlock(FORGE.above(), Blocks.AIR))
                .thenExecuteAfter(2, () -> helper.setBlock(FORGE.above(), Blocks.REDSTONE_BLOCK))
                .thenWaitUntil(() -> helper.assertTrue(forge.slots().stack(BioForgeBlockEntity.RESULT).getCount() == 2,
                        "two smelts done"))
                .thenExecuteAfter(120,
                        () -> helper.assertValueEqual(forge.slots().stack(BioForgeBlockEntity.RESULT).getCount(), 2,
                                "a third smelt"))
                .thenSucceed();
    }

    /** A forge in Pulse with inputs and fuel for three smelts. */
    private static BioForgeBlockEntity pulseForge(GameTestHelper helper, PulseOverflow overflow) {
        BioForgeBlockEntity forge = forge(helper);
        forge.redstone().setMode(RedstoneMode.PULSE);
        forge.redstone().setOverflow(overflow);
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST, new ItemStack(Items.COPPER_INGOT, 3));
        forge.slots().set(BioForgeBlockEntity.INPUT_FIRST + 1, new ItemStack(Items.BONE_MEAL, 3));
        forge.slots().set(BioForgeBlockEntity.FUEL, new ItemStack(BioForgeContent.BIOMASS.get(), 16));
        return forge;
    }

    /** Ends the running cycle of every vat of the lab now, as the pass would at its end. */
    private static void rollNow(GameTestHelper helper) {
        LabRolls rolls = RollGameTests.rolls(helper);
        long now = helper.getLevel().getGameTime();
        rolls.setNextRolls(now);
        rolls.runNow(now);
    }

    /**
     * A block saved before the settings existed (no display, redstone, label or faces) loads with the defaults: the
     * hologram off, redstone Ignore, no label and the default faces.
     */
    private static void oldSaveDefaults(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        GelVat vat = RollGameTests.vatAt(helper, VAT, "cow");
        vat.setDisplay(SHOWN);
        vat.redstone().setMode(RedstoneMode.WITH_SIGNAL);
        vat.setLabel(LABEL);
        GelVat loadedVat = RollGameTests.reload(helper, vat, state -> {
            state.remove("display");
            state.remove("redstone");
            state.remove("label");
        });
        helper.assertValueEqual(loadedVat.display(), MachineDisplay.DEFAULT, "vat display");
        helper.assertFalse(loadedVat.display().hologram(), "vat hologram off");
        helper.assertValueEqual(loadedVat.redstone().mode(), RedstoneMode.IGNORE, "vat redstone");
        helper.assertTrue(loadedVat.label().isEmpty(), "vat label");

        helper.setBlock(MINERAL, MineralVatContent.MINERAL_VAT.get());
        MineralVatBlockEntity mineral = GameTestHelpers.getBlockEntity(helper, MINERAL, MineralVatBlockEntity.class);
        mineral.setDisplay(SHOWN);
        mineral.redstone().setMode(RedstoneMode.WITH_SIGNAL);
        mineral.setLabel(LABEL);
        CompoundTag mineralTag = mineral.saveWithoutMetadata(registries);
        mineralTag.remove("display");
        mineralTag.remove("redstone");
        mineralTag.remove("label");
        MineralVatBlockEntity oldMineral = new MineralVatBlockEntity(mineral.getBlockPos(), mineral.getBlockState());
        oldMineral.loadWithComponents(mineralTag, registries);
        helper.assertValueEqual(oldMineral.display(), MachineDisplay.DEFAULT, "mineral display");
        helper.assertValueEqual(oldMineral.redstone().mode(), RedstoneMode.IGNORE, "mineral redstone");
        helper.assertTrue(oldMineral.label().isEmpty(), "mineral label");

        BioForgeBlockEntity forge = forge(helper);
        forge.redstone().setMode(RedstoneMode.WITH_SIGNAL);
        forge.setLabel(LABEL);
        forge.port()
                .setSettings(forge.port().settings().withMode(ResourceTypes.ITEM, Direction.NORTH, PortFaceMode.OFF));
        CompoundTag forgeTag = forge.saveWithoutMetadata(registries);
        forgeTag.remove("sides");
        forgeTag.remove("redstone");
        forgeTag.remove("label");
        BioForgeBlockEntity oldForge = new BioForgeBlockEntity(forge.getBlockPos(), forge.getBlockState());
        oldForge.loadWithComponents(forgeTag, registries);
        helper.assertValueEqual(oldForge.redstone().mode(), RedstoneMode.IGNORE, "forge redstone");
        helper.assertTrue(oldForge.label().isEmpty(), "forge label");
        helper.assertValueEqual(oldForge.port().settings(), BioForgeBlockEntity.DEFAULT_SIDES, "forge faces");
        helper.succeed();
    }

    private static BioForgeBlockEntity forge(GameTestHelper helper) {
        helper.setBlock(FORGE, BioForgeContent.BIO_FORGE.get());
        BioForgeBlockEntity forge = GameTestHelpers.getBlockEntity(helper, FORGE, BioForgeBlockEntity.class);
        forge.useNumbers(() -> 20, () -> 80);
        return forge;
    }

    /** The one dropped item {@code filter} takes, near {@link #VAT}; fails the test when there is none or more. */
    private static ItemStack takeDrop(GameTestHelper helper, java.util.function.Predicate<ItemStack> filter) {
        List<ItemEntity> found = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(VAT)).inflate(6), entity -> filter.test(entity.getItem()));
        helper.assertValueEqual(found.size(), 1, "dropped items");
        ItemStack stack = found.get(0).getItem().copy();
        found.get(0).discard();
        return stack;
    }

    /** {@code player} places {@code stack} at {@code pos} as a click would. */
    private static void place(GameTestHelper helper, Player player, ItemStack stack, BlockPos pos) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = helper.absolutePos(pos);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false)));
        helper.assertBlockPresent(FarmsContent.VAT_CONTROLLER.get(), pos);
    }
}
