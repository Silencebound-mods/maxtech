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
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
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
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.cell.CellInventory;
import dev.silencebound.maxtech.storage.cell.CellStorage;
import dev.silencebound.maxtech.storage.cell.CellType;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.neoforge.compat.thaumaturge.EssentiaCellContent;
import dev.silencebound.maxtech.storage.port.PortBlock;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.storage.storageblock.StorageBlockContent;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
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
 * Essentia cells and Thaumaturge's essentia through ports and storage buses. {@code essentia_cell_without_thaumaturge}
 * runs in every suite without Thaumaturge: the essentia type exists and takes nothing. The {@code thaumaturge_*} tests
 * run only with Thaumaturge ({@code -PwithThaumaturge=true}): the type's saved and sent form, essentia cells storing,
 * refusing and rolling back, the universal cell's rate, and essentia moving exactly between the network and a real jar
 * below a bus or port (jars connect through their top only); a jar of another aspect and a void jar are never stored
 * into. No test names a Thaumaturge class.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ThaumaturgeEssentiaGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_16x12x16");
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final StoredKey<FluidKey> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));
    private static final long CELL_BYTES = 1_024;
    /**
     * The jar, below the bus or port, which faces down into its top; the port's back links up to a cable over it, which
     * runs to {@link ForeignBus}'s network.
     */
    private static final BlockPos JAR = ForeignBus.PORT.below();
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final List<String> NAMES = new ArrayList<>();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        if (ModList.get().isLoaded(EssentiaCellContent.THAUMATURGE)) {
            test("thaumaturge_essentia_codecs", ThaumaturgeEssentiaGameTests::codecs);
            test("thaumaturge_essentia_cell", ThaumaturgeEssentiaGameTests::cell);
            test("thaumaturge_essentia_universal_cell", ThaumaturgeEssentiaGameTests::universalCell);
            test("thaumaturge_port_import_jar", ThaumaturgeEssentiaGameTests::importJar);
            test("thaumaturge_port_bus_jar", ThaumaturgeEssentiaGameTests::busJar);
            test("thaumaturge_port_bus_void_jar", ThaumaturgeEssentiaGameTests::busVoidJar);
        } else {
            test("essentia_cell_without_thaumaturge", ThaumaturgeEssentiaGameTests::withoutThaumaturge);
        }
    }

    private ThaumaturgeEssentiaGameTests() {
    }

    private static void test(String name, Consumer<GameTestHelper> function) {
        NAMES.add(name);
        FUNCTIONS.register(name, () -> StorageTestEnvironment.clearing(function));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("thaumaturge_essentia"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(name)),
                            new TestData<>(environment, STRUCTURE, 200, 0, true)));
        }
    }

    private static CompoundTag aspectTag(String path) {
        CompoundTag tag = new CompoundTag();
        tag.putString(StoredKey.TYPE_FIELD, EssentiaCellContent.KIND.toString());
        tag.putString("id", EssentiaCellContent.THAUMATURGE + ":" + path);
        return tag;
    }

    /** The essentia key of the aspect {@code thaumaturge:<path>}, from its saved form. */
    private static StoredKey<?> aspect(GameTestHelper helper, String path) {
        StoredKey<?> key = StoredKey.CODEC.parse(CellGameTests.ops(helper), aspectTag(path)).getOrThrow();
        helper.assertFalse(key.isUnknown(), path + " loads as essentia");
        return key;
    }

    private static CellType essentiaType() {
        return EssentiaCellContent.TYPE.get();
    }

    private static CellInventory mount(CellStorage storage, CellType type) {
        CellInventory cell = storage.mount(storage.newId(), type, CELL_BYTES, () -> {
        });
        if (cell == null) {
            throw new GameTestAssertException("cell not mounted");
        }
        return cell;
    }

    /** Without Thaumaturge the essentia type and its chip exist, so worlds keep their cells, and take nothing. */
    private static void withoutThaumaturge(GameTestHelper helper) {
        helper.assertTrue(ResourceTypes.byId(EssentiaCellContent.KIND).isEmpty(), "no essentia type");
        helper.assertValueEqual(essentiaType().kind(), UnknownResource.TYPE, "the essentia cell's type");
        helper.assertFalse(essentiaType().accepts(COBBLE), "cobblestone accepted");
        helper.assertFalse(essentiaType().accepts(WATER), "water accepted");
        helper.assertValueEqual(EssentiaCellContent.ESSENTIA_CONTROLLER_CHIP.get().type(),
                EssentiaCellContent.TYPE.id(), "the chip's type");
        helper.succeed();
    }

    /**
     * Essentia saves as its aspect's id and reads back as the same key, sent and received the same; an aspect no
     * datapack has is refused.
     */
    private static void codecs(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        ResourceType<?> type = ResourceTypes.byId(EssentiaCellContent.KIND).orElseThrow();
        StoredKey<?> aer = aspect(helper, "aer");
        StoredKey<?> ignis = aspect(helper, "ignis");
        helper.assertValueEqual(aer.type(), type, "aer's type");
        helper.assertValueEqual(essentiaType().kind(), type, "the essentia cell's type");
        helper.assertValueEqual(aspect(helper, "aer"), aer, "aer read twice is one key");
        helper.assertFalse(aer.equals(ignis), "aer is not ignis");
        helper.assertValueEqual(StoredKey.CODEC.encodeStart(ops, aer).getOrThrow(), aspectTag("aer"), "saved form");
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                helper.getLevel().registryAccess());
        StoredKey.CLIENTBOUND_STREAM_CODEC.encode(buffer, aer);
        StoredKey.SERVERBOUND_STREAM_CODEC.encode(buffer, ignis);
        helper.assertValueEqual(StoredKey.CLIENTBOUND_STREAM_CODEC.decode(buffer), aer, "aer sent");
        helper.assertValueEqual(StoredKey.SERVERBOUND_STREAM_CODEC.decode(buffer), ignis, "ignis sent");
        helper.assertValueEqual(buffer.readableBytes(), 0, "nothing left over");
        helper.assertTrue(StoredKey.CODEC.parse(ops, aspectTag("phlogiston")).isError(), "an unknown aspect");
        helper.succeed();
    }

    /**
     * An essentia cell holds essentia of any aspect only, one essentia to a byte past each aspect's 8, refuses what
     * does not fit, rolls back an aborted move, and a save and load gives back what it held.
     */
    private static void cell(GameTestHelper helper) {
        StoredKey<?> aer = aspect(helper, "aer");
        StoredKey<?> ignis = aspect(helper, "ignis");
        CellStorage storage = new CellStorage();
        CellInventory cell = mount(storage, essentiaType());
        helper.assertValueEqual(CellGameTests.insert(cell, COBBLE, 1), 0L, "cobblestone into an essentia cell");
        helper.assertValueEqual(CellGameTests.insert(cell, WATER, 1_000), 0L, "water into an essentia cell");
        helper.assertValueEqual(CellGameTests.insert(cell, aer, 100), 100L, "aer");
        helper.assertValueEqual(CellGameTests.insert(cell, ignis, 50), 50L, "ignis");
        helper.assertValueEqual(cell.usedBytes(), 8L + 100L + 8L + 50L, "a byte per essentia");
        helper.assertValueEqual(CellGameTests.insert(cell, aer, Long.MAX_VALUE / 2), 1_024L - 166L, "aer that fits");
        helper.assertValueEqual(CellGameTests.insert(cell, ignis, 1), 0L, "a full cell takes no more");
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(cell.extract(ignis, 80, transaction), 50L, "only what is held");
        }
        helper.assertValueEqual(cell.amount(ignis), 50L, "ignis after the abort");
        helper.assertValueEqual(cell.usedBytes(), CELL_BYTES, "bytes after the abort");
        CellInventory items = mount(storage, CellContent.ITEM_TYPE.get());
        helper.assertValueEqual(CellGameTests.insert(items, aer, 10), 0L, "essentia into an item cell");

        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        Codec<CellStorage> codec = CellStorage.TYPE.codec();
        CompoundTag saved = (CompoundTag) codec.encodeStart(ops, storage).getOrThrow();
        CellStorage loaded = codec.parse(ops, saved).getOrThrow();
        helper.assertValueEqual(codec.encodeStart(ops, loaded).getOrThrow(), saved, "save, load, save");
        helper.assertValueEqual(CellGameTests.extract(cell, ignis, Long.MAX_VALUE), 50L, "all ignis back");
        helper.succeed();
    }

    /** The universal cell takes essentia next to items, at the essentia cell's rate. */
    private static void universalCell(GameTestHelper helper) {
        StoredKey<?> aer = aspect(helper, "aer");
        CellType universal = StorageBlockContent.UNIVERSAL.get();
        helper.assertTrue(universal.accepts(aer), "aer refused");
        helper.assertValueEqual(universal.unitsPerByte(aer.type()), 1L, "essentia per byte");
        CellInventory cell = mount(new CellStorage(), universal);
        helper.assertValueEqual(CellGameTests.insert(cell, COBBLE, 100), 100L, "cobblestone");
        helper.assertValueEqual(CellGameTests.insert(cell, aer, 30), 30L, "aer");
        helper.assertValueEqual(cell.usedBytes(), 21L + 38L, "bytes of both types");
        helper.succeed();
    }

    /** An import port on a jar's top takes all of its 100 aer; jar and network hold 100 at every look. */
    private static void importJar(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        StoredKey<?> aer = aspect(helper, "aer");
        jar(helper, "jar_normal");
        helper.assertValueEqual(fill(helper, aer, 100), 100L, "the jar filled");
        port(helper, PortMode.IMPORT);
        helper.startSequence().thenWaitUntil(() -> {
            long inJar = held(helper, aer);
            helper.assertValueEqual(inJar + drive.provider.amount(aer), 100L, "nothing made or lost");
            helper.assertValueEqual(inJar, 0L, "the jar is empty");
        }).thenSucceed();
    }

    /**
     * A storage bus on a jar of aer: the network sees it and takes 50 exactly, a take rolled back puts it back, aer
     * stored goes into the jar, and ignis, which the jar must not take, to the drive.
     */
    private static void busJar(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        StoredKey<?> aer = aspect(helper, "aer");
        StoredKey<?> ignis = aspect(helper, "ignis");
        jar(helper, "jar_normal");
        helper.assertValueEqual(fill(helper, aer, 200), 200L, "the jar filled");
        port(helper, PortMode.STORAGE).setPriority(10);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(
                        NetworkGameTests.state(helper, ForeignBus.CONTROLLER).contents().amount(aer), 200L, "indexed"))
                .thenExecute(() -> {
                    NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
                    helper.assertValueEqual(ForeignBus.extract(network, aer, 50), 50L, "taken");
                    helper.assertValueEqual(held(helper, aer), 150L, "left in the jar");
                    try (Transaction transaction = Transaction.openRoot()) {
                        helper.assertValueEqual(network.extract(aer, 40, transaction), 40L, "taken, aborted");
                    }
                    helper.assertValueEqual(held(helper, aer), 150L, "back in the jar");
                    helper.assertValueEqual(NetworkGameTests.insert(network, aer, 30), 30L, "aer stored");
                    helper.assertValueEqual(held(helper, aer), 180L, "aer in the jar");
                    helper.assertValueEqual(NetworkGameTests.insert(network, ignis, 20), 20L, "ignis stored");
                    helper.assertValueEqual(held(helper, ignis), 0L, "no ignis in the jar");
                    helper.assertValueEqual(drive.provider.amount(ignis), 20L, "ignis in the drive");
                    helper.assertValueEqual(drive.provider.amount(aer), 0L, "no aer in the drive");
                }).thenSucceed();
    }

    /**
     * A storage bus on a void jar stores nothing into it: what the network stores goes to the drive, none voided.
     * (Lib's {@code kind_conformance_thaumaturge_void_jar} checks that the bridge itself refuses void jars.)
     */
    private static void busVoidJar(GameTestHelper helper) {
        TestStorage.TestDevice drive = network(helper);
        StoredKey<?> aer = aspect(helper, "aer");
        jar(helper, "jar_void");
        port(helper, PortMode.STORAGE).setPriority(10);
        helper.startSequence().thenIdle(20).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, ForeignBus.CONTROLLER);
            helper.assertValueEqual(NetworkGameTests.insert(network, aer, 40), 40L, "stored");
            helper.assertValueEqual(drive.provider.amount(aer), 40L, "all in the drive");
            helper.assertValueEqual(held(helper, aer), 0L, "nothing in the void jar");
        }).thenSucceed();
    }

    /** {@link ForeignBus#network} with the cable led up and over the port's place. */
    private static TestStorage.TestDevice network(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        for (BlockPos cable : new BlockPos[]{new BlockPos(2, 2, 1), ForeignBus.PORT.above()}) {
            ConduitBlock.placeConduit(helper.getLevel(), helper.absolutePos(cable),
                    CableContent.STORAGE_CABLE_TIER_1.type().get(), null);
        }
        return drive;
    }

    private static void jar(GameTestHelper helper, String path) {
        helper.setBlock(JAR, BuiltInRegistries.BLOCK
                .get(ResourceLocation.fromNamespaceAndPath(EssentiaCellContent.THAUMATURGE, path)));
    }

    /** A bus or port above the jar, facing down into its top. */
    private static PortBlockEntity port(GameTestHelper helper, PortMode mode) {
        helper.setBlock(ForeignBus.PORT, PortContent.PORT.get().defaultBlockState()
                .setValue(PortBlock.FACING, Direction.DOWN).setValue(PortBlock.MODE, mode));
        return GameTestHelpers.getBlockEntity(helper, ForeignBus.PORT, PortBlockEntity.class);
    }

    /** The jar's essentia handler, from its top. */
    @SuppressWarnings("unchecked") // the key is of the type the handler is looked up for
    private static <K> TypeHandler<K> handler(GameTestHelper helper, StoredKey<?> key) {
        ResourceType<K> type = (ResourceType<K>) key.type();
        return ResourceBridges.get(type).orElseThrow()
                .cache(helper.getLevel(), helper.absolutePos(JAR), Direction.UP, () -> true, () -> {
                }).handler().orElseThrow(() -> new GameTestAssertException("no essentia handler on the jar"));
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
        long total = 0;
        for (int i = 0; i < handler.size(); i++) {
            if (handler.resourceAt(i).filter(key.key()::equals).isPresent()) {
                total += handler.amountAt(i);
            }
        }
        return total;
    }
}
