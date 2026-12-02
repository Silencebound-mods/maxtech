package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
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
import dev.silencebound.maxtech.storage.cell.CellFilter;
import dev.silencebound.maxtech.storage.cell.ResourceGhostItem;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.ChemicalCellContent;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.ChemicalIngredients;
import dev.silencebound.maxtech.storage.port.MatchMode;
import dev.silencebound.maxtech.storage.port.PortBlock;
import dev.silencebound.maxtech.storage.port.PortBlockEntity;
import dev.silencebound.maxtech.storage.port.PortContent;
import dev.silencebound.maxtech.storage.port.PortFilter;
import dev.silencebound.maxtech.storage.port.PortMenu;
import dev.silencebound.maxtech.storage.port.PortMode;
import dev.silencebound.maxtech.storage.port.PortPayloads;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Filters naming keys of any stored kind (Mekanism PR 3b1): a port's ghost slot takes a container item and names what
 * it holds, an export port moves exactly what such an entry names, match modes work per kind, cell filters hold other
 * kinds' entries, and item and fluid filters save as before. The {@code kind_filter_*} tests use
 * {@link ResourceTestContent}'s kinds; the {@code mekanism_filter_*} tests run only with Mekanism
 * ({@code -PwithMekanism=true}): a filled chemical tank names its chemical, an export port fills a tank with exactly
 * the filtered chemical, chemical tags match, and a recipe viewer's chemical becomes a key.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ResourceFilterGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_7x2x3");
    private static final int KEY = 7;
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final List<String> NAMES = new ArrayList<>();
    private static final StoredKey<Integer> TEST_KEY = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
    private static final StoredKey<Integer> OTHER_KEY = new StoredKey<>(ResourceTestContent.SIMULATING, 8);
    /**
     * A port filter saved before other kinds: dirt by tag, a water bucket fuzzy with a keep amount. Items and fluids
     * must keep loading from exactly this, and save back to it.
     */
    private static final String OLD_FILTER = "{filter:{Items:[{Slot:0b,count:1,id:\"minecraft:dirt\"},"
            + "{Slot:1b,count:1,id:\"minecraft:water_bucket\"}]},filter_entries:[{match:\"tag\",slot:0,"
            + "tag:\"minecraft:dirt\"},{keep:2000,match:\"fuzzy\",slot:1}]}";

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        ResourceTestContent.init();
        test("kind_filter_slot_from_container", ResourceFilterGameTests::slotFromContainer);
        test("kind_filter_export_exact", helper -> exportExact(helper, false));
        test("kind_filter_export_exact_lying", helper -> exportExact(helper, true));
        test("kind_filter_export_keep", ResourceFilterGameTests::exportKeep);
        test("kind_filter_modes_per_kind", ResourceFilterGameTests::modesPerKind);
        test("kind_filter_old_saves_unchanged", ResourceFilterGameTests::oldSavesUnchanged);
        test("kind_filter_ghost_saves", ResourceFilterGameTests::ghostSaves);
        test("kind_filter_cell_entries", ResourceFilterGameTests::cellEntries);
        if (ModList.get().isLoaded(ChemicalCellContent.MEKANISM)) {
            test("mekanism_filter_from_tank", ResourceFilterGameTests::mekanismFromTank);
            test("mekanism_filter_export_tank", ResourceFilterGameTests::mekanismExport);
            test("mekanism_filter_tag", ResourceFilterGameTests::mekanismTag);
            test("mekanism_filter_viewer_ingredient", ResourceFilterGameTests::mekanismViewer);
        }
    }

    private ResourceFilterGameTests() {
    }

    private static void test(String name, Consumer<GameTestHelper> function) {
        NAMES.add(name);
        FUNCTIONS.register(name, () -> StorageTestEnvironment.clearing(function));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("kind_filter"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(name)),
                            new TestData<>(environment, STRUCTURE, 300, 0, true)));
        }
    }

    // --- Test kinds -------------------------------------------------------------------------------------------------

    /**
     * A click with a filled container names its key in the slot (a ghost) and leaves the container as it was; the
     * filter then takes that key only, not another key of the kind nor items. An empty container names itself, a
     * shift-clicked filled one its key, and a ghost of a kind that cannot be stored is refused.
     */
    private static void slotFromContainer(GameTestHelper helper) {
        PortBlockEntity port = port(helper, PortMode.EXPORT);
        ServerPlayer player = player(helper);
        PortMenu menu = PortMenu.forPort(1, player.getInventory(), port);
        player.containerMenu = menu;
        ItemStack container = filled(KEY, 100);
        menu.setCarried(container);
        menu.clicked(0, 0, ClickType.PICKUP, player);
        helper.assertValueEqual(ResourceGhostItem.key(port.filter().getItem(0)), TEST_KEY, "the slot names the key");
        ResourceTestContent.Store store = ResourceTestContent.store(container);
        helper.assertValueEqual(store.amount, 100, "the container keeps its own");
        helper.assertValueEqual(store.executes, 0, "the container untouched");
        helper.assertTrue(port.filter().acceptsKey(TEST_KEY), "the key passes");
        helper.assertFalse(port.filter().acceptsKey(OTHER_KEY), "another key of the kind does not");
        helper.assertFalse(port.filter().acceptsKey(StorageKeys.of(ItemKey.of(new ItemStack(Items.DIRT)))),
                "items do not");

        menu.setCarried(new ItemStack(ResourceTestContent.CONTAINER.get()));
        menu.clicked(1, 0, ClickType.PICKUP, player);
        helper.assertTrue(port.filter().getItem(1).is(ResourceTestContent.CONTAINER.get()),
                "an empty container names itself");

        player.getInventory().setItem(0, filled(8, 50));
        menu.quickMoveStack(player, PortMenu.FIRST_CARD_SLOT - 9);
        helper.assertValueEqual(ResourceGhostItem.key(port.filter().getItem(2)), OTHER_KEY,
                "shift-click names the key");

        CompoundTag unknown = new CompoundTag();
        unknown.putString(StoredKey.TYPE_FIELD, "nomod:gone");
        ItemStack ghost = ResourceGhostItem.of(StoredKey.CODEC.parse(CellGameTests.ops(helper), unknown).getOrThrow());
        helper.assertFalse(PortPayloads.ghost(player, menu.containerId, 3, ghost), "an unknown kind refused");
        helper.assertTrue(port.filter().getItem(3).isEmpty(), "slot 3 stays empty");
        helper.assertTrue(PortPayloads.ghost(player, menu.containerId, 3, ResourceGhostItem.of(TEST_KEY)),
                "a viewer's ghost");
        helper.assertValueEqual(ResourceGhostItem.key(port.filter().getItem(3)), TEST_KEY, "slot 3 names the key");
        helper.succeed();
    }

    /**
     * An export port whose filter names the key moves the network's 1,000 of it into the store, exactly what the store
     * took (also when it takes half of what it promised), and none of another key of the kind.
     */
    private static void exportExact(GameTestHelper helper, boolean lies) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, 0, lies);
        PortBlockEntity port = port(helper, PortMode.EXPORT);
        port.filter().setItem(0, ResourceGhostItem.of(TEST_KEY));
        port.filter().setChanged();
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertValueEqual(stored(helper, OTHER_KEY, 1_000), 1_000L, "other key stored");
            helper.assertValueEqual(stored(helper, TEST_KEY, 1_000), 1_000L, "key stored");
        }).thenWaitUntil(() -> {
            helper.assertValueEqual(store.amount + drive.provider.amount(TEST_KEY), 1_000L,
                    "nothing made or lost (store " + store.amount + ")");
            helper.assertValueEqual(store.amount, 1_000, "all of it in the store");
        }).thenExecute(() -> {
            helper.assertValueEqual(store.key, KEY, "the filtered key");
            helper.assertValueEqual(drive.provider.amount(OTHER_KEY), 1_000L, "the other key stays");
        }).thenSucceed();
    }

    /** A keep amount of 300 on the entry: the export stops when the store holds 300; the network keeps the rest. */
    private static void exportKeep(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        ResourceTestContent.Store store = store(helper, 0, false);
        PortBlockEntity port = port(helper, PortMode.EXPORT);
        port.filter().setItem(0, ResourceGhostItem.of(TEST_KEY));
        port.filter().setKeep(0, 300);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(stored(helper, TEST_KEY, 1_000), 1_000L, "stored"))
                .thenWaitUntil(() -> helper.assertValueEqual(store.amount, 300, "kept 300")).thenIdle(40)
                .thenExecute(() -> {
                    helper.assertValueEqual(store.amount, 300, "still 300");
                    helper.assertValueEqual(drive.provider.amount(TEST_KEY), 700L, "the rest in the network");
                }).thenSucceed();
    }

    /**
     * Match modes for another kind: by mod, every key of the kind from the same namespace (never another kind's); fuzzy
     * the key itself, since the kind has no components; a tag the kind cannot have makes the entry exact.
     */
    private static void modesPerKind(GameTestHelper helper) {
        PortBlockEntity port = port(helper, PortMode.IMPORT);
        PortFilter filter = port.filter();
        filter.setItem(0, ResourceGhostItem.of(TEST_KEY));
        filter.setChanged();
        filter.setMatch(0, MatchMode.MOD, null);
        helper.assertTrue(filter.acceptsKey(OTHER_KEY), "mod: another key of the kind");
        helper.assertFalse(filter.acceptsKey(new StoredKey<>(ResourceTestContent.EXECUTE_ONLY, KEY)),
                "mod: never another kind");
        filter.setMatch(0, MatchMode.FUZZY, null);
        helper.assertTrue(filter.acceptsKey(TEST_KEY), "fuzzy: the key");
        helper.assertFalse(filter.acceptsKey(OTHER_KEY), "fuzzy: not another key");
        filter.setMatch(0, MatchMode.TAG, ResourceLocation.withDefaultNamespace("dirt"));
        helper.assertValueEqual(filter.mode(0), MatchMode.EXACT, "no tags: exact");
        helper.assertTrue(PortFilter.tagOptions(filter.getItem(0)).isEmpty(), "no tag options");
        helper.succeed();
    }

    /**
     * An item and fluid filter saved before other kinds loads as it was (dirt by tag, a water bucket fuzzy keeping
     * 2,000) and saves back to the same tags.
     */
    private static void oldSavesUnchanged(GameTestHelper helper) {
        PortBlockEntity port = port(helper, PortMode.EXPORT);
        CompoundTag old = parse(OLD_FILTER);
        PortBlockEntity loaded = new PortBlockEntity(port.getBlockPos(), port.getBlockState());
        loaded.loadCustomOnly(old, helper.getLevel().registryAccess());
        PortFilter filter = loaded.filter();
        helper.assertTrue(filter.getItem(0).is(Items.DIRT), "dirt in slot 0");
        helper.assertValueEqual(filter.mode(0), MatchMode.TAG, "slot 0 by tag");
        helper.assertTrue(filter.getItem(1).is(Items.WATER_BUCKET), "the bucket in slot 1");
        helper.assertValueEqual(filter.mode(1), MatchMode.FUZZY, "slot 1 fuzzy");
        helper.assertValueEqual(filter.keep(1), 2_000, "slot 1 keeps 2,000");
        helper.assertTrue(filter.acceptsKey(StorageKeys.of(FluidKey.of(Fluids.WATER))), "water passes");
        helper.assertFalse(filter.acceptsKey(TEST_KEY), "another kind does not");
        CompoundTag saved = loaded.saveCustomOnly(helper.getLevel().registryAccess());
        for (String name : List.of("filter", "filter_entries")) {
            helper.assertValueEqual(saved.get(name), old.get(name), name + " saves back unchanged");
        }
        helper.succeed();
    }

    /**
     * A ghost saves through the stored key codec and loads back to the same key with its mode; one of a kind no loaded
     * mod has (Mekanism removed) loads as a ghost that matches nothing but keeps the filter from being blank, and saves
     * back unchanged.
     */
    private static void ghostSaves(GameTestHelper helper) {
        PortBlockEntity port = port(helper, PortMode.IMPORT);
        port.filter().setItem(2, ResourceGhostItem.of(TEST_KEY));
        port.filter().setMatch(2, MatchMode.MOD, null);
        CompoundTag saved = port.saveCustomOnly(helper.getLevel().registryAccess());
        String text = saved.toString();
        helper.assertTrue(text.contains("maxtech_storage:ghost_key") && text.contains("test_port_simulating"),
                "saved as a stored key: " + text);
        PortBlockEntity loaded = new PortBlockEntity(port.getBlockPos(), port.getBlockState());
        loaded.loadCustomOnly(saved, helper.getLevel().registryAccess());
        helper.assertValueEqual(ResourceGhostItem.key(loaded.filter().getItem(2)), TEST_KEY, "loaded key");
        helper.assertValueEqual(loaded.filter().mode(2), MatchMode.MOD, "loaded mode");
        helper.assertTrue(loaded.filter().acceptsKey(OTHER_KEY), "loaded filter matches by mod");

        CompoundTag gone = parse(text.replace(ResourceTestContent.SIMULATING.id().toString(), "nomod:gone"));
        PortBlockEntity orphan = new PortBlockEntity(port.getBlockPos(), port.getBlockState());
        orphan.loadCustomOnly(gone, helper.getLevel().registryAccess());
        StoredKey<?> unknown = ResourceGhostItem.key(orphan.filter().getItem(2));
        helper.assertTrue(unknown != null && unknown.isUnknown(), "an unknown kind's ghost stays");
        helper.assertFalse(orphan.filter().isBlank(), "the filter is not blank");
        helper.assertFalse(orphan.filter().acceptsKey(TEST_KEY), "it matches nothing");
        helper.assertFalse(orphan.filter().acceptsKey(StorageKeys.of(ItemKey.of(new ItemStack(Items.DIRT)))),
                "not even items");
        helper.assertValueEqual(orphan.saveCustomOnly(helper.getLevel().registryAccess()).get("filter"),
                gone.get("filter"), "saved back unchanged");
        helper.succeed();
    }

    /**
     * A cell filter holds an entry of another kind (kept aside before) and matches only that key; item and fluid
     * entries save as before.
     */
    private static void cellEntries(GameTestHelper helper) {
        CellFilter filter = new CellFilter(List.of(CellFilter.Entry.of(TEST_KEY),
                CellFilter.Entry.of(StorageKeys.of(ItemKey.of(new ItemStack(Items.DIRT)))),
                new CellFilter.Entry(StorageKeys.of(FluidKey.of(Fluids.WATER)),
                        Optional.of(ResourceLocation.withDefaultNamespace("water")))),
                false);
        Tag saved = CellFilter.CODEC.encodeStart(CellGameTests.ops(helper), filter).getOrThrow();
        CellFilter loaded = CellFilter.CODEC.parse(CellGameTests.ops(helper), saved).getOrThrow();
        helper.assertValueEqual(loaded.entries().size(), 3, "all three entries load");
        helper.assertTrue(loaded.kept().isEmpty(), "none kept aside");
        CellFilter.Matcher matcher = loaded.matcher();
        helper.assertTrue(matcher.accepts(TEST_KEY), "the key");
        helper.assertFalse(matcher.accepts(OTHER_KEY), "not another key of the kind");
        helper.assertTrue(matcher.accepts(StorageKeys.of(FluidKey.of(Fluids.WATER))), "water by tag");
        CellFilter items = new CellFilter(filter.entries().subList(1, 3), false);
        helper.assertValueEqual(CellFilter.CODEC.encodeStart(CellGameTests.ops(helper), items).getOrThrow(),
                parse("{entries:[{key:{id:\"minecraft:dirt\",kind:\"maxtech_lib:item\"}},{key:{id:\"minecraft:water\","
                        + "kind:\"maxtech_lib:fluid\"},tag:\"minecraft:water\"}]}"),
                "items and fluids save as before");
        helper.succeed();
    }

    // --- Mekanism ---------------------------------------------------------------------------------------------------

    /**
     * A click with a basic chemical tank holding hydrogen names hydrogen, as a filled bucket names its fluid; the tank
     * keeps its hydrogen, and a stack of two such tanks names hydrogen too.
     */
    private static void mekanismFromTank(GameTestHelper helper) {
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        StoredKey<?> oxygen = PortResourceGameTests.chemical(helper, "mekanism:oxygen");
        PortBlockEntity port = port(helper, PortMode.EXPORT);
        ServerPlayer player = player(helper);
        PortMenu menu = PortMenu.forPort(1, player.getInventory(), port);
        player.containerMenu = menu;
        ItemStack tank = tank(helper, hydrogen, 1_000, 1);
        menu.setCarried(tank);
        menu.clicked(0, 0, ClickType.PICKUP, player);
        helper.assertValueEqual(ResourceGhostItem.key(port.filter().getItem(0)), hydrogen, "hydrogen named");
        helper.assertValueEqual(held(tank, hydrogen), 1_000L, "the tank keeps its hydrogen");
        helper.assertTrue(port.filter().acceptsKey(hydrogen), "hydrogen passes");
        helper.assertFalse(port.filter().acceptsKey(oxygen), "oxygen does not");
        ItemStack tanks = tank.copyWithCount(2);
        menu.setCarried(tanks);
        menu.clicked(1, 0, ClickType.PICKUP, player);
        helper.assertValueEqual(ResourceGhostItem.key(port.filter().getItem(1)), hydrogen,
                "a stack names hydrogen too");
        helper.assertValueEqual(tanks.getCount(), 2, "both tanks on the cursor");
        helper.assertValueEqual(held(tanks.copyWithCount(1), hydrogen), 1_000L, "and they keep theirs");
        helper.succeed();
    }

    /**
     * An export port whose filter names hydrogen fills a basic chemical tank's input face with all 2,000 mB of the
     * network's hydrogen, exactly, and moves none of its oxygen.
     */
    private static void mekanismExport(GameTestHelper helper) {
        TestStorage.TestDevice drive = ForeignBus.network(helper);
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        StoredKey<?> oxygen = PortResourceGameTests.chemical(helper, "mekanism:oxygen");
        PortResourceGameTests.tank(helper, Direction.NORTH);
        PortBlockEntity port = port(helper, PortMode.EXPORT);
        port.filter().setItem(0, ResourceGhostItem.of(hydrogen));
        port.filter().setChanged();
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertValueEqual(stored(helper, oxygen, 1_000), 1_000L, "oxygen stored");
            helper.assertValueEqual(stored(helper, hydrogen, 2_000), 2_000L, "hydrogen stored");
        }).thenWaitUntil(() -> {
            long inTank = PortResourceGameTests.held(helper, hydrogen, Direction.WEST);
            helper.assertValueEqual(inTank + drive.provider.amount(hydrogen), 2_000L, "nothing made or lost");
            helper.assertValueEqual(inTank, 2_000L, "all in the tank");
        }).thenExecute(() -> {
            helper.assertValueEqual(drive.provider.amount(oxygen), 1_000L, "the oxygen stays");
            helper.assertValueEqual(PortResourceGameTests.held(helper, oxygen, Direction.WEST), 0L, "no oxygen moved");
        }).thenSucceed();
    }

    /**
     * Chemical tags as match modes: hydrogen's tags include {@code mekanism:gaseous}, which then takes oxygen but not
     * carbon (an infuse type), in a port filter and in a cell filter.
     */
    private static void mekanismTag(GameTestHelper helper) {
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        StoredKey<?> oxygen = PortResourceGameTests.chemical(helper, "mekanism:oxygen");
        StoredKey<?> carbon = PortResourceGameTests.chemical(helper, "mekanism:carbon");
        ResourceLocation gaseous = ResourceLocation.fromNamespaceAndPath("mekanism", "gaseous");
        PortBlockEntity port = port(helper, PortMode.IMPORT);
        PortFilter filter = port.filter();
        filter.setItem(0, ResourceGhostItem.of(hydrogen));
        filter.setChanged();
        helper.assertTrue(PortFilter.tagOptions(filter.getItem(0)).contains(gaseous), "gaseous is an option");
        helper.assertFalse(filter.acceptsKey(oxygen), "exact: not oxygen");
        filter.setMatch(0, MatchMode.TAG, gaseous);
        helper.assertValueEqual(filter.mode(0), MatchMode.TAG, "by tag");
        helper.assertTrue(filter.acceptsKey(oxygen), "tag: oxygen");
        helper.assertFalse(filter.acceptsKey(carbon), "tag: not carbon");
        filter.setMatch(0, MatchMode.MOD, null);
        helper.assertTrue(filter.acceptsKey(carbon), "mod: carbon is Mekanism's");

        CellFilter.Matcher cell = new CellFilter(List.of(new CellFilter.Entry(hydrogen, Optional.of(gaseous))), false)
                .matcher();
        helper.assertTrue(cell.accepts(oxygen), "cell tag: oxygen");
        helper.assertFalse(cell.accepts(carbon), "cell tag: not carbon");
        helper.succeed();
    }

    /** A recipe viewer's chemical (EMI keys its stacks by the chemical) becomes the chemical kind's key. */
    private static void mekanismViewer(GameTestHelper helper) {
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        helper.assertValueEqual(ChemicalIngredients.key(hydrogen.key()), hydrogen, "the chemical");
        helper.assertTrue(ChemicalIngredients.key(new ItemStack(Items.DIRT)) == null, "not an item");
        helper.succeed();
    }

    // --- Helpers ----------------------------------------------------------------------------------------------------

    /** A container of the simulating kind holding {@code amount} of {@code key}. */
    private static ItemStack filled(int key, int amount) {
        ItemStack container = new ItemStack(ResourceTestContent.CONTAINER.get());
        ResourceTestContent.Store store = ResourceTestContent.store(container);
        store.key = key;
        store.amount = amount;
        return container;
    }

    /** The store at the target as the simulating kind's handler, holding {@code amount} of {@link #KEY}. */
    private static ResourceTestContent.Store store(GameTestHelper helper, int amount, boolean lies) {
        helper.setBlock(ForeignBus.TARGET, ResourceTestContent.STORE.get());
        ResourceTestContent.Store store = GameTestHelpers.getBlockEntity(helper, ForeignBus.TARGET,
                ResourceTestContent.StoreEntity.class).store;
        store.key = KEY;
        store.amount = amount;
        store.lies = lies;
        return store;
    }

    private static PortBlockEntity port(GameTestHelper helper, PortMode mode) {
        helper.setBlock(ForeignBus.PORT, PortContent.PORT.get().defaultBlockState()
                .setValue(PortBlock.FACING, Direction.EAST).setValue(PortBlock.MODE, mode));
        return GameTestHelpers.getBlockEntity(helper, ForeignBus.PORT, PortBlockEntity.class);
    }

    @SuppressWarnings("removal") // makeMockServerPlayerInLevel is the way to put a player on the player list
    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = GameTestHelpers.makeMockServerPlayerInLevel(helper);
        BlockPos near = helper.absolutePos(ForeignBus.PORT.west());
        player.moveTo(near.getX() + 0.5, near.getY(), near.getZ() + 0.5);
        return player;
    }

    /** Stores {@code amount} of {@code key} in the test network; -1 before it formed. */
    private static long stored(GameTestHelper helper, StoredKey<?> key, long amount) {
        return NetworkGameTests.insert(NetworkGameTests.state(helper, ForeignBus.CONTROLLER), key, amount);
    }

    private static CompoundTag parse(String text) {
        try {
            return TagParser.parseTag(text);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    /** A basic chemical tank stack of {@code count} holding {@code amount} of {@code key}. */
    @SuppressWarnings("unchecked") // the key is of the kind the handler is looked up for
    private static <K> ItemStack tank(GameTestHelper helper, StoredKey<?> key, long amount, int count) {
        ItemStack tank = new ItemStack(
                BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("mekanism", "basic_chemical_tank")));
        TypeHandler<K> handler = ResourceBridges.get((ResourceType<K>) key.type()).orElseThrow().item(tank)
                .orElseThrow();
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(handler.insert((K) key.key(), amount, transaction), amount, "the tank filled");
            transaction.commit();
        }
        return tank.copyWithCount(count);
    }

    /** What the tank stack (of one) holds of {@code key}. */
    @SuppressWarnings("unchecked") // as above
    private static <K> long held(ItemStack tank, StoredKey<?> key) {
        TypeHandler<K> handler = ResourceBridges.get((ResourceType<K>) key.type()).orElseThrow().item(tank)
                .orElseThrow();
        long total = 0;
        for (int i = 0; i < handler.size(); i++) {
            if (handler.resourceAt(i).filter(key.key()::equals).isPresent()) {
                total += handler.amountAt(i);
            }
        }
        return total;
    }
}
