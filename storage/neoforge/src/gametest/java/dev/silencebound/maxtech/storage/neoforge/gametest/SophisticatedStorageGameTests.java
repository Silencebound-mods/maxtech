package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.BusStatus;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * A storage bus on Sophisticated Storage's chests, with the mods loaded; registered only then, so these run only with
 * {@code -PwithSophisticated=true} (with Storage's whole suite, never in CI). Sophisticated's code is all rights
 * reserved, so the tests never compile against it: blocks and items are looked up by id, the chests are read through
 * their item capability, and the upgrade slots are filled through reflection on two public methods. Counts are checked
 * on both sides, with a chest of many slots, a stack upgrade, filter and void upgrades, and a backpack block, which
 * must stay out of the network.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class SophisticatedStorageGameTests {
    private static final String MOD = "sophisticatedstorage";
    private static final List<String> NAMES = new ArrayList<>();
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));

    static {
        if (ModList.get().isLoaded(MOD)) {
            TestStorage.init();
            StorageTestEnvironment.init();
            register("sophisticated_bus_counts_and_moves", SophisticatedStorageGameTests::countsAndMoves);
            register("sophisticated_bus_many_slots", SophisticatedStorageGameTests::manySlots);
            register("sophisticated_bus_stack_upgrade", SophisticatedStorageGameTests::stackUpgrade);
            register("sophisticated_bus_filter_upgrade",
                    helper -> upgradesKeepTheCountsExact(helper, "filter_upgrade"));
            register("sophisticated_bus_void_upgrade", helper -> upgradesKeepTheCountsExact(helper, "void_upgrade"));
            if (ModList.get().isLoaded("sophisticatedbackpacks")) {
                register("sophisticated_bus_backpack_stays_out", SophisticatedStorageGameTests::backpackStaysOut);
            }
        }
    }

    private SophisticatedStorageGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        if (NAMES.isEmpty()) {
            return;
        }
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("sophisticated_storage"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 600);
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD, path);
    }

    private static Item item(String modId, String path) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(modId, path);
        if (!BuiltInRegistries.ITEM.containsKey(id)) {
            throw new GameTestAssertException("no item " + id);
        }
        return BuiltInRegistries.ITEM.get(id);
    }

    /** The chest at the target with the bus beside it and the network behind. */
    private static BlockEntity chest(GameTestHelper helper, String block) {
        ForeignBus.network(helper);
        ForeignBus.bus(helper);
        ForeignBus.place(helper, id(block));
        return GameTestHelpers.getBlockEntity(helper, ForeignBus.TARGET, BlockEntity.class);
    }

    /** Puts {@code upgrade} into the chest's first free upgrade slot. */
    private static void install(BlockEntity chest, Item upgrade) {
        try {
            Object wrapper = Class.forName("net.p3pp3rf1y.sophisticatedstorage.block.StorageBlockEntity")
                    .getMethod("getStorageWrapper").invoke(chest);
            Object handler = Class.forName("net.p3pp3rf1y.sophisticatedstorage.block.StorageWrapper")
                    .getMethod("getUpgradeHandler").invoke(wrapper);
            IItemHandlerModifiable upgrades = (IItemHandlerModifiable) handler;
            for (int slot = 0; slot < upgrades.getSlots(); slot++) {
                if (upgrades.getStackInSlot(slot).isEmpty()) {
                    upgrades.setStackInSlot(slot, new ItemStack(upgrade));
                    return;
                }
            }
            throw new GameTestAssertException("no free upgrade slot");
        } catch (ReflectiveOperationException e) {
            Throwable cause = e instanceof InvocationTargetException invocation ? invocation.getCause() : e;
            throw new GameTestAssertException("cannot reach the upgrades: " + cause);
        }
    }

    private static NetworkState state(GameTestHelper helper) {
        return NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
    }

    private static long held(IItemHandler handler, Item item) {
        return ForeignBus.count(handler, item);
    }

    /** A store into the chest shows at once; a take and a store through the network reach the chest exactly. */
    private static void countsAndMoves(GameTestHelper helper) {
        chest(helper, "chest");
        IItemHandler handler = ForeignBus.handler(helper);
        helper.assertValueEqual(
                ItemHandlerHelper.insertItemStacked(handler, new ItemStack(Items.COBBLESTONE, 100), false),
                ItemStack.EMPTY, "inserted into the chest");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(state(helper).contents().amount(COBBLE), 100L, "indexed"))
                .thenExecute(() -> {
                    NetworkState network = state(helper);
                    helper.assertValueEqual(ForeignBus.extract(network, COBBLE, 40), 40L, "taken");
                    helper.assertValueEqual(held(handler, Items.COBBLESTONE), 60L, "left in the chest");
                    helper.assertValueEqual(network.contents().amount(COBBLE), 60L, "indexed after the take");
                    helper.assertValueEqual(NetworkGameTests.insert(network, COBBLE, 25), 25L, "stored");
                    helper.assertValueEqual(held(handler, Items.COBBLESTONE), 85L, "in the chest after the store");
                    helper.assertValueEqual(network.contents().amount(COBBLE), 85L, "indexed after the store");
                }).thenSucceed();
    }

    /** A netherite chest (120 slots) full of different items: each shows with its exact count, each can be taken. */
    private static void manySlots(GameTestHelper helper) {
        chest(helper, "netherite_chest");
        IItemHandler handler = ForeignBus.handler(helper);
        List<Item> items = new ArrayList<>();
        for (Item candidate : BuiltInRegistries.ITEM) {
            if (items.size() < handler.getSlots() - 10 && !candidate.equals(Items.AIR)
                    && candidate.getDefaultMaxStackSize() == 64 && !new ItemStack(candidate).isDamageableItem()
                    && BuiltInRegistries.ITEM.getKey(candidate).getNamespace().equals("minecraft")) {
                items.add(candidate);
            }
        }
        helper.assertTrue(items.size() >= 100, "enough items to fill the chest, " + items.size());
        for (int i = 0; i < items.size(); i++) {
            helper.assertTrue(
                    ItemHandlerHelper.insertItemStacked(handler, new ItemStack(items.get(i), 1 + i % 50), false)
                            .isEmpty(),
                    "inserted " + items.get(i) + " as item " + i + " of " + items.size() + " in " + handler.getSlots()
                            + " slots");
        }
        helper.startSequence().thenWaitUntil(() -> {
            NetworkState network = state(helper);
            for (int i = 0; i < items.size(); i++) {
                helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(items.get(i)))),
                        (long) (1 + i % 50), "indexed " + items.get(i));
            }
        }).thenExecute(() -> {
            NetworkState network = state(helper);
            for (int i = 0; i < items.size(); i++) {
                helper.assertValueEqual(
                        ForeignBus.extract(network, StorageKeys.of(ItemKey.of(items.get(i))), 1 + i % 50),
                        (long) (1 + i % 50), "taken " + items.get(i));
            }
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                helper.assertTrue(handler.getStackInSlot(slot).isEmpty(), "slot " + slot + " emptied");
            }
        }).thenSucceed();
    }

    /** With the largest stack upgrade a slot holds far past 64; the network counts, takes and stores all of it. */
    private static void stackUpgrade(GameTestHelper helper) {
        BlockEntity chest = chest(helper, "chest");
        install(chest, item(MOD, "stack_upgrade_omega_tier"));
        IItemHandler handler = ForeignBus.handler(helper);
        int stored = 50_000;
        helper.assertTrue(
                ItemHandlerHelper.insertItemStacked(handler, new ItemStack(Items.COBBLESTONE, stored), false).isEmpty(),
                "the chest holds " + stored);
        helper.startSequence().thenWaitUntil(
                () -> helper.assertValueEqual(state(helper).contents().amount(COBBLE), (long) stored, "indexed"))
                .thenExecute(() -> {
                    NetworkState network = state(helper);
                    helper.assertValueEqual(ForeignBus.extract(network, COBBLE, stored - 1), (long) stored - 1,
                            "taken");
                    helper.assertValueEqual(held(handler, Items.COBBLESTONE), 1L, "left in the chest");
                    helper.assertValueEqual(NetworkGameTests.insert(network, COBBLE, 30_000), 30_000L, "stored");
                    helper.assertValueEqual(held(handler, Items.COBBLESTONE), 30_001L, "in the chest after the store");
                }).thenSucceed();
    }

    /**
     * A filter upgrade decides what the chest takes from outside, a void upgrade what it destroys. Whatever they do,
     * the index shows exactly what is there once the bus has looked again: the chest's content and the drive's, which
     * takes what the chest refuses, and nothing the network stored is counted twice.
     */
    private static void upgradesKeepTheCountsExact(GameTestHelper helper, String upgrade) {
        BlockEntity chest = chest(helper, "chest");
        install(chest, item(MOD, upgrade));
        IItemHandler handler = ForeignBus.handler(helper);
        helper.assertTrue(ItemHandlerHelper
                .insertItemStacked(handler, new ItemStack(Items.COBBLESTONE, 64 * 27 - 10), false).isEmpty(),
                "the chest is nearly full");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(state(helper).contents().amount(COBBLE),
                        held(handler, Items.COBBLESTONE) + ForeignBus.drive(helper, COBBLE), "indexed"))
                .thenExecute(() -> {
                    long stored = NetworkGameTests.insert(state(helper), COBBLE, 500);
                    long total = held(handler, Items.COBBLESTONE) + ForeignBus.drive(helper, COBBLE);
                    helper.assertTrue(total <= 64 * 27 - 10 + stored, "nothing appeared out of thin air");
                    helper.assertTrue(total >= 64 * 27 - 10 || stored == 0, "the store went somewhere");
                })
                .thenWaitUntil(() -> helper.assertValueEqual(state(helper).contents().amount(COBBLE),
                        held(handler, Items.COBBLESTONE) + ForeignBus.drive(helper, COBBLE), "indexed after the look"))
                .thenExecute(() -> {
                    long all = held(handler, Items.COBBLESTONE) + ForeignBus.drive(helper, COBBLE);
                    helper.assertValueEqual(ForeignBus.extract(state(helper), COBBLE, all), all, "taken");
                    helper.assertValueEqual(held(handler, Items.COBBLESTONE) + ForeignBus.drive(helper, COBBLE), 0L,
                            "emptied");
                }).thenSucceed();
    }

    /** A placed backpack has an item handler too; the bus leaves it alone and nothing of it shows in the network. */
    private static void backpackStaysOut(GameTestHelper helper) {
        ForeignBus.network(helper);
        PortBlockEntity bus = ForeignBus.bus(helper);
        ForeignBus.place(helper, ResourceLocation.fromNamespaceAndPath("sophisticatedbackpacks", "backpack"));
        // The placed block gets its inventory from the item.
        try {
            BlockEntity block = GameTestHelpers.getBlockEntity(helper, ForeignBus.TARGET, BlockEntity.class);
            block.getClass().getMethod("setBackpack", ItemStack.class).invoke(block,
                    new ItemStack(item("sophisticatedbackpacks", "backpack")));
        } catch (ReflectiveOperationException e) {
            throw new GameTestAssertException("cannot give the backpack its inventory: " + e);
        }
        IItemHandler handler = ForeignBus.handler(helper);
        helper.assertTrue(
                ItemHandlerHelper.insertItemStacked(handler, new ItemStack(Items.COBBLESTONE, 20), false).isEmpty(),
                "the backpack takes items, with " + handler.getSlots() + " slots");
        helper.startSequence().thenIdle(60).thenExecute(() -> {
            NetworkState network = state(helper);
            helper.assertValueEqual(network.contents().amount(COBBLE), 0L, "nothing of the backpack in the network");
            helper.assertTrue(bus.worker().busStatus() != BusStatus.MOUNTED, "the bus does not mount a backpack");
            helper.assertValueEqual(NetworkGameTests.insert(network, COBBLE, 5), 5L, "a store goes to the drive");
            helper.assertValueEqual(ForeignBus.drive(helper, COBBLE), 5L, "all of it in the drive");
            helper.assertValueEqual(held(handler, Items.COBBLESTONE), 20L, "the backpack is untouched");
        }).thenSucceed();
    }
}
