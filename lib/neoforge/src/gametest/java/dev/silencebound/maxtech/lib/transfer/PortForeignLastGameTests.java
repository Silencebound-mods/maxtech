package dev.silencebound.maxtech.lib.transfer;

import dev.silencebound.maxtech.lib.MaxtechLib;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.transfer.PortFaceMode;
import dev.silencebound.maxtech.lib.api.transfer.PortSettings;
import dev.silencebound.maxtech.lib.neoforge.gametest.TestPorts;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.bridge.Capabilities;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemStacksResourceHandler;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Port only (1.21.1): main's {@code ItemChannel} moves an item handler that cannot roll back through
 * {@link ResourceMoves} foreign side last (#123); on 1.21.1 a vanilla chest is such a handler
 * ({@link ItemHandlerSide}'s override). Moving into and out of a real chest, and into one with less room than offered,
 * keeps every item: what Lib's side lost is what the chest gained, and the other way round.
 * {@code port_item_foreign_last_channel} does the same through a real port's push and pull ({@code ItemChannel}'s
 * foreign side).
 */
@EventBusSubscriber(modid = MaxtechLib.MOD_ID)
public final class PortForeignLastGameTests {
    private static final String NAME = "port_item_foreign_last";
    private static final String CHANNEL = "port_item_foreign_last_channel";
    private static final ResourceLocation STRUCTURE = MaxtechLib.id("empty_7x2x3");
    private static final BlockPos CHEST = new BlockPos(1, 0, 1);
    private static final BlockPos PORT = CHEST.east();
    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechLib.MOD_ID, GameTestRegistries.TEST_FUNCTION);

    static {
        FUNCTIONS.register(NAME, () -> PortForeignLastGameTests::foreignLast);
        FUNCTIONS.register(CHANNEL, () -> PortForeignLastGameTests::channel);
    }

    private PortForeignLastGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechLib.id("port_foreign"));
        for (String name : new String[]{NAME, CHANNEL}) {
            ResourceLocation id = MaxtechLib.id(name);
            event.registerTest(id,
                    new FunctionGameTestInstance(ResourceKey.create(GameTestRegistries.TEST_FUNCTION, id),
                            new TestData<>(environment, STRUCTURE, 200, 0, true)));
        }
    }

    /**
     * A port pushes its output slots into a real chest west of it, then pulls everything back into its input slots: at
     * every step the port and the chest together hold the 64 stone and 10 dirt they started with. Then a push into a
     * chest with room for 10 moves exactly 10.
     */
    private static void channel(GameTestHelper helper) {
        helper.setBlock(CHEST, Blocks.CHEST);
        Container chest = (Container) Objects
                .requireNonNull(helper.getLevel().getBlockEntity(helper.absolutePos(CHEST)));
        TestPorts.PortEntity port = TestPorts.place(helper.getLevel(), helper.absolutePos(PORT), Block.UPDATE_ALL);
        port.output.set(0, new ItemStack(Items.STONE, 64));
        port.output.set(1, new ItemStack(Items.DIRT, 10));
        port.port.setSettings(PortSettings.EMPTY.withMode(ResourceTypes.ITEM, Direction.WEST, PortFaceMode.PUSH));
        helper.startSequence().thenWaitUntil(() -> {
            assertKept(helper, chest, port);
            helper.assertValueEqual(count(chest, Items.STONE), 64, "stone pushed into the chest");
            helper.assertValueEqual(count(chest, Items.DIRT), 10, "dirt pushed into the chest");
        }).thenExecute(() -> port.port
                .setSettings(PortSettings.EMPTY.withMode(ResourceTypes.ITEM, Direction.WEST, PortFaceMode.PULL)))
                .thenWaitUntil(() -> {
                    assertKept(helper, chest, port);
                    helper.assertValueEqual(TestPorts.count(port.input, Items.STONE), 64, "stone pulled back");
                    helper.assertValueEqual(TestPorts.count(port.input, Items.DIRT), 10, "dirt pulled back");
                }).thenExecute(() -> {
                    assertKept(helper, chest, port);
                    helper.assertValueEqual(count(chest, Items.STONE) + count(chest, Items.DIRT), 0,
                            "the chest is empty");
                    // A chest with room for 10 stone: the push moves exactly 10 and the port keeps the rest.
                    for (int i = 0; i < chest.getContainerSize() - 1; i++) {
                        chest.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
                    }
                    chest.setItem(chest.getContainerSize() - 1, new ItemStack(Items.STONE, 54));
                    port.input.set(0, ItemStack.EMPTY);
                    port.input.set(1, ItemStack.EMPTY);
                    port.output.set(0, new ItemStack(Items.STONE, 64));
                    port.port.setSettings(
                            PortSettings.EMPTY.withMode(ResourceTypes.ITEM, Direction.WEST, PortFaceMode.PUSH));
                }).thenExecuteAfter(30, () -> {
                    helper.assertValueEqual(count(chest, Items.STONE), 64, "stone in the full chest");
                    helper.assertValueEqual(TestPorts.count(port.output, Items.STONE), 54, "stone kept by the port");
                    helper.assertValueEqual(count(chest, Items.COBBLESTONE), 26 * 64, "the chest's cobblestone");
                }).thenSucceed();
    }

    /** Fails when an item was lost or made between the port and the chest (a lost item does not come back). */
    private static void assertKept(GameTestHelper helper, Container chest, TestPorts.PortEntity port) {
        int stone = count(chest, Items.STONE) + TestPorts.count(port.input, Items.STONE)
                + TestPorts.count(port.output, Items.STONE);
        int dirt = count(chest, Items.DIRT) + TestPorts.count(port.input, Items.DIRT)
                + TestPorts.count(port.output, Items.DIRT);
        helper.assertTrue(stone == 64 && dirt == 10, "items lost or made: " + stone + " stone, " + dirt + " dirt");
    }

    private static void foreignLast(GameTestHelper helper) {
        helper.setBlock(CHEST, Blocks.CHEST);
        BlockPos at = helper.absolutePos(CHEST);
        ResourceHandler<ItemResource> chest = Objects.requireNonNull(
                helper.getLevel().getCapability(Capabilities.Item.BLOCK, at, null), "the chest has an item handler");
        Container container = (Container) Objects.requireNonNull(helper.getLevel().getBlockEntity(at));
        ItemResource stone = ItemResource.of(Items.STONE);

        ItemHandlerSide foreign = new ItemHandlerSide().over(chest, 0);
        helper.assertFalse(foreign.transactional(), "a 1.21.1 chest cannot roll back");
        ItemStacksResourceHandler lib = new ItemStacksResourceHandler(1);
        try (Transaction tx = Transaction.openRoot()) {
            lib.insert(0, stone, 40, tx);
            tx.commit();
        }
        ItemHandlerSide own = new ItemHandlerSide().over(lib, 0);
        helper.assertTrue(own.transactional(), "Lib's own handler rolls back");

        // Lib -> chest: the chest changes last, the root commits.
        long in;
        try (Transaction root = Transaction.openRoot()) {
            in = ResourceMoves.move(own, foreign, stone, 40, root);
            root.commit();
        }
        helper.assertValueEqual(in, 40L, "moved into the chest");
        helper.assertValueEqual(lib.getAmountAsLong(0), 0L, "taken from Lib's side");
        helper.assertValueEqual(count(container), 40, "stone in the chest");

        // chest -> Lib: the chest gives last.
        long out;
        try (Transaction root = Transaction.openRoot()) {
            out = ResourceMoves.move(foreign.over(chest, 0), own.over(lib, 0), stone, 64, root);
            root.commit();
        }
        helper.assertValueEqual(out, 40L, "moved out of the chest");
        helper.assertValueEqual(count(container), 0, "the chest is empty");
        helper.assertValueEqual(lib.getAmountAsLong(0), 40L, "back on Lib's side");

        // A chest with room for 14: only 14 move, Lib keeps the rest.
        for (int i = 0; i < container.getContainerSize(); i++) {
            container.setItem(i, new ItemStack(Items.DIRT, 64));
        }
        container.setItem(5, new ItemStack(Items.STONE, 50));
        long partial;
        try (Transaction root = Transaction.openRoot()) {
            partial = ResourceMoves.move(own.over(lib, 0), foreign.over(chest, 0), stone, 40, root);
            root.commit();
        }
        helper.assertValueEqual(partial, 14L, "only the room moved");
        helper.assertValueEqual(lib.getAmountAsLong(0), 26L, "Lib keeps what did not fit");
        helper.assertValueEqual(count(container), 64, "the chest's stone");
        helper.succeed();
    }

    private static int count(Container container) {
        return count(container, Items.STONE);
    }

    private static int count(Container container, Item item) {
        int total = 0;
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }
}
