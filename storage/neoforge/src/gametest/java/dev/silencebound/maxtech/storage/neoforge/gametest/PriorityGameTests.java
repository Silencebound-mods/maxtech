package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.bulk.BulkContent;
import dev.silencebound.maxtech.storage.bulk.BulkDriveBlockEntity;
import dev.silencebound.maxtech.storage.drive.DriveContent;
import dev.silencebound.maxtech.storage.drive.DriveItem;
import dev.silencebound.maxtech.storage.drive.DriveMenu;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.priority.PriorityPayloads;
import dev.silencebound.maxtech.storage.priority.StoragePrioritized;
import dev.silencebound.maxtech.storage.priority.StoragePriority;
import dev.silencebound.maxtech.storage.storageblock.StorageBlockContent;
import dev.silencebound.maxtech.storage.subnet.SubnetContent;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Separate insert and extract priorities (owner decision 2026-12-01): a device saved with one priority loads with both
 * at it, linked; inserts go to the highest insert priority and extracts take from the highest extract priority, also
 * among providers that already hold the kind; a linked edit sets both; the index re-sorts when a priority changes.
 * Layouts run along x at y = 1, z = 1.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class PriorityGameTests {
    private static final String[] NAMES = {"priority_old_saves_linked", "priority_split_saved", "priority_buffer_order",
            "priority_linked_edit"};
    private static final KindKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final long POWER = 100_000;

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], PriorityGameTests::oldSavesLinked);
        register(NAMES[1], PriorityGameTests::splitSaved);
        register(NAMES[2], PriorityGameTests::bufferOrder);
        register(NAMES[3], PriorityGameTests::linkedEdit);
    }

    private PriorityGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("priority"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 200);
        }
    }

    /** Every storage device with a priority, one per x from 1. */
    private static List<StoragePrioritized> devices(GameTestHelper helper) {
        List<Block> blocks = List.of(DriveContent.DRIVE.get(), BulkContent.BULK_DRIVE.get(),
                StorageBlockContent.STORAGE_BLOCK_1.get(), SubnetContent.SUBNET.get(), PortContent.PORT.get());
        List<StoragePrioritized> out = new ArrayList<>();
        for (int i = 0; i < blocks.size(); i++) {
            BlockPos pos = new BlockPos(1 + 2 * i, 1, 1);
            helper.setBlock(pos, blocks.get(i));
            BlockEntity entity = GameTestHelpers.getBlockEntity(helper, pos, BlockEntity.class);
            if (!(entity instanceof StoragePrioritized device)) {
                throw new GameTestAssertException(blocks.get(i) + " has no storage priorities");
            }
            out.add(device);
        }
        return out;
    }

    /** {@code device} saved with its id and loaded into a new block entity, not in the level. */
    private static StoragePrioritized reload(GameTestHelper helper, StoragePrioritized device, CompoundTag tag) {
        BlockEntity entity = (BlockEntity) device;
        BlockEntity copy = BlockEntity.loadStatic(entity.getBlockPos(), entity.getBlockState(), tag,
                helper.getLevel().registryAccess());
        if (!(copy instanceof StoragePrioritized loaded)) {
            throw new GameTestAssertException("no copy of " + entity);
        }
        return loaded;
    }

    private static void assertPriorities(GameTestHelper helper, StoragePriority priorities, int insert, int extract,
            boolean linked, String what) {
        helper.assertValueEqual(priorities.insert(), insert, "insert priority " + what);
        helper.assertValueEqual(priorities.extract(), extract, "extract priority " + what);
        helper.assertValueEqual(priorities.linked(), linked, "link " + what);
    }

    /** A save from before the split, with one {@code priority}, loads with both at it, linked, for every device. */
    private static void oldSavesLinked(GameTestHelper helper) {
        HolderLookup.Provider registries = helper.getLevel().registryAccess();
        for (StoragePrioritized device : devices(helper)) {
            CompoundTag tag = ((BlockEntity) device).saveWithFullMetadata(registries);
            tag.putInt("priority", 4);
            tag.remove(StoragePriority.EXTRACT);
            assertPriorities(helper, reload(helper, device, tag).priorities(), 4, 4, true,
                    "of an old " + device.getClass().getSimpleName());
        }
        helper.succeed();
    }

    /**
     * A split survives a save and the item (block entity data or components), and an old item with one priority places
     * linked.
     */
    private static void splitSaved(GameTestHelper helper) {
        HolderLookup.Provider registries = helper.getLevel().registryAccess();
        List<StoragePrioritized> devices = devices(helper);
        for (StoragePrioritized device : devices) {
            String name = device.getClass().getSimpleName();
            device.setPriorities(6, -2, false);
            assertPriorities(helper, device.priorities(), 6, -2, false, "set on a " + name);
            CompoundTag tag = ((BlockEntity) device).saveWithFullMetadata(registries);
            assertPriorities(helper, reload(helper, device, tag).priorities(), 6, -2, false, "reloaded " + name);
        }
        DriveBlockEntity drive = (DriveBlockEntity) devices.get(0);
        assertPriorities(helper, DriveItem.priorities(drive.toItemStack(registries)), 6, -2, false, "on a drive item");
        // Bulk drive, storage block and port carry theirs as components.
        for (int i = 1; i < devices.size(); i++) {
            if (i == 3) {
                continue;
            }
            BlockEntity from = (BlockEntity) devices.get(i);
            BlockPos pos = helper.relativePos(from.getBlockPos()).above(2);
            helper.setBlock(pos, from.getBlockState());
            BlockEntity to = GameTestHelpers.getBlockEntity(helper, pos, BlockEntity.class);
            to.applyComponents(from.collectComponents(), DataComponentPatch.EMPTY);
            assertPriorities(helper, ((StoragePrioritized) to).priorities(), 6, -2, false,
                    "placed from a " + from.getClass().getSimpleName() + " item");
        }
        BulkDriveBlockEntity bulk = (BulkDriveBlockEntity) devices.get(1);
        ItemStack old = new ItemStack(BulkContent.BULK_DRIVE.get());
        old.set(BulkContent.PRIORITY.get(), 9);
        bulk.applyComponents(old.getComponents(), DataComponentPatch.EMPTY);
        assertPriorities(helper, bulk.priorities(), 9, 9, true, "placed from an old bulk drive item");
        helper.succeed();
    }

    private static void fill(BulkDriveBlockEntity drive, long amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            drive.store().insert(COBBLE, amount, transaction);
            transaction.commit();
        }
    }

    private static long extract(NetworkState network, long amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            long moved = network.extract(COBBLE, amount, transaction);
            transaction.commit();
            return moved;
        }
    }

    /**
     * A buffer: two bulk drives both hold cobblestone. With the buffer at insert 10, extract -10, inserts fill the
     * buffer and extracts empty the other drive; with the priorities swapped (the index re-sorted on the change), the
     * other way round. Each drive starts with 20, the buffer filled first, so taking from the first holder would empty
     * the buffer.
     */
    private static void bufferOrder(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        BulkDriveBlockEntity buffer = BulkDriveGameTests.drive(helper, NetworkGameTests.at(2));
        BulkDriveBlockEntity main = BulkDriveGameTests.drive(helper, NetworkGameTests.at(3));
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(buffer.network() != null && main.network() != null, "not in a network");
        }).thenExecute(() -> {
            NetworkGameTests.power(helper, controller, POWER);
            // Split before filling: a change re-indexes the drive, which would make it the last holder.
            buffer.setPriorities(10, -10, false);
            fill(buffer, 20);
            fill(main, 20);
            NetworkState network = NetworkGameTests.state(helper, controller);
            helper.assertValueEqual(NetworkGameTests.insert(network, COBBLE, 5), 5L, "cobblestone stored");
            helper.assertValueEqual(buffer.store().count(), 25L, "the buffer (insert 10) after the insert");
            helper.assertValueEqual(main.store().count(), 20L, "the other drive after the insert");
            helper.assertValueEqual(extract(network, 7), 7L, "cobblestone taken");
            helper.assertValueEqual(main.store().count(), 13L, "the other drive (extract 0) after the extract");
            helper.assertValueEqual(buffer.store().count(), 25L, "the buffer (extract -10) after the extract");

            buffer.setPriorities(-10, 10, false);
            helper.assertValueEqual(NetworkGameTests.insert(network, COBBLE, 5), 5L, "cobblestone stored again");
            helper.assertValueEqual(main.store().count(), 18L, "the other drive (insert 0) after the swap");
            helper.assertValueEqual(extract(network, 7), 7L, "cobblestone taken again");
            helper.assertValueEqual(buffer.store().count(), 18L, "the buffer (extract 10) after the swap");
            helper.assertValueEqual(main.store().count(), 18L, "the other drive after the second extract");
        }).thenSucceed();
    }

    /**
     * Through the drive's screen: linked, the extract priority follows the insert one whatever the page sends; split,
     * each keeps its own; the single priority (logic, older paths) sets both and keeps the split; linking again makes
     * them equal. The menu syncs all three.
     */
    private static void linkedEdit(GameTestHelper helper) {
        DriveBlockEntity drive = CellGameTests.drive(helper, new BlockPos(1, 1, 1));
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "priority_edit_owner");
        drive.setOwner(OwnerRecord.of(owner));
        DriveMenu menu = DriveMenu.forDrive(1, owner.getInventory(), drive);
        helper.assertTrue(menu.splitsPriority(), "the drive's page shows both priorities");
        helper.assertTrue(menu.applyPriorities(owner, 7, 3, true), "linked edit");
        assertPriorities(helper, drive.priorities(), 7, 7, true, "after a linked edit");
        helper.assertTrue(menu.applyPriorities(owner, 7, 3, false), "split edit");
        assertPriorities(helper, drive.priorities(), 7, 3, false, "after splitting");
        helper.assertValueEqual(menu.priority(), 7, "insert priority the menu syncs");
        helper.assertValueEqual(menu.extractPriority(), 3, "extract priority the menu syncs");
        helper.assertFalse(menu.prioritiesLinked(), "link the menu syncs");
        drive.setPriority(9);
        assertPriorities(helper, drive.priorities(), 9, 9, false, "after the single priority");
        owner.containerMenu = menu;
        helper.assertTrue(PriorityPayloads.apply(owner, menu.containerId, 2, 99, true), "linking packet");
        assertPriorities(helper, drive.priorities(), 2, 2, true, "after linking again");
        helper.assertTrue(menu.prioritiesLinked(), "link the menu syncs after linking");
        owner.containerMenu = owner.inventoryMenu;
        helper.succeed();
    }
}
