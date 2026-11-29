package dev.silencebound.maxtech.lib.neoforge.gametest;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.filter.SlotFilter;
import dev.silencebound.maxtech.lib.api.menu.FilterValue;
import dev.silencebound.maxtech.lib.api.menu.Layout;
import dev.silencebound.maxtech.lib.api.menu.MenuDefinition;
import dev.silencebound.maxtech.lib.api.menu.MenuTesting;
import dev.silencebound.maxtech.lib.api.menu.Menus;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.api.transfer.PortFilter;
import dev.silencebound.maxtech.lib.menu.ToolkitMenu;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;

/**
 * The menu toolkit's filter editor through the menu's own button ids and drop payload, as a screen and JEI send them:
 * ghost slots set and cleared from the carried item, tag slots stepping through the carried item's tags, the two
 * toggles, recipe viewer drops, the server refusing what the shape or the carried item does not allow, the client
 * values following, and the edited filter saving and loading with the codec.
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class MenuFilterGameTests {
    private static final String[] NAMES = {"menu_filter_slots", "menu_filter_tags", "menu_filter_toggles_save",
            "menu_filter_drop", "menu_filter_components"};
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechLib.MOD_ID,
            dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION);
    private static final int SLOTS = 4;
    private static final int TAGS = 2;

    /** A host that keeps its filter and counts the setter's calls, as a block entity saving itself would. */
    static final class Host {
        SlotFilter<ItemKey> filter = SlotFilter.items(SLOTS, TAGS);
        int saves;

        void set(SlotFilter<ItemKey> edited) {
            filter = edited;
            saves++;
        }
    }

    private static final AtomicReference<FilterValue> FILTER = new AtomicReference<>();
    static final MenuDefinition<Host> DEFINITION = Menus.define(MaxtechLib.MOD_ID, "test_filter", Host.class, m -> {
        FilterValue value = m.filter(SLOTS, TAGS, host -> host.filter, Host::set);
        FILTER.set(value);
        m.layout(Layout.column(Layout.filter(value, SLOTS), Layout.playerInventory()));
    });

    static {
        DEFINITION.register(Registrars.create(MaxtechLib.MOD_ID, Registries.MENU));
        FUNCTIONS.register(NAMES[0], () -> MenuFilterGameTests::slots);
        FUNCTIONS.register(NAMES[1], () -> MenuFilterGameTests::tags);
        FUNCTIONS.register(NAMES[2], () -> MenuFilterGameTests::togglesAndSave);
        FUNCTIONS.register(NAMES[3], () -> MenuFilterGameTests::drop);
        FUNCTIONS.register(NAMES[4], () -> MenuFilterGameTests::components);
    }

    private MenuFilterGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("menu_filter"));
        for (String name : NAMES) {
            ResourceLocation id = MaxtechLib.id(name);
            event.registerTest(id,
                    new FunctionGameTestInstance(
                            ResourceKey.create(
                                    dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries.TEST_FUNCTION, id),
                            new TestData<>(environment, LibGameTests.EMPTY_STRUCTURE, 20, 0, true)));
        }
    }

    /** Runs {@code body} in a filter menu over {@code host} for a mock player, then removes the player. */
    @SuppressWarnings("removal") // the only way to a ServerPlayer with a connection
    private static void inMenu(GameTestHelper helper, Host host,
            BiConsumer<MenuTesting.Session<Host>, ServerPlayer> body) {
        ServerPlayer player = dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers
                .makeMockServerPlayerInLevel(helper);
        try (MenuTesting.Session<Host> session = MenuTesting.open(DEFINITION, player, host)) {
            body.accept(session, player);
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    private static ItemStack namedDiamond() {
        ItemStack stack = new ItemStack(Items.DIAMOND, 5);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Shiny"));
        return stack;
    }

    /** The button id of edit {@code op} of the test filter, sent raw as a tampered client could. */
    private static int raw(int op) {
        return ToolkitMenu.FILTER_BUTTONS + FILTER.get().filterIndex() * FilterValue.BUTTON_STRIDE + op;
    }

    /** A click with an item names it with its components; a right click or an empty hand clears; bad ids do nothing. */
    private static void slots(GameTestHelper helper) {
        FilterValue value = FILTER.get();
        Host host = new Host();
        inMenu(helper, host, (session, player) -> {
            ItemStack diamond = namedDiamond();
            session.menu().setCarried(diamond);
            helper.assertTrue(session.clickFilterSlot(value, 2, false), "left click with an item");
            helper.assertValueEqual(host.filter.key(2), Optional.of(ItemKey.of(Items.DIAMOND)),
                    "slot 2 after the click, components off");
            helper.assertValueEqual(diamond.getCount(), 5, "carried count");
            session.tick();
            helper.assertValueEqual(session.clientValues().filter(value).key(2), Optional.of(ItemKey.of(Items.DIAMOND)),
                    "client's slot 2");
            helper.assertTrue(session.clickFilterSlot(value, 2, true), "right click with an item");
            helper.assertValueEqual(host.filter.key(2), Optional.empty(), "slot 2 after the right click");

            session.menu().setCarried(new ItemStack(Items.APPLE));
            helper.assertTrue(session.clickFilterSlot(value, 0, false), "apple in slot 0");
            session.menu().setCarried(ItemStack.EMPTY);
            int saves = host.saves;
            helper.assertTrue(session.clickFilterSlot(value, 1, false), "empty hand on an empty slot");
            helper.assertValueEqual(host.saves, saves, "saves after a click that changes nothing");
            helper.assertTrue(session.clickFilterSlot(value, 0, false), "empty hand on slot 0");
            helper.assertValueEqual(host.filter.key(0), Optional.empty(), "slot 0 after the empty-hand click");

            // What a tampered client could send: a slot past the shape, a set with an empty hand.
            session.menu().setCarried(new ItemStack(Items.APPLE));
            helper.assertFalse(clickRaw(session, player, MenuDefinition.Filter.SET + SLOTS), "set past the shape");
            session.menu().setCarried(ItemStack.EMPTY);
            helper.assertFalse(clickRaw(session, player, MenuDefinition.Filter.SET), "set with an empty hand");
            helper.assertFalse(clickRaw(session, player, MenuDefinition.Filter.CLEAR + SLOTS), "clear past the shape");
            helper.assertTrue(host.filter.isBlank(), "filter after the refused clicks");
        });
        helper.succeed();
    }

    private static boolean clickRaw(MenuTesting.Session<Host> session, ServerPlayer player, int op) {
        return session.menu().clickMenuButton(player, raw(op));
    }

    /** A tag slot steps through the carried item's tags in id order, back with a right click, and clears. */
    private static void tags(GameTestHelper helper) {
        FilterValue value = FILTER.get();
        Host host = new Host();
        ItemStack log = new ItemStack(Items.OAK_LOG);
        List<ResourceLocation> choices = FilterValue.tagChoices(log);
        helper.assertTrue(choices.size() >= 2, "oak log has at least two tags: " + choices);
        inMenu(helper, host, (session, player) -> {
            session.menu().setCarried(log);
            helper.assertTrue(session.clickFilterTag(value, 1, false), "first click");
            helper.assertValueEqual(host.filter.tag(1), Optional.of(choices.get(0)), "tag after one click");
            session.tick();
            helper.assertTrue(session.clickFilterTag(value, 1, false), "second click");
            helper.assertValueEqual(host.filter.tag(1), Optional.of(choices.get(1)), "tag after two clicks");
            session.tick();
            helper.assertTrue(session.clickFilterTag(value, 1, true), "right click");
            helper.assertValueEqual(host.filter.tag(1), Optional.of(choices.get(0)), "tag after the right click");
            session.tick();
            helper.assertValueEqual(session.clientValues().filter(value).tag(1), Optional.of(choices.get(0)),
                    "client's tag");

            // A tag position past the item's tags, or a tag slot past the shape, is refused.
            helper.assertFalse(clickRaw(session, player, MenuDefinition.Filter.SET_TAG + choices.size()),
                    "tag position past the item's tags");
            helper.assertFalse(
                    clickRaw(session, player, MenuDefinition.Filter.SET_TAG + TAGS * FilterValue.MAX_TAG_CHOICES),
                    "tag slot past the shape");
            helper.assertValueEqual(host.filter.tag(0), Optional.empty(), "tag slot 0 after the refused clicks");

            session.menu().setCarried(ItemStack.EMPTY);
            helper.assertTrue(session.clickFilterTag(value, 1, false), "empty-hand click");
            helper.assertValueEqual(host.filter.tag(1), Optional.empty(), "tag after the empty-hand click");
        });
        helper.succeed();
    }

    /** The toggles set mode and components; the edited filter matches as set and saves and loads whole. */
    private static void togglesAndSave(GameTestHelper helper) {
        FilterValue value = FILTER.get();
        Host host = new Host();
        ItemStack diamond = namedDiamond();
        inMenu(helper, host, (session, player) -> {
            helper.assertTrue(session.pressFilterComponents(value, true), "components on");
            session.menu().setCarried(diamond);
            helper.assertTrue(session.clickFilterSlot(value, 0, false), "diamond in slot 0");
            session.menu().setCarried(new ItemStack(Items.OAK_LOG));
            helper.assertTrue(session.clickFilterTag(value, 0, false), "a log tag in tag slot 0");
            helper.assertTrue(session.pressFilterMode(value, true), "allow");
            session.tick();
            SlotFilter<ItemKey> seen = session.clientValues().filter(value);
            helper.assertValueEqual(seen.mode(), PortFilter.Mode.ALLOW, "client's mode");
            helper.assertTrue(seen.matchComponents(), "client's components flag");
        });
        SlotFilter<ItemKey> filter = host.filter;
        helper.assertTrue(filter.test(ItemKey.of(diamond)), "the named diamond passes");
        helper.assertFalse(filter.test(ItemKey.of(Items.DIAMOND)), "a plain diamond with components on");
        helper.assertTrue(filter.withMatchComponents(false).test(ItemKey.of(Items.DIAMOND)),
                "a plain diamond with components off");
        helper.assertTrue(filter.test(ItemKey.of(Items.OAK_LOG)), "an oak log passes by its tag");
        helper.assertFalse(filter.test(ItemKey.of(Items.APPLE)), "an apple is not listed");

        Codec<SlotFilter<ItemKey>> codec = SlotFilter.codec(ResourceKinds.ITEM, SLOTS, TAGS);
        RegistryOps<Tag> ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Tag saved = codec.encodeStart(ops, filter).getOrThrow();
        helper.assertValueEqual(codec.parse(ops, saved).getOrThrow(), filter, "filter loaded from its save");
        helper.succeed();
    }

    /**
     * Components a client sends are kept only while the filter matches them, and then only up to the size cap: a click
     * or drop with components off stores the plain item, an oversized patch is refused with components on.
     */
    private static void components(GameTestHelper helper) {
        FilterValue value = FILTER.get();
        Host host = new Host();
        ItemStack named = namedDiamond();
        ItemStack huge = new ItemStack(Items.DIAMOND);
        huge.set(DataComponents.CUSTOM_NAME, Component.literal("x".repeat(FilterValue.MAX_COMPONENT_BYTES + 100)));
        inMenu(helper, host, (session, player) -> {
            session.menu().setCarried(huge);
            helper.assertTrue(session.clickFilterSlot(value, 0, false), "oversized click with components off");
            helper.assertTrue(session.dropOnFilter(value, 1, ItemKey.of(named)), "named drop with components off");
            helper.assertValueEqual(host.filter.key(0), Optional.of(ItemKey.of(Items.DIAMOND)),
                    "slot 0, components off");
            helper.assertValueEqual(host.filter.key(1), Optional.of(ItemKey.of(Items.DIAMOND)),
                    "slot 1, components off");

            helper.assertTrue(session.pressFilterComponents(value, true), "components on");
            helper.assertFalse(session.clickFilterSlot(value, 2, false), "oversized click with components on");
            helper.assertFalse(session.dropOnFilter(value, 3, ItemKey.of(huge)), "oversized drop with components on");
            helper.assertValueEqual(host.filter.key(2), Optional.empty(), "slot 2 after the refused click");
            helper.assertValueEqual(host.filter.key(3), Optional.empty(), "slot 3 after the refused drop");
            helper.assertTrue(session.dropOnFilter(value, 3, ItemKey.of(named)), "small drop with components on");
            helper.assertValueEqual(host.filter.key(3), Optional.of(ItemKey.of(named)), "slot 3 keeps its components");
        });
        helper.succeed();
    }

    /** A recipe viewer's drop names the key in the slot; a slot past the shape is refused. */
    private static void drop(GameTestHelper helper) {
        FilterValue value = FILTER.get();
        Host host = new Host();
        inMenu(helper, host, (session, player) -> {
            helper.assertTrue(session.dropOnFilter(value, 3, ItemKey.of(Items.APPLE)), "drop on slot 3");
            helper.assertValueEqual(host.filter.key(3), Optional.of(ItemKey.of(Items.APPLE)), "slot 3 after the drop");
            helper.assertFalse(session.dropOnFilter(value, SLOTS, ItemKey.of(Items.APPLE)), "drop past the shape");
            helper.assertFalse(session.dropOnFilter(value, -1, ItemKey.of(Items.APPLE)), "drop on slot -1");
            session.tick();
            helper.assertValueEqual(session.clientValues().filter(value).key(3), Optional.of(ItemKey.of(Items.APPLE)),
                    "client's slot 3");
        });
        helper.succeed();
    }
}
