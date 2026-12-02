package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.port.PortBlock;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * The set-up of the storage bus GameTests against other mods' storage blocks (Functional Storage drawers, Sophisticated
 * Storage chests): a powered controller with a test drive, a cable, a storage bus facing east and the foreign block
 * behind it. The blocks are looked up by id and read through their item capability, so these tests need nothing of the
 * other mod at compile time but what its own class needs.
 */
final class ForeignBus {
    static final BlockPos CONTROLLER = new BlockPos(1, 1, 1);
    static final BlockPos DRIVE = new BlockPos(1, 1, 2);
    static final BlockPos PORT = new BlockPos(3, 1, 1);
    /** Where the foreign block stands, east of the bus. */
    static final BlockPos TARGET = new BlockPos(4, 1, 1);
    private static final long POWER = 100_000;

    private ForeignBus() {
    }

    /** A powered controller with a test drive behind it and the cable towards the bus. */
    static TestStorage.TestDevice network(GameTestHelper helper) {
        NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, CONTROLLER, POWER);
        TestStorage.TestDevice drive = NetworkGameTests.device(helper, DRIVE);
        ConduitBlock.placeConduit(helper.getLevel(), helper.absolutePos(new BlockPos(2, 1, 1)),
                CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        return drive;
    }

    static PortBlockEntity bus(GameTestHelper helper) {
        helper.setBlock(PORT, PortContent.PORT.get().defaultBlockState().setValue(PortBlock.FACING, Direction.EAST)
                .setValue(PortBlock.MODE, PortMode.STORAGE));
        PortBlockEntity port = GameTestHelpers.getBlockEntity(helper, PORT, PortBlockEntity.class);
        // The foreign block before the drive, so a store goes there first.
        port.setPriority(10);
        return port;
    }

    /** What the test drive behind the controller holds of {@code key}: where a store goes that the target refuses. */
    static long drive(GameTestHelper helper, StoredKey<?> key) {
        return GameTestHelpers.getBlockEntity(helper, DRIVE, TestStorage.TestDevice.class).provider.amount(key);
    }

    /** Places the block {@code id} at {@link #TARGET}; fails when the mod does not have it. */
    static void place(GameTestHelper helper, ResourceLocation id) {
        Block block = BuiltInRegistries.BLOCK.get(id);
        if (!BuiltInRegistries.BLOCK.containsKey(id)) {
            throw new GameTestAssertException("no block " + id);
        }
        helper.setBlock(TARGET, block);
    }

    /** The target's item handler as the bus sees it, from the bus's side. */
    static IItemHandler handler(GameTestHelper helper) {
        IItemHandler handler = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK,
                helper.absolutePos(TARGET), Direction.WEST);
        if (handler == null) {
            throw new GameTestAssertException("no item handler on the target");
        }
        return handler;
    }

    static long extract(NetworkState network, StoredKey<?> key, long amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            long moved = network.extract(key, amount, transaction);
            transaction.commit();
            return moved;
        }
    }

    /** Everything of {@code stack}'s item the handler holds. */
    static long count(IItemHandler handler, net.minecraft.world.item.Item item) {
        long total = 0;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            if (handler.getStackInSlot(slot).is(item)) {
                total += handler.getStackInSlot(slot).getCount();
            }
        }
        return total;
    }
}
