package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.buuz135.functionalstorage.FunctionalStorage;
import com.buuz135.functionalstorage.block.tile.DrawerTile;
import com.buuz135.functionalstorage.item.StorageUpgradeItem;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * A storage bus on Functional Storage's drawers, with the mod loaded; registered only then, so these run only with
 * {@code -PwithFunctionalStorage=true} (with Storage's whole suite, never in CI). The drawers' handler is the old
 * item-handler interface with stacks beyond the stack size, so every count is checked on both sides: a store, a take, a
 * drawer with upgrades far past a stack, one that voids what does not fit, one with several slots and a locked one.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class FunctionalStorageGameTests {
    private static final String MOD = "functionalstorage";
    private static final List<String> NAMES = new ArrayList<>();
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));

    static {
        if (ModList.get().isLoaded(MOD)) {
            TestStorage.init();
            StorageTestEnvironment.init();
            register("functional_bus_counts_and_moves", helper -> WithFs.countsAndMoves(helper));
            register("functional_bus_huge_slot", helper -> WithFs.hugeSlot(helper));
            register("functional_bus_void_upgrade", helper -> WithFs.voidUpgrade(helper));
            register("functional_bus_several_slots", helper -> WithFs.severalSlots(helper));
            register("functional_bus_locked_drawer", helper -> WithFs.lockedDrawer(helper));
        }
    }

    private FunctionalStorageGameTests() {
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
                .registerEnvironment(MaxtechStorage.id("functional_storage"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    /** Everything that touches Functional Storage's classes, loaded only when the mod is. */
    private static final class WithFs {
        private WithFs() {
        }

        private static DrawerTile drawer(GameTestHelper helper, String block) {
            ForeignBus.network(helper);
            ForeignBus.bus(helper);
            ForeignBus.place(helper, ResourceLocation.fromNamespaceAndPath(MOD, block));
            return GameTestHelpers.getBlockEntity(helper, ForeignBus.TARGET, DrawerTile.class);
        }

        private static Item netherite() {
            return Objects
                    .requireNonNull(FunctionalStorage.STORAGE_UPGRADES.get(StorageUpgradeItem.StorageTier.NETHERITE))
                    .get();
        }

        private static NetworkState state(GameTestHelper helper) {
            return NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
        }

        /**
         * A store into the drawer shows in the network at once, a take and a store through the network reach the drawer
         * at once and exactly.
         */
        static void countsAndMoves(GameTestHelper helper) {
            drawer(helper, "oak_1");
            IItemHandler handler = ForeignBus.handler(helper);
            handler.insertItem(0, new ItemStack(Items.COBBLESTONE, 100), false);
            helper.startSequence()
                    .thenWaitUntil(
                            () -> helper.assertValueEqual(state(helper).contents().amount(COBBLE), 100L, "indexed"))
                    .thenExecute(() -> {
                        NetworkState network = state(helper);
                        helper.assertValueEqual(ForeignBus.extract(network, COBBLE, 40), 40L, "taken");
                        helper.assertValueEqual(ForeignBus.count(handler, Items.COBBLESTONE), 60L,
                                "left in the drawer");
                        helper.assertValueEqual(network.contents().amount(COBBLE), 60L, "indexed after the take");
                        helper.assertValueEqual(NetworkGameTests.insert(network, COBBLE, 25), 25L, "stored");
                        helper.assertValueEqual(ForeignBus.count(handler, Items.COBBLESTONE), 85L,
                                "in the drawer after the store");
                        helper.assertValueEqual(network.contents().amount(COBBLE), 85L, "indexed after the store");
                    }).thenSucceed();
        }

        /**
         * A drawer with the largest storage upgrades holds far more than a slot of vanilla stacks; the network counts,
         * takes and stores every one of them (the counts are longs, the drawer's are ints).
         */
        static void hugeSlot(GameTestHelper helper) {
            DrawerTile tile = drawer(helper, "oak_1");
            for (int slot = 0; slot < tile.getStorageUpgrades().getSlots(); slot++) {
                tile.getStorageUpgrades().setStackInSlot(slot, new ItemStack(netherite()));
            }
            tile.setNeedsUpgradeCache(true);
            IItemHandler handler = ForeignBus.handler(helper);
            int limit = handler.getSlotLimit(0);
            helper.assertTrue(limit > 1_000_000, "the drawer holds over a million, limit " + limit);
            int stored = 1_000_000;
            handler.insertItem(0, new ItemStack(Items.COBBLESTONE, stored), false);
            helper.startSequence().thenWaitUntil(
                    () -> helper.assertValueEqual(state(helper).contents().amount(COBBLE), (long) stored, "indexed"))
                    .thenExecute(() -> {
                        NetworkState network = state(helper);
                        helper.assertValueEqual(ForeignBus.extract(network, COBBLE, 999_999), 999_999L, "taken");
                        helper.assertValueEqual(ForeignBus.count(handler, Items.COBBLESTONE), 1L, "left in the drawer");
                        helper.assertValueEqual(NetworkGameTests.insert(network, COBBLE, 500_000), 500_000L, "stored");
                        helper.assertValueEqual(ForeignBus.count(handler, Items.COBBLESTONE), 500_001L,
                                "in the drawer after the store");
                    }).thenSucceed();
        }

        /**
         * A drawer with a void upgrade takes more than it can hold and destroys the rest: the network counts what the
         * drawer says it took (the whole store, none of it goes to the drive) and, once the bus has looked again, shows
         * what the drawer holds.
         */
        static void voidUpgrade(GameTestHelper helper) {
            DrawerTile tile = drawer(helper, "oak_1");
            tile.getUtilityUpgrades().setStackInSlot(0, new ItemStack(FunctionalStorage.VOID_UPGRADE.get()));
            tile.recalculateUpgrades();
            helper.assertTrue(tile.isVoid(), "the void upgrade is active");
            IItemHandler handler = ForeignBus.handler(helper);
            int limit = handler.getSlotLimit(0);
            handler.insertItem(0, new ItemStack(Items.COBBLESTONE, limit - 10), false);
            helper.startSequence().thenWaitUntil(() -> helper.assertValueEqual(state(helper).contents().amount(COBBLE),
                    (long) limit - 10, "indexed")).thenExecute(() -> {
                        helper.assertValueEqual(NetworkGameTests.insert(state(helper), COBBLE, 500), 500L,
                                "the whole store is taken");
                        helper.assertValueEqual(ForeignBus.count(handler, Items.COBBLESTONE), (long) limit,
                                "the drawer is full");
                        helper.assertValueEqual(ForeignBus.drive(helper, COBBLE), 0L, "nothing went to the drive");
                    }).thenWaitUntil(() -> helper.assertValueEqual(state(helper).contents().amount(COBBLE),
                            (long) limit, "indexed after the look"))
                    .thenExecute(() -> {
                        helper.assertValueEqual(ForeignBus.extract(state(helper), COBBLE, limit), (long) limit,
                                "taken");
                        helper.assertValueEqual(ForeignBus.count(handler, Items.COBBLESTONE), 0L, "emptied");
                    }).thenSucceed();
        }

        /** A four-slot drawer: every slot's item shows with its own exact count. */
        static void severalSlots(GameTestHelper helper) {
            drawer(helper, "oak_4");
            IItemHandler handler = ForeignBus.handler(helper);
            handler.insertItem(0, new ItemStack(Items.COBBLESTONE, 30), false);
            handler.insertItem(1, new ItemStack(Items.DIRT, 70), false);
            handler.insertItem(2, new ItemStack(Items.SAND, 5), false);
            helper.startSequence().thenWaitUntil(() -> {
                NetworkState network = state(helper);
                helper.assertValueEqual(network.contents().amount(COBBLE), 30L, "cobblestone");
                helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.DIRT))), 70L, "dirt");
                helper.assertValueEqual(network.contents().amount(StorageKeys.of(ItemKey.of(Items.SAND))), 5L, "sand");
            }).thenExecute(() -> {
                NetworkState network = state(helper);
                helper.assertValueEqual(ForeignBus.extract(network, StorageKeys.of(ItemKey.of(Items.DIRT)), 70), 70L,
                        "dirt taken");
                helper.assertValueEqual(ForeignBus.count(handler, Items.COBBLESTONE), 30L, "cobblestone kept");
                helper.assertValueEqual(ForeignBus.count(handler, Items.SAND), 5L, "sand kept");
            }).thenSucceed();
        }
        /**
         * A locked drawer keeps its item when emptied: the network then counts none of it (no phantom item from the
         * lock), another item it refuses goes to the drive, and its own item goes back in; nothing is lost.
         */
        static void lockedDrawer(GameTestHelper helper) {
            DrawerTile tile = drawer(helper, "oak_1");
            IItemHandler handler = ForeignBus.handler(helper);
            handler.insertItem(0, new ItemStack(Items.COBBLESTONE, 10), false);
            tile.setLocked(true);
            helper.assertTrue(tile.isLocked(), "the drawer is locked");
            StoredKey<ItemKey> dirt = StorageKeys.of(ItemKey.of(Items.DIRT));
            helper.startSequence()
                    .thenWaitUntil(
                            () -> helper.assertValueEqual(state(helper).contents().amount(COBBLE), 10L, "indexed"))
                    .thenExecute(() -> {
                        helper.assertValueEqual(ForeignBus.extract(state(helper), COBBLE, 10), 10L, "all taken");
                        helper.assertValueEqual(ForeignBus.count(handler, Items.COBBLESTONE), 0L,
                                "the drawer is empty");
                    }).thenWaitUntil(() -> helper.assertValueEqual(state(helper).contents().amount(COBBLE), 0L,
                            "no cobblestone counted for the lock"))
                    .thenExecute(() -> {
                        NetworkState network = state(helper);
                        helper.assertValueEqual(NetworkGameTests.insert(network, dirt, 5), 5L, "dirt stored");
                        helper.assertValueEqual(ForeignBus.count(handler, Items.DIRT), 0L, "not in the locked drawer");
                        helper.assertValueEqual(ForeignBus.drive(helper, dirt), 5L, "in the drive");
                        helper.assertValueEqual(NetworkGameTests.insert(network, COBBLE, 7), 7L, "cobblestone stored");
                        helper.assertValueEqual(
                                ForeignBus.count(handler, Items.COBBLESTONE) + ForeignBus.drive(helper, COBBLE), 7L,
                                "all of it in the drawer or the drive");
                    }).thenWaitUntil(() -> {
                        helper.assertValueEqual(state(helper).contents().amount(COBBLE), 7L, "cobblestone indexed");
                        helper.assertValueEqual(state(helper).contents().amount(dirt), 5L, "dirt indexed");
                    }).thenSucceed();
        }
    }
}
