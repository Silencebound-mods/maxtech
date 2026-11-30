package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.serialization.Codec;
import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.KindKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceKinds;
import dev.silencebound.maxtech.lib.api.resource.StackKey;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.platform.RegistryHelper;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.controller.module.LedgerBook;
import dev.silencebound.maxtech.storage.controller.recorder.ControllerRecorders;
import dev.silencebound.maxtech.storage.controller.recovery.RecoveryBin;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayUpdate;
import dev.silencebound.maxtech.storage.display.DisplayViewers;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Displays, the recovery bin and the ledger on Lib's kind keys (ADR-0017, KindKey part b2b): settings and rows saved
 * with stack keys load as their kind keys and count as before; a key of a kind no mod registers loads as an unknown
 * resource that counts nothing and saves back unchanged; an energy key counts nothing as a stored item.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class DisplayKindKeyGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final StackKey COBBLE = ItemKey.of(Items.COBBLESTONE);
    private static final StackKey WATER = FluidKey.of(Fluids.WATER);
    private static final String MISSING_KIND = "maxtech_missing:essence";

    private static final RegistryHelper.Registrar<Consumer<GameTestHelper>> FUNCTIONS = Platform.get().registry()
            .registrar(MaxtechStorage.MOD_ID, GameTestRegistries.TEST_FUNCTION);
    private static final List<String> NAMES = new ArrayList<>();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        test("kindkey_display_old_item_settings_count", h -> oldSettingsCount(h, COBBLE, 5));
        test("kindkey_display_old_fluid_settings_count", h -> oldSettingsCount(h, WATER, 1500));
        test("kindkey_display_unknown_kind_counts_nothing", DisplayKindKeyGameTests::unknownKindCountsNothing);
        test("kindkey_display_energy_key_counts_nothing", DisplayKindKeyGameTests::energyKeyCountsNothing);
        test("kindkey_recovery_old_rows_load", DisplayKindKeyGameTests::recoveryOldRowsLoad);
        test("kindkey_ledger_old_book_loads", DisplayKindKeyGameTests::ledgerOldBookLoads);
    }

    private DisplayKindKeyGameTests() {
    }

    private static void test(String name, Consumer<GameTestHelper> function) {
        NAMES.add(name);
        FUNCTIONS.register(name, () -> StorageTestEnvironment.clearing(function));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        // Its own batch: the tests swap the display payload sender like DisplayGameTests.
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("display_kindkey"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(name)),
                            new TestData<>(environment, STRUCTURE, 200, 0, true)));
        }
    }

    /** A saved key of {@link #MISSING_KIND}, as a removed mod's resource would be saved. */
    private static CompoundTag unknownKindKey() {
        CompoundTag key = new CompoundTag();
        key.putString(KindKey.KIND_FIELD, MISSING_KIND);
        key.putString("essence", "maxtech_missing:fire");
        return key;
    }

    /** {@code settings} as saved, with its item replaced by {@code item}. */
    private static CompoundTag savedWithItem(RegistryOps<Tag> ops, DisplaySettings settings, Tag item) {
        CompoundTag saved = (CompoundTag) DisplaySettings.CODEC.encodeStart(ops, settings).getOrThrow();
        saved.put("item", item);
        return saved;
    }

    /**
     * Waits for the first value {@code panel} sends to a viewer of its chunk and checks it: {@code fill} runs on the
     * powered network before the viewer comes.
     */
    private static void firstValue(GameTestHelper helper, DisplayPanelBlockEntity panel, String viewerName,
            Consumer<NetworkState> fill, long expected) {
        ServerPlayer viewer = NetworkGameTests.player(helper.getLevel(), viewerName);
        List<DisplayGameTests.Sent> sent = DisplayGameTests.collect(helper, viewer);
        long chunk = DisplayGameTests.chunk(helper, NetworkGameTests.at(3));
        helper.startSequence().thenWaitUntil(() -> helper
                .assertTrue(panel.worker().isStarted() && panel.network() != null, "the screen is not running"))
                .thenExecute(() -> {
                    fill.accept((NetworkState) panel.network());
                    DisplayViewers.watch(helper.getLevel(), viewer, chunk);
                }).thenWaitUntil(() -> helper.assertTrue(!updates(sent, panel).isEmpty(), "no update yet"))
                .thenExecute(() -> {
                    helper.assertValueEqual(updates(sent, panel).getFirst().value(), expected, "the value shown");
                    DisplayViewers.unwatch(helper.getLevel(), viewer, chunk);
                }).thenSucceed();
    }

    private static List<DisplayUpdate> updates(List<DisplayGameTests.Sent> sent, DisplayPanelBlockEntity panel) {
        List<DisplayUpdate> out = new ArrayList<>();
        for (DisplayGameTests.Sent each : sent) {
            if (each.payload() instanceof DisplayUpdate update && update.pos().equals(panel.getBlockPos())) {
                out.add(update);
            }
        }
        return out;
    }

    /**
     * Item count settings saved before kind keys (their item a stack key) load as the kind key of the same item or
     * fluid, equal to settings made now, and the screen counts it as before.
     */
    private static void oldSettingsCount(GameTestHelper helper, StackKey key, long amount) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        DisplaySettings now = DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ITEM_COUNT).withItem(key);
        CompoundTag old = savedWithItem(ops, now, StackKey.CODEC.encodeStart(ops, key).getOrThrow());
        DisplaySettings loaded = DisplaySettings.CODEC.parse(ops, old).getOrThrow();
        helper.assertValueEqual(loaded.item(), Optional.<KindKey<?>>of(StorageKeys.of(key)), "the loaded key");
        helper.assertValueEqual(loaded, now, "the loaded settings");
        DisplayPanelBlockEntity panel = DisplayGameTests.poweredPanel(helper, loaded);
        firstValue(helper, panel, "kindkey_old_" + key.kind(), network -> NetworkGameTests.insert(network, key, amount),
                amount);
    }

    /**
     * A counted key of a kind no mod registers loads as an unknown resource, saves back unchanged and counts 0 on a
     * network full of other things.
     */
    private static void unknownKindCountsNothing(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CompoundTag saved = savedWithItem(ops, DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ITEM_COUNT),
                unknownKindKey());
        DisplaySettings loaded = DisplaySettings.CODEC.parse(ops, saved).getOrThrow();
        helper.assertTrue(loaded.item().isPresent() && loaded.item().get().isUnknown(), "an unknown resource");
        helper.assertValueEqual(DisplaySettings.CODEC.encodeStart(ops, loaded).getOrThrow(), saved, "saved back");
        DisplayPanelBlockEntity panel = DisplayGameTests.poweredPanel(helper, loaded);
        firstValue(helper, panel, "kindkey_unknown", network -> NetworkGameTests.insert(network, COBBLE, 64), 0);
    }

    /**
     * An item count screen given the energy key counts 0, although the network stores energy: energy shows only through
     * the power sources, never as a stored resource.
     */
    private static void energyKeyCountsNothing(GameTestHelper helper) {
        DisplaySettings settings = DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ITEM_COUNT)
                .withItem(new KindKey<>(ResourceKinds.ENERGY, EnergyKey.INSTANCE));
        DisplayPanelBlockEntity panel = DisplayGameTests.poweredPanel(helper, settings);
        firstValue(helper, panel, "kindkey_energy", network -> {
            helper.assertTrue(network.storedEnergy() > 0, "the network stores no energy");
            NetworkGameTests.insert(network, COBBLE, 64);
        }, 0);
    }

    /**
     * Recovery bin rows saved with stack keys load as their kind keys; a row of a kind no mod registers loads, saves
     * back unchanged and recovers nothing: it stays in the bin.
     */
    private static void recoveryOldRowsLoad(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CompoundTag old = (CompoundTag) RecoveryBin.Row.CODEC
                .encodeStart(ops, new RecoveryBin.Row(0, StorageKeys.of(COBBLE), 5, 7)).getOrThrow();
        old.put("key", StackKey.CODEC.encodeStart(ops, COBBLE).getOrThrow());
        RecoveryBin.Row row = RecoveryBin.Row.CODEC.parse(ops, old).getOrThrow();
        helper.assertValueEqual(row.key(), StorageKeys.of(COBBLE), "the old row's key");
        helper.assertValueEqual(row.amount(), 5L, "the old row's amount");
        CompoundTag unknownTag = old.copy();
        unknownTag.put("key", unknownKindKey());
        RecoveryBin.Row unknown = RecoveryBin.Row.CODEC.parse(ops, unknownTag).getOrThrow();
        helper.assertTrue(unknown.key().isUnknown(), "an unknown resource");
        helper.assertValueEqual(RecoveryBin.Row.CODEC.encodeStart(ops, unknown).getOrThrow(), unknownTag, "saved back");

        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), "kindkey_recovery");
        helper.startSequence()
                .thenWaitUntil(
                        () -> helper.assertTrue(NetworkGameTests.network(helper, controller) != null, "no network"))
                .thenExecute(() -> {
                    NetworkGameTests.power(helper, controller, 100_000);
                    NetworkState network = NetworkGameTests.state(helper, controller);
                    long now = helper.getLevel().getGameTime();
                    RecoveryBin bin = new RecoveryBin();
                    bin.load(List.of(new RecoveryBin.Row(0, unknown.key(), 30, now),
                            new RecoveryBin.Row(0, row.key(), row.amount(), now)));
                    List<RecoveryBin.Row> rows = bin.rows(now);
                    RecoveryBin.Row kept = rows.getLast();
                    helper.assertTrue(kept.key().isUnknown(), "the unknown row is the oldest");
                    helper.assertValueEqual(bin.recover(kept.id(), network, player, now), 0L, "recovered of it");
                    helper.assertValueEqual(bin.rows(now).size(), 2, "rows after trying it");
                    helper.assertValueEqual(bin.recover(rows.getFirst().id(), network, player, now), 5L,
                            "cobblestone recovered");
                    helper.assertValueEqual(network.amount(StorageKeys.of(COBBLE)), 5L, "in the network");
                }).thenSucceed();
    }

    /**
     * A ledger saved with stack keys loads through the controller's save codec with the same day totals under the kind
     * keys; an unknown resource in it saves back unchanged.
     */
    private static void ledgerOldBookLoads(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        UUID player = UUID.randomUUID();
        LedgerBook<StackKey> old = new LedgerBook<>();
        old.record(player, COBBLE, 64, 3, 7, 100);
        old.record(player, COBBLE, -10, 3, 7, 100);
        old.record(LedgerBook.AUTOMATION, WATER, 2000, 3, 7, 100);
        Tag saved = LedgerBook.codec(StackKey.CODEC).encodeStart(ops, old).getOrThrow();
        Codec<LedgerBook<KindKey<?>>> codec = ControllerRecorders.LEDGER_CODEC;
        LedgerBook<KindKey<?>> loaded = codec.parse(ops, saved).getOrThrow();
        long[] cobble = loaded.dayTotals(player, StorageKeys.of(COBBLE), 3);
        helper.assertValueEqual(cobble[0], 64L, "cobblestone in");
        helper.assertValueEqual(cobble[1], 10L, "cobblestone out");
        helper.assertValueEqual(loaded.dayTotals(LedgerBook.AUTOMATION, StorageKeys.of(WATER), 3)[0], 2000L,
                "water in");
        KindKey<?> unknown = KindKey.CODEC.parse(ops, unknownKindKey()).getOrThrow();
        loaded.record(player, unknown, 30, 3, 7, 100);
        Tag again = codec.encodeStart(ops, loaded).getOrThrow();
        LedgerBook<KindKey<?>> reloaded = codec.parse(ops, again).getOrThrow();
        helper.assertValueEqual(reloaded.dayTotals(player, unknown, 3)[0], 30L, "the unknown resource kept");
        // The book saves its rows in hash order, so the unknown key is looked for among the saved keys.
        Tag resaved = codec.encodeStart(ops, reloaded).getOrThrow();
        boolean kept = false;
        for (Tag day : Nbt.getListOrEmpty((CompoundTag) resaved, "days")) {
            kept |= Nbt.getListOrEmpty((CompoundTag) day, "keys").contains(unknownKindKey());
        }
        helper.assertTrue(kept, "the unknown key saved back unchanged: " + resaved);
        helper.succeed();
    }
}
