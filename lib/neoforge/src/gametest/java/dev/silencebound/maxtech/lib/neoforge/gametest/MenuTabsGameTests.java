package dev.silencebound.maxtech.lib.neoforge.gametest;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.machine.MachineLabel;
import dev.silencebound.maxtech.lib.api.machine.RedstoneControl;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.lib.api.menu.CycleAction;
import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.menu.MenuDefinition;
import dev.silencebound.maxtech.lib.api.menu.MenuTab;
import dev.silencebound.maxtech.lib.api.menu.MenuTesting;
import dev.silencebound.maxtech.lib.api.menu.Menus;
import dev.silencebound.maxtech.lib.api.menu.OnOff;
import dev.silencebound.maxtech.lib.api.menu.TabIcon;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.guide.GuidePages;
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
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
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
 * the host; the label tab's label is cleaned, synced and kept on the block's item; the upgrades tab's slots sit in its
 * flyout and take shift-clicked cards.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class MenuTabsGameTests {
    private static final String[] NAMES = {"menu_tabs_order", "menu_tabs_redstone_saved", "menu_tabs_label_kept",
            "menu_tabs_upgrade_slots"};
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
     * The redstone tab offers Always, High and Low: a click for High reaches the host and its save, one for Pulse is
     * refused before the setter sees it, and the mirror shows what the host holds.
     */
    private static void redstoneSaved(GameTestHelper helper) {
        withOpenMenu(helper, (h, player, machine, session) -> {
            CycleAction<RedstoneMode> action = ToolkitDemo.tabs().redstone();
            h.assertValueEqual(action.choices(), List.of(RedstoneMode.ALWAYS, RedstoneMode.HIGH, RedstoneMode.LOW),
                    "choices");
            h.assertValueEqual(action.next(RedstoneMode.LOW), RedstoneMode.ALWAYS, "after the last choice");
            h.assertTrue(session.pressCycleButton(action, RedstoneMode.HIGH), "click for high");
            h.assertFalse(session.pressCycleButton(action, RedstoneMode.PULSE), "click for pulse");
            h.assertFalse(session.pressCycleButton(action, RedstoneMode.NEVER), "click for never");
            h.assertValueEqual(machine.redstone.mode(), RedstoneMode.HIGH, "host mode");
            session.tick();
            h.assertValueEqual(session.clientValues().get(action.value()), RedstoneMode.HIGH, "mirror");
            HolderLookup.Provider registries = h.getLevel().registryAccess();
            CompoundTag saved = machine.saveWithoutMetadata(registries);
            MachineEntity loaded = new MachineEntity(machine.getBlockPos(), machine.getBlockState());
            loaded.loadWithComponents(saved, registries);
            h.assertValueEqual(loaded.redstone.mode(), RedstoneMode.HIGH, "mode after a save and load");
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
