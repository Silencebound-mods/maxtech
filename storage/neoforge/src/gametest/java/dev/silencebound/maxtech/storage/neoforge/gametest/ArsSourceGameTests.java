package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.UnknownResource;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridges;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.TypeHandler;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.cell.CellInventory;
import dev.silencebound.maxtech.storage.cell.CellStorage;
import dev.silencebound.maxtech.storage.cell.CellType;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.OperationCost;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.neoforge.compat.arsnouveau.SourceCellContent;
import dev.silencebound.maxtech.storage.port.PortBlock;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.storage.storageblock.StorageBlockContent;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Source cells and Ars Nouveau's Source through ports and storage buses. {@code source_cell_without_ars} runs in every
 * suite without Ars: the Source type exists and takes nothing. The {@code ars_*} tests run only with Ars Nouveau
 * ({@code -PwithArs=true}): the type's saved and sent form, Source cells storing, refusing and rolling back, the
 * universal cell's rate, and Source moving exactly between the network and a real Source jar or imbuement chamber
 * (which only takes Source). No test names an Ars class.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ArsSourceGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_7x2x3");
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final StoredKey<FluidKey> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));
    private static final long CELL_BYTES = 1_024;
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final List<String> NAMES = new ArrayList<>();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        if (ModList.get().isLoaded(SourceCellContent.ARS_NOUVEAU)) {
            test("ars_source_codecs", ArsSourceGameTests::codecs);
            test("ars_source_cell", ArsSourceGameTests::cell);
            test("ars_source_scale", ArsSourceGameTests::scale);
            test("ars_source_universal_cell", ArsSourceGameTests::universalCell);
            test("ars_port_import_jar", ArsSourceGameTests::importJar);
            test("ars_port_bus_jar", ArsSourceGameTests::busJar);
            test("ars_port_logic_export_machine", ArsSourceGameTests::exportMachine);
        } else {
            test("source_cell_without_ars", ArsSourceGameTests::withoutArs);
        }
    }

    private ArsSourceGameTests() {
    }

    private static void test(String name, Consumer<GameTestHelper> function) {
        NAMES.add(name);
        FUNCTIONS.register(name, () -> StorageTestEnvironment.clearing(function));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("ars_source"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(name)),
                            new TestData<>(environment, STRUCTURE, 200, 0, true)));
        }
    }

    private static CompoundTag sourceTag() {
        CompoundTag tag = new CompoundTag();
        tag.putString(StoredKey.TYPE_FIELD, SourceCellContent.KIND.toString());
        return tag;
    }

    /** The one Source key, from its saved form. */
    private static StoredKey<?> source(GameTestHelper helper) {
        StoredKey<?> key = StoredKey.CODEC.parse(CellGameTests.ops(helper), sourceTag()).getOrThrow();
        helper.assertFalse(key.isUnknown(), "Source loads as Source");
        return key;
    }

    private static CellType sourceType() {
        return SourceCellContent.TYPE.get();
    }

    private static CellInventory mount(CellStorage storage, CellType type) {
        CellInventory cell = storage.mount(storage.newId(), type, CELL_BYTES, () -> {
        });
        if (cell == null) {
            throw new GameTestAssertException("cell not mounted");
        }
        return cell;
    }

    /** Without Ars the Source type and its chip exist, so worlds keep their cells, and take nothing. */
    private static void withoutArs(GameTestHelper helper) {
        helper.assertTrue(ResourceTypes.byId(SourceCellContent.KIND).isEmpty(), "no Source type without Ars");
        helper.assertValueEqual(sourceType().kind(), UnknownResource.TYPE, "the Source cell's type");
        helper.assertFalse(sourceType().accepts(COBBLE), "cobblestone accepted");
        helper.assertFalse(sourceType().accepts(WATER), "water accepted");
        helper.assertValueEqual(SourceCellContent.SOURCE_CONTROLLER_CHIP.get().type(), SourceCellContent.TYPE.id(),
                "the chip's type");
        helper.succeed();
    }

    /** Source saves as just its type, reads back as the one key, and is sent and received the same. */
    private static void codecs(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        ResourceType<?> type = ResourceTypes.byId(SourceCellContent.KIND).orElseThrow();
        StoredKey<?> source = source(helper);
        helper.assertValueEqual(source.type(), type, "Source's type");
        helper.assertValueEqual(sourceType().kind(), type, "the Source cell's type");
        helper.assertValueEqual(source(helper), source, "Source read twice is one key");
        helper.assertValueEqual(StoredKey.CODEC.encodeStart(ops, source).getOrThrow(), sourceTag(), "saved form");
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                helper.getLevel().registryAccess());
        StoredKey.CLIENTBOUND_STREAM_CODEC.encode(buffer, source);
        helper.assertValueEqual(StoredKey.CLIENTBOUND_STREAM_CODEC.decode(buffer), source, "Source sent");
        helper.assertValueEqual(buffer.readableBytes(), 0, "nothing left over");
        helper.succeed();
    }

    /**
     * A Source cell holds Source only, one Source to a byte: it fills to its 1,016 bytes past the type's 8, refuses
     * more, rolls back an aborted move, and a save and load gives back what it held.
     */
    private static void cell(GameTestHelper helper) {
        StoredKey<?> source = source(helper);
        CellStorage storage = new CellStorage();
        CellInventory cell = mount(storage, sourceType());
        helper.assertTrue(sourceType().accepts(source), "Source refused");
        helper.assertValueEqual(CellGameTests.insert(cell, COBBLE, 1), 0L, "cobblestone into a Source cell");
        helper.assertValueEqual(CellGameTests.insert(cell, WATER, 1_000), 0L, "water into a Source cell");
        helper.assertValueEqual(CellGameTests.insert(cell, source, 500), 500L, "Source");
        helper.assertValueEqual(cell.usedBytes(), 8L + 500L, "a byte per Source");
        helper.assertValueEqual(CellGameTests.insert(cell, source, Long.MAX_VALUE / 2), 516L, "Source that fits");
        helper.assertValueEqual(cell.usedBytes(), CELL_BYTES, "the cell is full");
        helper.assertValueEqual(CellGameTests.insert(cell, source, 1), 0L, "a full cell takes no more");
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(cell.extract(source, 2_000, transaction), 1_016L, "only what is held");
            helper.assertValueEqual(cell.amount(source), 0L, "inside the transaction");
        }
        helper.assertValueEqual(cell.amount(source), 1_016L, "Source after the abort");
        helper.assertValueEqual(cell.usedBytes(), CELL_BYTES, "bytes after the abort");
        CellInventory items = mount(storage, CellContent.ITEM_TYPE.get());
        helper.assertValueEqual(CellGameTests.insert(items, source, 10), 0L, "Source into an item cell");

        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        Codec<CellStorage> codec = CellStorage.TYPE.codec();
        CompoundTag saved = (CompoundTag) codec.encodeStart(ops, storage).getOrThrow();
        CellStorage loaded = codec.parse(ops, saved).getOrThrow();
        helper.assertValueEqual(codec.encodeStart(ops, loaded).getOrThrow(), saved, "save, load, save");
        helper.assertValueEqual(CellGameTests.extract(cell, source, Long.MAX_VALUE), 1_016L, "all Source back");
        helper.assertValueEqual(cell.usedBytes(), 0L, "an empty cell");
        helper.succeed();
    }

    /** The universal cell takes Source next to items and fluids, at the Source cell's rate. */
    private static void universalCell(GameTestHelper helper) {
        StoredKey<?> source = source(helper);
        CellType universal = StorageBlockContent.UNIVERSAL.get();
        helper.assertTrue(universal.accepts(source), "Source refused");
        helper.assertValueEqual(universal.unitsPerByte(source.type()), 1L, "Source per byte");
        CellInventory cell = mount(new CellStorage(), universal);
        helper.assertValueEqual(CellGameTests.insert(cell, COBBLE, 100), 100L, "cobblestone");
        helper.assertValueEqual(CellGameTests.insert(cell, source, 300), 300L, "Source");
        helper.assertValueEqual(cell.usedBytes(), 21L + 308L, "bytes of both types");
        helper.succeed();
    }

    /**
     * Source scales like a fluid: with the default 100 Source per unit, a full jar (10,000 Source) costs 100 units of
     * energy and the operation's batch and port rate count in hundreds, where an item-like kind would cost 10,000.
     */
    private static void scale(GameTestHelper helper) {
        StoredKey<?> source = source(helper);
        int perUnit = StorageServerConfig.ENERGY_SOURCE_PER_UNIT.getAsInt();
        helper.assertValueEqual(perUnit, 100, "Source per energy unit");
        helper.assertValueEqual(StorageKeys.energyPortion(source.type()), 100, "energy portion");
        helper.assertValueEqual(StorageKeys.itemScale(source.type()), 100, "batch and rate scale");
        helper.assertTrue(StorageKeys.portioned(source.type()), "Source counts in portions");
        helper.assertValueEqual(StorageKeys.itemScale(COBBLE.type()), 1, "items are not scaled");
        helper.assertFalse(StorageKeys.portioned(COBBLE.type()), "items count one by one");
        long jar = 10_000;
        // Fixed prices: the test world may run with the energy costs switched off.
        long operation = 2;
        long unit = 1;
        long before = OperationCost.energyCost(false, jar, operation, unit, 1);
        long cost = OperationCost.energyCost(StorageKeys.portioned(source.type()), jar, operation, unit,
                StorageKeys.energyPortion(source.type()));
        helper.assertValueEqual(cost, operation + 100 * unit, "a jar of Source costs 100 units");
        helper.assertValueEqual(before - operation, (cost - operation) * 100, "100 times less than counted per item");
        helper.succeed();
    }

    /**
     * An import port on a Source jar takes all of its 100 Source ; jar and network hold 100 at every look.
     */
    private static void importJar(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        StoredKey<?> source = source(helper);
        ForeignBus.place(helper, ars("source_jar"));
        helper.assertValueEqual(fill(helper, source, 100), 100L, "the jar filled");
        port(helper, PortMode.IMPORT);
        helper.startSequence().thenWaitUntil(() -> {
            long inJar = held(helper, source);
            helper.assertValueEqual(inJar + drive.provider.amount(source), 100L, "nothing made or lost");
            helper.assertValueEqual(inJar, 0L, "the jar is empty");
        }).thenSucceed();
    }

    /**
     * A storage bus on a Source jar: the network sees its Source and takes 1,234 exactly, a take rolled back puts it
     * back, and Source stored goes into the jar before the drive.
     */
    private static void busJar(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        StoredKey<?> source = source(helper);
        ForeignBus.place(helper, ars("source_jar"));
        helper.assertValueEqual(fill(helper, source, 5_000), 5_000L, "the jar filled");
        ForeignBus.bus(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.state(helper, ForeignBus.CONTROLLER).contents().amount(source), 5_000L,
                        "indexed"))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
                    helper.assertValueEqual(ForeignBus.extract(network, source, 1_234), 1_234L, "taken");
                    helper.assertValueEqual(held(helper, source), 3_766L, "left in the jar");
                    try (Transaction transaction = Transaction.openRoot()) {
                        helper.assertValueEqual(network.extract(source, 1_000, transaction), 1_000L, "taken, aborted");
                    }
                    helper.assertValueEqual(held(helper, source), 3_766L, "back in the jar");
                    helper.assertValueEqual(NetworkGameTests.insert(network, source, 567), 567L, "stored");
                    helper.assertValueEqual(held(helper, source), 4_333L, "in the jar");
                    helper.assertValueEqual(drive.provider.amount(source), 0L, "none in the drive");
                    helper.assertValueEqual(network.contents().amount(source), 4_333L, "indexed after the moves");
                }).thenSucceed();
    }

    /**
     * Logic's export through a port into an imbuement chamber, a Source-using machine that takes Source and gives none:
     * what moves within the port's rate (counted like items) is exactly what the machine holds and the network lost.
     */
    private static void exportMachine(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        StoredKey<?> source = source(helper);
        ForeignBus.place(helper, ars("imbuement_chamber"));
        PortBlockEntity port = port(helper, PortMode.EXPORT);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.insert(NetworkGameTests.state(helper, ForeignBus.CONTROLLER), source, 4_000),
                        4_000L, "stored"))
                .thenExecute(() -> {
                    long moved = port.worker().logicMove(source, 800, true, helper.getLevel().getGameTime());
                    helper.assertTrue(moved > 0 && moved <= 800, "moved " + moved);
                    helper.assertValueEqual(held(helper, source), moved, "in the machine");
                    helper.assertValueEqual(drive.provider.amount(source), 4_000L - moved, "left in the network");
                }).thenSucceed();
    }

    private static ResourceLocation ars(String path) {
        return ResourceLocation.fromNamespaceAndPath(SourceCellContent.ARS_NOUVEAU, path);
    }

    private static PortBlockEntity port(GameTestHelper helper, PortMode mode) {
        helper.setBlock(ForeignBus.PORT, PortContent.PORT.get().defaultBlockState()
                .setValue(PortBlock.FACING, Direction.EAST).setValue(PortBlock.MODE, mode));
        return GameTestHelpers.getBlockEntity(helper, ForeignBus.PORT, PortBlockEntity.class);
    }

    /** The target's Source handler, from the bus's side. */
    @SuppressWarnings("unchecked") // the key is of the type the handler is looked up for
    private static <K> TypeHandler<K> handler(GameTestHelper helper, StoredKey<?> key) {
        ResourceType<K> type = (ResourceType<K>) key.type();
        return ResourceBridges.get(type).orElseThrow()
                .cache(helper.getLevel(), helper.absolutePos(ForeignBus.TARGET), Direction.WEST, () -> true, () -> {
                }).handler().orElseThrow(() -> new GameTestAssertException("no Source handler on the target"));
    }

    @SuppressWarnings("unchecked") // as above
    private static <K> long fill(GameTestHelper helper, StoredKey<?> key, long amount) {
        TypeHandler<K> handler = handler(helper, key);
        try (Transaction transaction = Transaction.openRoot()) {
            long moved = handler.insert((K) key.key(), amount, transaction);
            transaction.commit();
            return moved;
        }
    }

    private static <K> long held(GameTestHelper helper, StoredKey<?> key) {
        TypeHandler<K> handler = handler(helper, key);
        return handler.size() == 0 ? 0 : handler.amountAt(0);
    }
}
