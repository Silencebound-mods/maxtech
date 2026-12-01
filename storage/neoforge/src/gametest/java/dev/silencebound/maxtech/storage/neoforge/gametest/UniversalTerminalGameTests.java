package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.carried.CarriedSlot;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.misc.ItemStackTemplate;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.signal.SignalContent;
import dev.silencebound.maxtech.storage.signal.WirelessTerminalItem;
import dev.silencebound.maxtech.storage.signal.WirelessTerminalSource;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.filter.CarriedFilters;
import dev.silencebound.maxtech.storage.terminal.filter.ViewFilterContent;
import dev.silencebound.maxtech.storage.tool.tablet.CraftingTabletContent;
import dev.silencebound.maxtech.storage.tool.tablet.CraftingTabletItem;
import dev.silencebound.maxtech.storage.tool.tablet.CraftingTabletMenu;
import dev.silencebound.maxtech.storage.tool.tablet.TabletAccess;
import dev.silencebound.maxtech.storage.tool.universal.UniversalContent;
import dev.silencebound.maxtech.storage.tool.universal.UniversalMode;
import dev.silencebound.maxtech.storage.tool.universal.UniversalSwitch;
import dev.silencebound.maxtech.storage.tool.universal.UniversalSwitch.Outcome;
import dev.silencebound.maxtech.storage.tool.universal.UniversalTerminalItem;
import dev.silencebound.maxtech.storage.tool.universal.UniversalTerminalRecipe;
import dev.silencebound.maxtech.storage.tool.uplink.PickupOverflow;
import dev.silencebound.maxtech.storage.tool.uplink.PocketUplinkItem;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkContent;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkMagnet;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkMenu;
import dev.silencebound.maxtech.storage.tool.uplink.UplinkSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * The universal wireless terminal: its recipe keeps each component's link, charge and settings and refuses components
 * bound to different networks; it opens the terminal and switches to the grid and the uplink only through a valid
 * request; carried, it does the uplink's overflow and magnet work. Its use from an accessory slot is in
 * {@link CarriedItemGameTests}.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class UniversalTerminalGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final List<String> NAMES = new ArrayList<>();
    private static final BlockPos CORE = new BlockPos(5, 1, 2);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("universal_recipe_keeps_component_data", UniversalTerminalGameTests::recipeKeepsData);
        register("universal_recipe_refuses_other_networks", UniversalTerminalGameTests::recipeRefusesOtherNetworks);
        register("universal_switch_validates_requests", UniversalTerminalGameTests::switchValidates);
        register("universal_overflow_and_magnet", UniversalTerminalGameTests::overflowAndMagnet);
        register("universal_real_open_path", UniversalTerminalGameTests::realOpenPath);
    }

    private UniversalTerminalGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("universal"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 200);
        }
    }

    private static UniversalTerminalRecipe recipe(GameTestHelper helper) {
        RecipeHolder<?> holder = helper.getLevel().getRecipeManager().byKey(MaxtechStorage.id("universal_terminal"))
                .orElse(null);
        Recipe<?> recipe = holder == null ? null : holder.value();
        if (!(recipe instanceof UniversalTerminalRecipe universal)) {
            throw new AssertionError("no universal terminal recipe: " + recipe);
        }
        return universal;
    }

    private static CraftingInput grid(ItemStack... stacks) {
        return CraftingInput.of(3, 1, List.of(stacks));
    }

    private static ItemStack energy(ItemStack stack, int mu) {
        stack.set(ModDataComponents.WIRELESS_ENERGY.get(), mu);
        stack.set(ModDataComponents.ENERGY_IN_MU.get(), true);
        return stack;
    }

    /**
     * Crafted from a bound terminal with view filters, a charged tablet and an uplink with a list and the magnet on, in
     * any order: the result has the link, both charges together, the uplink's settings and the terminal's filters. Two
     * full charges stop at the terminal's capacity.
     */
    private static void recipeKeepsData(GameTestHelper helper) {
        UniversalTerminalRecipe recipe = recipe(helper);
        int capacity = WirelessTerminalItem.capacity();
        CarriedFilters filters = new CarriedFilters(
                List.of(new CarriedFilters.Entry(1, ItemStackTemplate.fromNonEmptyStack(new ItemStack(Items.PAPER)))),
                List.of());
        ItemStack terminal = energy(
                CarriedItemGameTests.bound(helper, new ItemStack(SignalContent.WIRELESS_TERMINAL.get())), capacity / 4);
        terminal.set(ViewFilterContent.CARRIED.get(), filters);
        ItemStack tablet = energy(new ItemStack(CraftingTabletContent.TABLET.get()), capacity / 2);
        ItemStack uplink = CarriedItemGameTests.bound(helper, new ItemStack(UplinkContent.POCKET_UPLINK.get()));
        UplinkSettings settings = UplinkSettings.DEFAULT.withMagnet(true).withSlot(0, Items.DIRT, 9);
        uplink.set(UplinkContent.SETTINGS.get(), settings);

        CraftingInput input = grid(uplink, terminal, tablet);
        helper.assertTrue(recipe.matches(input, helper.getLevel()), "matches");
        ItemStack result = recipe.assemble(input, helper.getLevel().registryAccess());
        helper.assertTrue(UniversalTerminalItem.is(result), "a universal terminal");
        helper.assertValueEqual(result.get(ModDataComponents.WIRELESS_LINK.get()),
                GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(CORE)), "link");
        helper.assertValueEqual(WirelessTerminalItem.energy(result), capacity / 4 + capacity / 2, "charge");
        helper.assertValueEqual(PocketUplinkItem.settings(result), settings, "uplink settings");
        helper.assertValueEqual(result.get(ViewFilterContent.CARRIED.get()), filters, "view filters");

        energy(terminal, capacity);
        energy(tablet, capacity);
        ItemStack full = recipe.assemble(grid(terminal, tablet, uplink), helper.getLevel().registryAccess());
        helper.assertValueEqual(WirelessTerminalItem.energy(full), capacity, "charge capped");
        helper.succeed();
    }

    /** Components bound to two networks do not craft; unbound ones join any link. */
    private static void recipeRefusesOtherNetworks(GameTestHelper helper) {
        UniversalTerminalRecipe recipe = recipe(helper);
        ItemStack terminal = CarriedItemGameTests.bound(helper, new ItemStack(SignalContent.WIRELESS_TERMINAL.get()));
        ItemStack tablet = new ItemStack(CraftingTabletContent.TABLET.get());
        ItemStack uplink = new ItemStack(UplinkContent.POCKET_UPLINK.get());
        helper.assertTrue(recipe.matches(grid(terminal, tablet, uplink), helper.getLevel()), "one bound");
        uplink.set(ModDataComponents.WIRELESS_LINK.get(),
                GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(CORE.east(5))));
        helper.assertFalse(recipe.matches(grid(terminal, tablet, uplink), helper.getLevel()), "two networks");
        helper.assertFalse(recipe.matches(grid(terminal, tablet, new ItemStack(Items.DIRT)), helper.getLevel()),
                "a component missing");
        helper.succeed();
    }

    /**
     * Use opens the terminal; a request for another mode opens it over the same slot; a wrong container id, an unknown
     * mode, the open mode and a plain wireless terminal's menu are refused and change nothing.
     */
    private static void switchValidates(GameTestHelper helper) {
        TestStorage.TestDevice drive = CarriedItemGameTests.network(helper);
        ServerPlayer player = CarriedItemGameTests.researched(helper, "universal_switch");
        int[] nextId = {1};
        UniversalSwitch.Opener opener = (who, slot, mode) -> open(who, slot, mode, nextId[0]++);
        helper.startSequence().thenWaitUntil(() -> CarriedItemGameTests.ready(helper, drive)).thenExecute(() -> {
            Inventory inventory = player.getInventory();
            inventory.selected = 0;
            ItemStack universal = CarriedItemGameTests.charged(
                    CarriedItemGameTests.bound(helper, new ItemStack(UniversalContent.UNIVERSAL_TERMINAL.get())));
            inventory.setItem(0, universal);
            CarriedSlot hand = CarriedSlot.hand(player, InteractionHand.MAIN_HAND);
            opener.open(player, hand, UniversalMode.TERMINAL);
            helper.assertTrue(player.containerMenu instanceof TerminalMenu menu && menu.universal(),
                    "terminal open: " + player.containerMenu);
            int id = player.containerMenu.containerId;
            helper.assertValueEqual(UniversalSwitch.handle(player, id + 1, UniversalMode.CRAFTING.index(), opener),
                    Outcome.NOT_OPEN, "wrong container id");
            helper.assertValueEqual(UniversalSwitch.handle(player, id, 99, opener), Outcome.BAD_MODE, "unknown mode");
            helper.assertValueEqual(UniversalSwitch.handle(player, id, -1, opener), Outcome.BAD_MODE, "negative mode");
            helper.assertValueEqual(UniversalSwitch.handle(player, id, UniversalMode.TERMINAL.index(), opener),
                    Outcome.SAME_MODE, "same mode");
            helper.assertTrue(player.containerMenu.containerId == id, "menu kept");

            helper.assertValueEqual(UniversalSwitch.handle(player, id, UniversalMode.CRAFTING.index(), opener),
                    Outcome.SWITCHED, "to the grid");
            helper.assertTrue(
                    player.containerMenu instanceof CraftingTabletMenu menu && menu.universal() && menu.reaches(),
                    "grid open: " + player.containerMenu);
            helper.assertValueEqual(UniversalSwitch.handle(player, player.containerMenu.containerId,
                    UniversalMode.UPLINK.index(), opener), Outcome.SWITCHED, "to the uplink");
            helper.assertTrue(
                    player.containerMenu instanceof UplinkMenu menu && menu.universal() && menu.stillValid(player),
                    "uplink open: " + player.containerMenu);
            helper.assertTrue(player.containerMenu.clickMenuButton(player, UplinkMenu.BUTTON_MAGNET), "magnet button");
            helper.assertTrue(PocketUplinkItem.settings(universal).magnet(), "magnet set on the universal terminal");
            helper.assertValueEqual(UniversalSwitch.handle(player, player.containerMenu.containerId,
                    UniversalMode.TERMINAL.index(), opener), Outcome.SWITCHED, "back to the terminal");
            helper.assertTrue(player.containerMenu instanceof TerminalMenu, "terminal again");

            ItemStack wireless = CarriedItemGameTests
                    .charged(CarriedItemGameTests.bound(helper, new ItemStack(SignalContent.WIRELESS_TERMINAL.get())));
            inventory.setItem(0, wireless);
            WirelessTerminalSource source = WirelessTerminalItem.source(player, hand);
            helper.assertTrue(source != null && !source.universal(), "wireless terminal source");
            if (source != null) {
                player.containerMenu = TerminalMenu.server(nextId[0]++, inventory, source, update -> {
                });
            }
            helper.assertValueEqual(UniversalSwitch.handle(player, player.containerMenu.containerId,
                    UniversalMode.CRAFTING.index(), opener), Outcome.NOT_UNIVERSAL, "plain wireless terminal");
            helper.assertTrue(player.containerMenu instanceof TerminalMenu, "still the terminal");
            player.containerMenu = player.inventoryMenu;
        }).thenSucceed();
    }

    /**
     * The real open path, with a player on the player list whose mock connection accepts the open-screen payload: use
     * opens nothing without charge or out of range and the terminal otherwise; a switch request through
     * {@link UniversalSwitch#handle(ServerPlayer, int, int)} opens the grid and the uplink, is refused once the player
     * walked out of range and opens nothing without charge; once the terminal moved to another slot or a plain wireless
     * terminal took its place, a request is refused and the menu closes on the next player tick.
     */
    // makeMockServerPlayerInLevel is the way to put a player on the player list; menus are compared by identity
    @SuppressWarnings({"removal", "ReferenceEquality"})
    private static void realOpenPath(GameTestHelper helper) {
        TestStorage.TestDevice drive = CarriedItemGameTests.network(helper);
        ServerPlayer player = CarriedItemGameTests.researched(helper,
                GameTestHelpers.makeMockServerPlayerInLevel(helper));
        ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection())
                .add(ResourceLocation.fromNamespaceAndPath("neoforge", "advanced_open_screen"));
        Vec3 home = player.position();
        helper.startSequence().thenWaitUntil(() -> CarriedItemGameTests.ready(helper, drive)).thenExecute(() -> {
            Inventory inventory = player.getInventory();
            inventory.selected = 0;
            ItemStack universal = CarriedItemGameTests.bound(helper,
                    new ItemStack(UniversalContent.UNIVERSAL_TERMINAL.get()));
            inventory.setItem(0, universal);
            use(helper, player);
            helper.assertTrue(player.containerMenu == player.inventoryMenu, "no charge: " + player.containerMenu);
            CarriedItemGameTests.charged(universal);
            player.setPos(home.add(80, 0, 0));
            use(helper, player);
            helper.assertTrue(player.containerMenu == player.inventoryMenu, "out of range: " + player.containerMenu);
            player.setPos(home);
            use(helper, player);
            helper.assertTrue(player.containerMenu instanceof TerminalMenu menu && menu.universal(),
                    "terminal open: " + player.containerMenu);

            helper.assertValueEqual(
                    UniversalSwitch.handle(player, player.containerMenu.containerId, UniversalMode.CRAFTING.index()),
                    Outcome.SWITCHED, "to the grid");
            helper.assertTrue(player.containerMenu instanceof CraftingTabletMenu menu && menu.universal(),
                    "grid open: " + player.containerMenu);
            helper.assertValueEqual(
                    UniversalSwitch.handle(player, player.containerMenu.containerId, UniversalMode.UPLINK.index()),
                    Outcome.SWITCHED, "to the uplink");
            helper.assertTrue(player.containerMenu instanceof UplinkMenu menu && menu.universal(),
                    "uplink open: " + player.containerMenu);
            helper.assertValueEqual(
                    UniversalSwitch.handle(player, player.containerMenu.containerId, UniversalMode.TERMINAL.index()),
                    Outcome.SWITCHED, "back to the terminal");
            helper.assertTrue(player.containerMenu instanceof TerminalMenu, "terminal again: " + player.containerMenu);

            int terminalId = player.containerMenu.containerId;
            player.setPos(home.add(80, 0, 0));
            helper.assertValueEqual(UniversalSwitch.handle(player, terminalId, UniversalMode.CRAFTING.index()),
                    Outcome.NOT_OPEN, "out of range");
            player.setPos(home);
            universal.set(ModDataComponents.WIRELESS_ENERGY.get(), 0);
            helper.assertValueEqual(UniversalSwitch.handle(player, terminalId, UniversalMode.CRAFTING.index()),
                    Outcome.SWITCHED, "asked without charge");
            helper.assertTrue(player.containerMenu.containerId == terminalId, "the grid does not open without charge");
            CarriedItemGameTests.charged(universal);

            inventory.setItem(0, ItemStack.EMPTY);
            inventory.setItem(5, universal);
            helper.assertValueEqual(UniversalSwitch.handle(player, terminalId, UniversalMode.CRAFTING.index()),
                    Outcome.NOT_OPEN, "moved to another slot");
            inventory.setItem(0, CarriedItemGameTests
                    .charged(CarriedItemGameTests.bound(helper, new ItemStack(SignalContent.WIRELESS_TERMINAL.get()))));
            helper.assertValueEqual(UniversalSwitch.handle(player, terminalId, UniversalMode.CRAFTING.index()),
                    Outcome.NOT_OPEN, "a plain terminal in its slot");
            player.tick();
            helper.assertTrue(player.containerMenu == player.inventoryMenu,
                    "the menu closes once the terminal left: " + player.containerMenu);
        }).thenExecute(() -> helper.getLevel().getServer().getPlayerList().remove(player)).thenSucceed();
    }

    private static void use(GameTestHelper helper, ServerPlayer player) {
        player.getMainHandItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
    }

    /** Builds the server menu {@code mode} opens for {@code slot}, as the game would, and makes it the open one. */
    private static void open(ServerPlayer player, CarriedSlot slot, UniversalMode mode, int id) {
        Inventory inventory = player.getInventory();
        AbstractContainerMenu menu = switch (mode) {
            case TERMINAL -> {
                WirelessTerminalSource source = WirelessTerminalItem.source(player, slot);
                yield source == null ? null : TerminalMenu.server(id, inventory, source, update -> {
                });
            }
            case CRAFTING -> {
                TabletAccess access = CraftingTabletItem.access(player, slot);
                yield access == null ? null : CraftingTabletMenu.server(id, inventory, access);
            }
            case UPLINK -> UplinkMenu.server(id, inventory, slot);
        };
        if (menu == null) {
            throw new AssertionError(mode + " does not open");
        }
        player.containerMenu = menu;
    }

    /**
     * Carried in the inventory, the universal terminal stores a pickup the full inventory has no room for, the magnet
     * key flips its magnet, and with the magnet on it stores a pickup although the inventory has room.
     */
    private static void overflowAndMagnet(GameTestHelper helper) {
        TestStorage.TestDevice drive = CarriedItemGameTests.network(helper);
        ServerPlayer player = CarriedItemGameTests.researched(helper, "universal_overflow");
        helper.startSequence().thenWaitUntil(() -> CarriedItemGameTests.ready(helper, drive)).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, CORE);
            Inventory inventory = player.getInventory();
            ItemStack universal = CarriedItemGameTests.bound(helper,
                    new ItemStack(UniversalContent.UNIVERSAL_TERMINAL.get()));
            inventory.setItem(20, universal);
            helper.assertValueEqual(PickupOverflow.magnet(player, item(helper, player, 4)), 0, "magnet off");
            helper.assertValueEqual(UplinkMagnet.toggle(player).orElseThrow(), true, "magnet key");
            helper.assertTrue(PocketUplinkItem.settings(universal).magnet(), "magnet on the universal terminal");
            helper.assertValueEqual(PickupOverflow.magnet(player, item(helper, player, 4)), 4, "magnet stored");

            UplinkMagnet.toggle(player);
            for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
                if (inventory.getItem(slot).isEmpty()) {
                    inventory.setItem(slot, new ItemStack(Items.STONE, 64));
                }
            }
            helper.assertValueEqual(PickupOverflow.overflow(player, item(helper, player, 10)), 10, "overflow stored");
            helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.DIRT))), 14L,
                    "dirt stored");
        }).thenSucceed();
    }

    private static ItemEntity item(GameTestHelper helper, ServerPlayer player, int count) {
        ItemEntity entity = new ItemEntity(helper.getLevel(), player.getX(), player.getY(), player.getZ(),
                new ItemStack(Items.DIRT, count));
        entity.setNoPickUpDelay();
        helper.getLevel().addFreshEntity(entity);
        return entity;
    }
}
