package dev.silencebound.maxtech.lib.neoforge.gametest;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.machine.MachineLabel;
import dev.silencebound.maxtech.lib.api.machine.PulseOverflow;
import dev.silencebound.maxtech.lib.api.machine.RedstoneControl;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.lib.api.menu.CycleAction;
import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.menu.MenuDefinition;
import dev.silencebound.maxtech.lib.api.menu.MenuSlots;
import dev.silencebound.maxtech.lib.api.menu.MenuTab;
import dev.silencebound.maxtech.lib.api.menu.MenuTesting;
import dev.silencebound.maxtech.lib.api.menu.Menus;
import dev.silencebound.maxtech.lib.api.menu.OnOff;
import dev.silencebound.maxtech.lib.api.menu.TabIcon;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.guide.GuidePages;
import com.mojang.authlib.GameProfile;
import dev.silencebound.maxtech.lib.menu.DefinedMenu;
import dev.silencebound.maxtech.lib.menu.LabelPayload;
import dev.silencebound.maxtech.lib.menu.ToolkitMenu;
import dev.silencebound.maxtech.lib.menu.ToolkitUpgradeSlot;
import dev.silencebound.maxtech.lib.neoforge.gametest.ToolkitDemo.MachineEntity;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * A menu definition's side tabs: declared tabs come back in column order and only the present ones show (a guide tab
 * without its page and a tab of headers alone do not); the ready-made redstone tab's choice is validated and saved by
 * the host, and a disabled row's click is refused; toggles take the value asked for; the label tab's label is cleaned,
 * synced and kept on the block's item, and refused from spectators and invalid menus; the upgrades tab's slots sit in
 * its flyout and take and give back shift-clicked cards.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class MenuTabsGameTests {
    private static final String[] NAMES = {"menu_tabs_order", "menu_tabs_redstone_saved", "menu_tabs_label_kept",
            "menu_tabs_upgrade_slots", "menu_tabs_disabled_rows", "menu_tabs_toggle", "menu_tabs_label_refused",
            "menu_tabs_upgrade_slots_out"};
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechLib.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final BlockPos POS = BlockPos.ZERO;
    private static final ResourceLocation GUIDE = MaxtechLib.id("guide");
    private static final ResourceLocation PAGE = MaxtechLib.id("machine.md");

    static {
        FUNCTIONS.register(NAMES[0], () -> MenuTabsGameTests::order);
        FUNCTIONS.register(NAMES[1], () -> MenuTabsGameTests::redstoneSaved);
        FUNCTIONS.register(NAMES[2], () -> MenuTabsGameTests::labelKept);
        FUNCTIONS.register(NAMES[3], () -> MenuTabsGameTests::upgradeSlots);
        FUNCTIONS.register(NAMES[4], () -> MenuTabsGameTests::disabledRows);
        FUNCTIONS.register(NAMES[5], () -> MenuTabsGameTests::toggle);
        FUNCTIONS.register(NAMES[6], () -> MenuTabsGameTests::labelRefused);
        FUNCTIONS.register(NAMES[7], () -> MenuTabsGameTests::upgradeSlotsOut);
    }

    private MenuTabsGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("menu_tabs"));
        for (String name : NAMES) {
            ResourceLocation id = MaxtechLib.id(name);
            event.registerTest(id,
                    new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                            new TestData<>(environment, LibGameTests.EMPTY_STRUCTURE, 20, 0, true)));
        }
    }

    /** A host for the order test; never opened. */
    private static final class Host {
        final RedstoneControl redstone = new RedstoneControl(() -> {
        }, () -> {
        });
        boolean on;
    }

    /**
     * Tabs declared out of order come back by order, ties in declaration order; a guide tab shows only while its page
     * exists and a tab of headers alone never shows. The demo's guide tab is hidden on a server, which has no guides.
     */
    private static void order(GameTestHelper helper) {
        MenuDefinition<Host> definition = Menus.define(MaxtechLib.MOD_ID, "test_tabs_order", Host.class, m -> {
            CycleAction<OnOff> on = m.toggle(host -> host.on, (host, value) -> host.on = value);
            m.labelTab(6, host -> MachineLabel.NONE, (host, label) -> {
            });
            m.guideTab(1, GUIDE, PAGE);
            m.tab(3, TabIcon.glyph("#"), "headers", rows -> rows.header("only.a.header"));
            m.tab(0, TabIcon.glyph("#"), "rows", rows -> rows.header("machine").row("on", on));
            m.redstoneTab(1, host -> host.redstone);
            m.layout(Layout.column(Layout.playerInventory()));
        });
        helper.assertTrue(definition.problems().isEmpty(), "problems: " + definition.problems());
        List<String> declared = new ArrayList<>();
        for (MenuTab tab : definition.tabs()) {
            declared.add(tab.titleKey());
        }
        helper.assertValueEqual(declared, List.of("rows", "gui.maxtech_lib.tab.guide", "gui.maxtech_lib.tab.redstone",
                "headers", "gui.maxtech_lib.tab.label"), "tabs in column order");
        helper.assertValueEqual(present(definition, false),
                List.of("rows", "gui.maxtech_lib.tab.redstone", "gui.maxtech_lib.tab.label"), "tabs without the page");
        helper.assertValueEqual(present(definition, true), List.of("rows", "gui.maxtech_lib.tab.guide",
                "gui.maxtech_lib.tab.redstone", "gui.maxtech_lib.tab.label"), "tabs with the page");
        CycleAction<?> plain = rowAction(definition, "gui.maxtech_lib.tab.redstone.mode");
        helper.assertValueEqual(plain.choices(),
                List.of(RedstoneMode.IGNORE, RedstoneMode.WITH_SIGNAL, RedstoneMode.WITHOUT_SIGNAL),
                "a redstone tab without pulse");
        for (MenuTab tab : definition.tabs()) {
            if (tab.content() instanceof MenuTab.Rows rows && tab.titleKey().equals("gui.maxtech_lib.tab.redstone")) {
                helper.assertValueEqual(rows.rows().size(), 1, "rows of a redstone tab without pulse");
            }
        }
        for (MenuTab tab : ToolkitDemo.DEFINITION.tabs()) {
            if (tab.content() instanceof MenuTab.Guide) {
                helper.assertFalse(tab.present(GuidePages::exists), "the demo's guide tab on a server");
            }
        }
        helper.succeed();
    }

    private static List<String> present(MenuDefinition<?> definition, boolean pageExists) {
        List<String> out = new ArrayList<>();
        for (MenuTab tab : definition.tabs()) {
            if (tab.present((guide, page) -> pageExists && guide.equals(GUIDE) && page.equals(PAGE))) {
                out.add(tab.titleKey());
            }
        }
        return out;
    }

    /** The action of the row with {@code labelKey} in {@code definition}'s tabs. */
    private static CycleAction<?> rowAction(MenuDefinition<?> definition, String labelKey) {
        for (MenuTab tab : definition.tabs()) {
            if (tab.content() instanceof MenuTab.Rows rows) {
                for (MenuTab.Row row : rows.rows()) {
                    if (row instanceof MenuTab.Setting setting && setting.labelKey().equals(labelKey)) {
                        return setting.action();
                    }
                }
            }
        }
        throw new GameTestAssertException("No row " + labelKey);
    }

    @SuppressWarnings("unchecked") // the ready-made redstone tab's overflow row is over PulseOverflow
    private static CycleAction<PulseOverflow> overflowAction() {
        return (CycleAction<PulseOverflow>) rowAction(ToolkitDemo.DEFINITION, "gui.maxtech_lib.tab.redstone.overflow");
    }

    @SuppressWarnings("unchecked") // the demo's hologram mode row is over HologramMode
    private static CycleAction<ToolkitDemo.HologramMode> hologramModeAction() {
        return (CycleAction<ToolkitDemo.HologramMode>) rowAction(ToolkitDemo.DEFINITION,
                "maxtech_lib_demo.hologram.mode");
    }

    private interface Body {
        void run(GameTestHelper helper, ServerPlayer player, MachineEntity machine,
                MenuTesting.Session<MachineEntity> session);
    }

    @SuppressWarnings("removal") // the only way to a ServerPlayer with a connection
    private static void withOpenMenu(GameTestHelper helper, Body body) {
        helper.setBlock(POS, ToolkitDemo.BLOCK.get().defaultBlockState());
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        // In reach, so the menu stays valid for edits that check it (the label's).
        Vec3 above = Vec3.atBottomCenterOf(helper.absolutePos(POS).above());
        player.moveTo(above.x, above.y, above.z);
        try (MenuTesting.Session<MachineEntity> session = MenuTesting.open(ToolkitDemo.DEFINITION, player,
                machine(helper))) {
            body.run(helper, player, machine(helper), session);
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static MachineEntity machine(GameTestHelper helper) {
        if (!(helper.getLevel().getBlockEntity(helper.absolutePos(POS)) instanceof MachineEntity machine)) {
            throw new GameTestAssertException("No machine block entity");
        }
        return machine;
    }

    /**
     * The demo's redstone tab offers all four modes: a click for With signal reaches the host and its save, ordinals
     * outside the enum are refused before the setter sees them, and the mirror shows what the host holds.
     */
    private static void redstoneSaved(GameTestHelper helper) {
        withOpenMenu(helper, (h, player, machine, session) -> {
            CycleAction<RedstoneMode> action = ToolkitDemo.tabs().redstone();
            h.assertValueEqual(action.choices(), List.of(RedstoneMode.IGNORE, RedstoneMode.WITH_SIGNAL,
                    RedstoneMode.WITHOUT_SIGNAL, RedstoneMode.PULSE), "choices");
            h.assertValueEqual(action.next(RedstoneMode.PULSE), RedstoneMode.IGNORE, "after the last choice");
            h.assertTrue(session.pressCycleButton(action, RedstoneMode.WITH_SIGNAL), "click for with signal");
            MenuDefinition.Cycle<MachineEntity, ?> cycle = ToolkitDemo.DEFINITION.cycles().get(action.index());
            h.assertFalse(cycle.apply(machine, -1), "a negative ordinal");
            h.assertFalse(cycle.apply(machine, RedstoneMode.values().length), "an ordinal past the last mode");
            h.assertFalse(cycle.apply(machine, CycleAction.MAX_CHOICES), "an ordinal past every choice");
            DefinedMenu<?> menu = (DefinedMenu<?>) session.menu();
            int pastEnd = ToolkitMenu.ACTION_BUTTONS + action.index() * CycleAction.MAX_CHOICES
                    + RedstoneMode.values().length;
            h.assertFalse(menu.clickMenuButton(player, pastEnd), "a button past the last mode");
            h.assertValueEqual(machine.redstone.mode(), RedstoneMode.WITH_SIGNAL, "host mode");
            session.tick();
            h.assertValueEqual(session.clientValues().get(action.value()), RedstoneMode.WITH_SIGNAL, "mirror");
            HolderLookup.Provider registries = h.getLevel().registryAccess();
            CompoundTag saved = machine.saveWithoutMetadata(registries);
            MachineEntity loaded = new MachineEntity(machine.getBlockPos(), machine.getBlockState());
            loaded.loadWithComponents(saved, registries);
            h.assertValueEqual(loaded.redstone.mode(), RedstoneMode.WITH_SIGNAL, "mode after a save and load");
        });
    }

    /**
     * A disabled row's click is refused on the server: the overflow row only in pulse mode, the hologram mode only with
     * the hologram shown; once enabled, the same click reaches the host.
     */
    private static void disabledRows(GameTestHelper helper) {
        withOpenMenu(helper, (h, player, machine, session) -> {
            CycleAction<PulseOverflow> overflow = overflowAction();
            h.assertFalse(session.pressCycleButton(overflow, PulseOverflow.QUEUE), "queue outside pulse mode");
            h.assertValueEqual(machine.redstone.overflow(), PulseOverflow.DROP, "overflow outside pulse mode");
            h.assertTrue(session.pressCycleButton(ToolkitDemo.tabs().redstone(), RedstoneMode.PULSE), "pulse");
            h.assertTrue(session.pressCycleButton(overflow, PulseOverflow.QUEUE), "queue in pulse mode");
            h.assertValueEqual(machine.redstone.overflow(), PulseOverflow.QUEUE, "overflow in pulse mode");

            CycleAction<ToolkitDemo.HologramMode> mode = hologramModeAction();
            machine.hologram = false;
            ToolkitDemo.HologramMode before = machine.hologramMode;
            ToolkitDemo.HologramMode other = mode.next(before);
            h.assertFalse(session.pressCycleButton(mode, other), "hologram mode while hidden");
            h.assertValueEqual(machine.hologramMode, before, "hologram mode after a refused click");
            machine.hologram = true;
            h.assertTrue(session.pressCycleButton(mode, other), "hologram mode while shown");
            h.assertValueEqual(machine.hologramMode, other, "hologram mode after a click");
        });
    }

    /** A toggle row's click asks for On or Off and the host takes exactly that, also when clicked twice. */
    private static void toggle(GameTestHelper helper) {
        withOpenMenu(helper, (h, player, machine, session) -> {
            CycleAction<OnOff> sounds = ToolkitDemo.tabs().sounds();
            boolean start = machine.sounds;
            OnOff flipped = OnOff.of(!start);
            h.assertTrue(session.pressCycleButton(sounds, flipped), "toggle");
            h.assertValueEqual(machine.sounds, !start, "after a toggle");
            h.assertTrue(session.pressCycleButton(sounds, flipped), "the same toggle again");
            h.assertValueEqual(machine.sounds, !start, "a repeated click keeps the value");
            session.tick();
            h.assertValueEqual(session.clientValues().get(sounds.value()), flipped, "mirror");
            h.assertTrue(session.pressCycleButton(sounds, OnOff.of(start)), "toggle back");
            h.assertValueEqual(machine.sounds, start, "after toggling back");
        });
    }

    /** A label edit from a spectator, or after the menu stopped being valid (out of reach), changes nothing. */
    private static void labelRefused(GameTestHelper helper) {
        withOpenMenu(helper, (h, player, machine, session) -> {
            var value = ToolkitDemo.tabs().label();
            // The mock player is never a spectator, so the edit comes from a second player in the same menu.
            ServerPlayer spectator = new ServerPlayer(h.getLevel().getServer(), h.getLevel(),
                    new GameProfile(UUID.randomUUID(), "test-spectator"), ClientInformation.createDefault()) {
                @Override
                public boolean isSpectator() {
                    return true;
                }
            };
            spectator.setPos(player.getX(), player.getY(), player.getZ());
            spectator.containerMenu = session.menu();
            h.assertTrue(session.menu().stillValid(spectator), "the spectator is in reach");
            h.assertFalse(LabelPayload
                    .receive(new LabelPayload(session.menu().containerId, new MachineLabel("Spy", null)), spectator),
                    "a spectator's edit");
            h.assertValueEqual(machine.label, MachineLabel.NONE, "label after a spectator's edit");
            Vec3 far = Vec3.atBottomCenterOf(h.absolutePos(POS)).add(0, 64, 0);
            player.moveTo(far.x, far.y, far.z);
            h.assertFalse(session.menu().stillValid(player), "menu valid out of reach");
            h.assertFalse(session.editLabel(value, new MachineLabel("Far", null)), "an edit out of reach");
            h.assertValueEqual(machine.label, MachineLabel.NONE, "label after an edit out of reach");
        });
    }

    /**
     * Shift-clicking a card out of an upgrade slot moves it to the player's inventory; with a full inventory it stays.
     * No card is lost or made either way.
     */
    private static void upgradeSlotsOut(GameTestHelper helper) {
        withOpenMenu(helper, (h, player, machine, session) -> {
            MenuSlots cards = ToolkitDemo.tabs().cards();
            machine.cards.set(0, new ItemStack(Items.REDSTONE));
            session.shiftClick(cards, 0);
            h.assertTrue(machine.cards.stack(0).isEmpty(), "card slot after a shift-click out");
            h.assertValueEqual(player.getInventory().countItem(Items.REDSTONE), 1, "card in the inventory");
            player.getInventory().clearContent();
            for (int i = 0; i < 36; i++) {
                player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
            }
            machine.cards.set(1, new ItemStack(Items.REDSTONE));
            session.shiftClick(cards, 1);
            h.assertValueEqual(machine.cards.stack(1).getCount(), 1, "card stays with a full inventory");
            h.assertValueEqual(player.getInventory().countItem(Items.REDSTONE), 0, "no card in a full inventory");
            h.assertValueEqual(player.getInventory().countItem(Items.STONE), 36 * 64, "inventory unchanged");
        });
    }

    /**
     * An edit from the label flyout is cleaned and kept; the same label again changes nothing; the mirror shows it; and
     * it survives breaking the block and placing its item again (the item's components carry it).
     */
    private static void labelKept(GameTestHelper helper) {
        withOpenMenu(helper, (h, player, machine, session) -> {
            var value = ToolkitDemo.tabs().label();
            h.assertTrue(session.editLabel(value, new MachineLabel("  Smelter§ 2\n ", DyeColor.RED)), "edit");
            MachineLabel expected = new MachineLabel("Smelter 2", DyeColor.RED);
            h.assertValueEqual(machine.label, expected, "host label");
            h.assertFalse(session.editLabel(value, expected), "the same label again");
            session.tick();
            h.assertValueEqual(session.clientValues().label(value), expected, "mirror");
            ItemStack drop = new ItemStack(Items.PAPER);
            drop.applyComponents(machine.collectComponents());
            h.setBlock(POS, Blocks.AIR);
            h.setBlock(POS, ToolkitDemo.BLOCK.get().defaultBlockState());
            MachineEntity placed = machine(h);
            h.assertValueEqual(placed.label, MachineLabel.NONE, "a new block's label");
            placed.applyComponentsFromItemStack(drop);
            h.assertValueEqual(placed.label, expected, "label after break and place");
        });
    }

    /**
     * The upgrades tab's slots are flyout slots, hidden on the server, and a shift-click puts a card into them; the
     * group is not placed in the layout.
     */
    private static void upgradeSlots(GameTestHelper helper) {
        withOpenMenu(helper, (h, player, machine, session) -> {
            int cards = 0;
            for (Slot slot : session.menu().slots) {
                if (slot instanceof ToolkitUpgradeSlot) {
                    cards++;
                    h.assertFalse(slot.isActive(), "a card slot on the server");
                }
            }
            h.assertValueEqual(cards, ToolkitDemo.CARD_SLOTS, "card slots");
            player.getInventory().setItem(0, new ItemStack(Items.REDSTONE, 3));
            session.shiftClickPlayerSlot(27);
            h.assertValueEqual(machine.cards.stack(0).getCount(), 1, "card in the first slot");
            h.assertValueEqual(machine.cards.stack(1).getCount(), 1, "card in the second slot");
        });
    }
}
