package dev.silencebound.maxtech.lib.neoforge.gametest;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.inventory.ItemSlots;
import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.menu.MenuDefinition;
import dev.silencebound.maxtech.lib.api.menu.MenuItems;
import dev.silencebound.maxtech.lib.api.menu.MenuSlotNote;
import dev.silencebound.maxtech.lib.api.menu.MenuSlots;
import dev.silencebound.maxtech.lib.api.menu.MenuTesting;
import dev.silencebound.maxtech.lib.api.menu.Menus;
import dev.silencebound.maxtech.lib.api.menu.SlotNotes;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.menu.DefinedMenu;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Slot notes of a menu definition: the server's note for each slot reaches the client menu with the other values and
 * clears again, and a dimmed slot still gives its item.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class MenuSlotNotesGameTests {
    private static final String[] NAMES = {"menu_slot_notes_sync", "menu_slot_notes_take_item"};
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechLib.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);

    /** 0: a specimen slot without notes. 1-3: upgrade slots with notes. */
    private static final ItemSlots.Builder SLOTS = ItemSlots.builder(4);
    private static final AtomicReference<SlotNotes<Lock>> NOTES = new AtomicReference<>();
    private static final MenuDefinition<Host> DEFINITION = Menus.define(MaxtechLib.MOD_ID, "test_slot_notes",
            Host.class, m -> {
                MenuItems<Host> items = m.items(host -> host.slots, SLOTS);
                MenuSlots specimen = m.slots(items, 0, 1);
                MenuSlots upgrades = m.slots(items, 1, 4);
                NOTES.set(m.slotNotes(upgrades, Lock.class, (host, slot) -> host.locked[slot]));
                m.layout(Layout.column(Layout.row(Layout.slots(specimen, 1, 1), Layout.slots(upgrades, 3, 1)),
                        Layout.playerInventory()));
            });

    static {
        DEFINITION.register(Registrars.create(MaxtechLib.MOD_ID, Registries.MENU));
        FUNCTIONS.register(NAMES[0], () -> MenuSlotNotesGameTests::sync);
        FUNCTIONS.register(NAMES[1], () -> MenuSlotNotesGameTests::takeItem);
    }

    private MenuSlotNotesGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("menu_slot_notes"));
        for (String name : NAMES) {
            ResourceLocation id = MaxtechLib.id(name);
            event.registerTest(id,
                    new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                            new TestData<>(environment, LibGameTests.EMPTY_STRUCTURE, 20, 0, true)));
        }
    }

    private enum Lock implements MenuSlotNote {
        OPEN(""), NEEDS_OUTPUT("maxtech_lib.test.needs_research");

        private final String key;

        Lock(String key) {
            this.key = key;
        }

        @Override
        public String translationKey() {
            return key;
        }

        @Override
        public List<String> argumentKeys() {
            return this == OPEN ? List.of() : List.of("maxtech_lib.test.output_2");
        }
    }

    /** What a vat would hold; the gate per slot is a plain array here. */
    private static final class Host {
        final ItemSlots slots = SLOTS.build(slot -> {
        });
        final Lock[] locked = {Lock.OPEN, Lock.OPEN, Lock.OPEN, Lock.OPEN};
    }

    /**
     * A slot the host locks shows as dimmed in the client's copy after one tick, the others stay plain, and unlocking
     * clears it again.
     */
    private static void sync(GameTestHelper helper) {
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        Host host = new Host();
        SlotNotes<Lock> notes = NOTES.get();
        try (MenuTesting.Session<Host> session = MenuTesting.open(DEFINITION, player, host)) {
            session.tick();
            for (int slot = 1; slot < 4; slot++) {
                helper.assertValueEqual(notes.get(session.clientValues(), slot), Lock.OPEN, "slot " + slot + " open");
            }
            host.locked[2] = Lock.NEEDS_OUTPUT;
            session.tick();
            helper.assertValueEqual(notes.get(session.clientValues(), 2), Lock.NEEDS_OUTPUT, "slot 2 on the client");
            helper.assertValueEqual(notes.get(session.clientValues(), 1), Lock.OPEN, "slot 1 on the client");
            helper.assertValueEqual(notes.get(session.clientValues(), 3), Lock.OPEN, "slot 3 on the client");
            DefinedMenu<?> menu = (DefinedMenu<?>) session.menu();
            helper.assertValueEqual(menu.dimmed(menu.getSlot(2)), (MenuSlotNote) Lock.NEEDS_OUTPUT, "menu slot 2");
            helper.assertTrue(menu.dimmed(menu.getSlot(1)) == null, "menu slot 1 dimmed");
            helper.assertTrue(menu.dimmed(menu.getSlot(0)) == null, "slot without notes dimmed");
            helper.assertTrue(menu.dimmed(menu.getSlot(5)) == null, "player slot dimmed");
            host.locked[2] = Lock.OPEN;
            session.tick();
            helper.assertValueEqual(notes.get(session.clientValues(), 2), Lock.OPEN, "slot 2 cleared on the client");
            helper.assertTrue(menu.dimmed(menu.getSlot(2)) == null, "menu slot 2 still dimmed");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** Dimming is display only: a player takes a dimmed slot's item as from any other slot. */
    private static void takeItem(GameTestHelper helper) {
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        Host host = new Host();
        host.slots.set(1, new ItemStack(Items.REDSTONE, 3));
        host.locked[1] = Lock.NEEDS_OUTPUT;
        try (MenuTesting.Session<Host> session = MenuTesting.open(DEFINITION, player, host)) {
            session.tick();
            DefinedMenu<?> menu = (DefinedMenu<?>) session.menu();
            helper.assertTrue(menu.dimmed(menu.getSlot(1)) != null, "slot 1 not dimmed");
            menu.clicked(1, 0, ClickType.PICKUP, player);
            helper.assertTrue(ItemStack.matches(menu.getCarried(), new ItemStack(Items.REDSTONE, 3)),
                    "carried " + menu.getCarried());
            helper.assertTrue(host.slots.stack(1).isEmpty(), "slot 1 kept " + host.slots.stack(1));
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }
}
