package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.EnergyKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.ResourceBridges;
import dev.silencebound.maxtech.lib.neoforge.api.transfer.TypeHandler;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJob;
import dev.silencebound.maxtech.storage.crafting.job.CraftingJobs;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternItem;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.provider.LockMode;
import dev.silencebound.maxtech.storage.crafting.provider.PatternProviderBlock;
import dev.silencebound.maxtech.storage.crafting.provider.PatternProviderBlockEntity;
import dev.silencebound.maxtech.storage.crafting.provider.ProviderContent;
import dev.silencebound.maxtech.storage.crafting.provider.StuckReason;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternDraft;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternEncoder;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternPanel;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.ChemicalCellContent;
import dev.silencebound.maxtech.storage.network.NetworkState;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jspecify.annotations.Nullable;

/**
 * Pattern providers with stored kinds other than items and fluids, through the kinds' bridges. The
 * {@code provider_kind_*} tests run in every suite on {@link ResourceTestContent}'s store as the machine: a batch goes
 * in and its output comes out exactly; a store that has no room, or only executes, refuses the batch and keeps nothing;
 * a store that takes less than it promised never makes or loses any (what it gave back or kept plus what went into the
 * network is the whole batch). {@code mekanism_provider_*} runs only with Mekanism ({@code -PwithMekanism=true}): a
 * crafting job makes hydrogen chloride from hydrogen and chlorine in a real chemical infuser. A powered controller at x
 * = 1, a test storage device at x = 2, the provider at x = 3 facing east and its machine at x = 4.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ProviderResourceGameTests {
    private static final String[] NAMES = {"provider_kind_push_and_pull", "provider_kind_refused_full",
            "provider_kind_refused_execute_only", "provider_kind_short_undone", "provider_kind_short_kept",
            "pattern_kind_draft_and_ghost", "provider_kind_execute_only_pull_waits", "provider_kind_output_blocked",
            "provider_kind_mixed_short_kept", "provider_kind_mixed_short_undone", "provider_kind_short_then_locked"};
    private static final String MEKANISM = "mekanism_provider_infuser_job";
    private static final String MEKANISM_TANK = "mekanism_pattern_tank_sets_chemical";
    private static final int KEY = 7;
    private static final int PRODUCT = 8;
    private static final BlockPos MACHINE = NetworkGameTests.at(4);

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        ResourceTestContent.init();
        register(NAMES[0], ProviderResourceGameTests::pushAndPull);
        register(NAMES[1], helper -> refused(helper, false));
        register(NAMES[2], helper -> refused(helper, true));
        register(NAMES[3], helper -> shortInsert(helper, false));
        register(NAMES[4], helper -> shortInsert(helper, true));
        register(NAMES[5], ProviderResourceGameTests::draftAndGhost);
        register(NAMES[6], ProviderResourceGameTests::executeOnlyPullWaits);
        register(NAMES[7], ProviderResourceGameTests::outputBlocked);
        register(NAMES[8], ProviderResourceGameTests::mixedShortKept);
        register(NAMES[9], ProviderResourceGameTests::mixedShortUndone);
        register(NAMES[10], ProviderResourceGameTests::shortThenLocked);
        if (ModList.get().isLoaded(ChemicalCellContent.MEKANISM)) {
            register(MEKANISM, ProviderResourceGameTests::mekanismInfuser);
            register(MEKANISM_TANK, ProviderResourceGameTests::mekanismTank);
        }
    }

    private ProviderResourceGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("provider_kind"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 300);
        }
        if (ModList.get().isLoaded(ChemicalCellContent.MEKANISM)) {
            StorageTests.test(event, environment, MEKANISM, MaxtechStorage.id("empty_16x12x16"), 900);
            StorageTests.test(event, environment, MEKANISM_TANK, MaxtechStorage.id("empty_16x12x16"), 100);
        }
    }

    private static PatternInput in(StoredKey<?> key, long amount, Optional<Direction> face) {
        return new PatternInput(new PatternIngredient.Exact(key), amount, face, false);
    }

    private static CraftingPattern processing(List<PatternInput> inputs, StoredKey<?> output, long amount) {
        return new CraftingPattern(CraftingPattern.Kind.PROCESSING, inputs,
                List.of(new PatternOutput(output, amount, 1f)), Optional.empty(), Optional.empty());
    }

    private static Object2LongOpenHashMap<StoredKey<?>> inputs(StoredKey<?> key, long amount) {
        Object2LongOpenHashMap<StoredKey<?>> map = new Object2LongOpenHashMap<>();
        map.put(key, amount);
        return map;
    }

    /** Controller, storage device and a provider at x = 3 facing east holding {@code patterns}. */
    private static PatternProviderBlockEntity provider(GameTestHelper helper, List<CraftingPattern> patterns) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        BlockPos pos = NetworkGameTests.at(3);
        helper.setBlock(pos, ProviderContent.PROVIDER.get().defaultBlockState().setValue(PatternProviderBlock.FACING,
                Direction.EAST));
        PatternProviderBlockEntity provider = GameTestHelpers.getBlockEntity(helper, pos,
                PatternProviderBlockEntity.class);
        for (int i = 0; i < patterns.size(); i++) {
            provider.logic().slots().setItem(i, PatternItem.encode(patterns.get(i)));
        }
        return provider;
    }

    private static NetworkState network(PatternProviderBlockEntity provider) {
        NetworkState network = provider.network();
        if (network == null) {
            throw new GameTestAssertException("the provider is in no network");
        }
        return network;
    }

    private static ResourceTestContent.Store store(GameTestHelper helper, int amount) {
        helper.setBlock(MACHINE, ResourceTestContent.STORE.get());
        ResourceTestContent.Store store = GameTestHelpers.getBlockEntity(helper, MACHINE,
                ResourceTestContent.StoreEntity.class).store;
        store.key = KEY;
        store.amount = amount;
        return store;
    }

    /**
     * 300 of the key go into the store in one batch; once the "machine" turned them into 120 of the product, the
     * provider pulls exactly that into the network and the batch is done.
     */
    private static void pushAndPull(GameTestHelper helper) {
        StoredKey<Integer> input = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        StoredKey<Integer> product = new StoredKey<>(ResourceTestContent.SIMULATING, PRODUCT);
        CraftingPattern pattern = processing(List.of(in(input, 100, Optional.empty())), product, 40);
        ResourceTestContent.Store store = store(helper, 0);
        PatternProviderBlockEntity provider = provider(helper, List.of(pattern));
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            helper.assertTrue(provider.logic().canAccept(pattern), "the store takes the pattern");
            helper.assertTrue(provider.logic().pushKinds(pattern, 3, inputs(input, 300)), "three crafts handed over");
            helper.assertValueEqual(store.amount, 300, "all of the input in the store");
            helper.assertValueEqual(provider.logic().inFlight(), 3, "three crafts in flight");
            store.key = PRODUCT;
            store.amount = 120;
        }).thenWaitUntil(() -> helper.assertValueEqual(network(provider).contents().amount(product), 120L,
                "the product pulled into the network")).thenExecute(() -> {
                    helper.assertValueEqual(store.amount, 0, "the store gave all of it");
                    helper.assertValueEqual(provider.logic().inFlight(), 0, "the batch is done");
                }).thenSucceed();
    }

    /**
     * A store with room for 50 of a 100 batch (or one that only executes, so it cannot promise anything) refuses the
     * batch: nothing is executed, so it holds what it held, and the inputs stay with the caller.
     */
    private static void refused(GameTestHelper helper, boolean executeOnly) {
        ResourceType<Integer> kind = executeOnly ? ResourceTestContent.EXECUTE_ONLY : ResourceTestContent.SIMULATING;
        StoredKey<Integer> input = new StoredKey<>(kind, KEY);
        CraftingPattern pattern = processing(List.of(in(input, 100, Optional.empty())), new StoredKey<>(kind, PRODUCT),
                1);
        ResourceTestContent.Store store = store(helper, executeOnly ? 0 : ResourceTestContent.CAPACITY - 50);
        store.executeOnly = executeOnly;
        int before = store.amount;
        PatternProviderBlockEntity provider = provider(helper, List.of(pattern));
        // Blocking mode would hold the batch already, as the store holds some of the input.
        provider.logic().setBlocking(false);
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            helper.assertFalse(provider.logic().pushKinds(pattern, 1, inputs(input, 100)), "the batch is refused");
            helper.assertValueEqual(store.executes, 0, "the store was not touched");
            helper.assertValueEqual(store.amount, before, "the store holds what it held");
            helper.assertValueEqual(network(provider).contents().amount(input), 0L, "nothing in the network");
            helper.assertValueEqual(provider.logic().inFlight(), 0, "nothing in flight");
        }).thenSucceed();
    }

    /**
     * A lying store takes 50 of the 100 it promised. The provider takes them back: a store that gives back (here half
     * of what it is asked, 25) is left with what it kept, and the rest of the batch goes into the network; a one-way
     * store keeps all 50, and the network gets the other 50. Either way store and network hold exactly the batch's 100,
     * and the batch counts as pushed, since its inputs left the caller.
     */
    private static void shortInsert(GameTestHelper helper, boolean oneWay) {
        StoredKey<Integer> input = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        CraftingPattern pattern = processing(List.of(in(input, 100, Optional.empty())),
                new StoredKey<>(ResourceTestContent.SIMULATING, PRODUCT), 1);
        ResourceTestContent.Store store = store(helper, 0);
        store.lies = true;
        store.oneWay = oneWay;
        PatternProviderBlockEntity provider = provider(helper, List.of(pattern));
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            helper.assertTrue(provider.logic().pushKinds(pattern, 1, inputs(input, 100)),
                    "the batch went, as some of it stayed in the store");
            long stored = network(provider).contents().amount(input);
            helper.assertValueEqual(store.amount + stored, 100L,
                    "nothing made or lost (store " + store.amount + ", network " + stored + ")");
            helper.assertValueEqual(store.amount, oneWay ? 50 : 25, "the store kept what it did not give back");
            helper.assertTrue(provider.logic().stuck() == StuckReason.SHORT_BATCH,
                    "the short batch is reported: " + provider.logic().stuck());
            // Ending the job (nothing in flight) drops the report, so it neither lingers nor masks other reasons.
            provider.logic().clearPending();
            helper.assertTrue(provider.logic().stuck() == null,
                    "no report once nothing is in flight: " + provider.logic().stuck());
            // A batch that goes in whole clears the report.
            store.lies = false;
            store.oneWay = false;
            store.amount = 0;
            provider.logic().setBlocking(false);
            helper.assertTrue(provider.logic().pushKinds(pattern, 1, inputs(input, 100)), "the next batch went whole");
            helper.assertTrue(provider.logic().stuck() == null,
                    "nothing to report after a whole batch: " + provider.logic().stuck());
        }).thenSucceed();
    }

    /**
     * A provider locked until a pulse sends a batch that goes short: while it is in flight the short batch is reported;
     * once its output came back and nothing is in flight, the lock shows, not the old report.
     */
    private static void shortThenLocked(GameTestHelper helper) {
        StoredKey<Integer> input = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        StoredKey<Integer> product = new StoredKey<>(ResourceTestContent.SIMULATING, PRODUCT);
        CraftingPattern pattern = processing(List.of(in(input, 100, Optional.empty())), product, 40);
        ResourceTestContent.Store store = store(helper, 0);
        store.lies = true;
        store.oneWay = true;
        PatternProviderBlockEntity provider = provider(helper, List.of(pattern));
        provider.logic().setLockMode(LockMode.UNTIL_PULSE);
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            helper.assertTrue(provider.logic().pushKinds(pattern, 1, inputs(input, 100)), "the batch went short");
            helper.assertTrue(provider.logic().stuck() == StuckReason.SHORT_BATCH,
                    "the short batch is reported: " + provider.logic().stuck());
            store.lies = false;
            store.oneWay = false;
            store.key = PRODUCT;
            store.amount = 40;
        }).thenWaitUntil(() -> helper.assertValueEqual(provider.logic().inFlight(), 0, "the batch is done"))
                .thenExecute(() -> {
                    helper.assertValueEqual(network(provider).contents().amount(product), 40L, "the product pulled");
                    helper.assertTrue(provider.logic().stuck() == StuckReason.LOCKED_PULSE,
                            "the lock shows once the batch ended: " + provider.logic().stuck());
                }).thenSucceed();
    }

    private static ResourceTestContent.StoreEntity storeEntity(GameTestHelper helper) {
        return GameTestHelpers.getBlockEntity(helper, MACHINE, ResourceTestContent.StoreEntity.class);
    }

    /**
     * A machine whose output handler only executes (its simulations are an upper bound) has not made the output yet:
     * the provider's pulls get nothing and it waits, never reporting a blocked output; once the output is there it is
     * pulled whole.
     */
    private static void executeOnlyPullWaits(GameTestHelper helper) {
        StoredKey<Integer> input = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        StoredKey<Integer> product = new StoredKey<>(ResourceTestContent.EXECUTE_ONLY, PRODUCT);
        CraftingPattern pattern = processing(List.of(in(input, 100, Optional.empty())), product, 40);
        ResourceTestContent.Store store = store(helper, 0);
        PatternProviderBlockEntity provider = provider(helper, List.of(pattern));
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            helper.assertTrue(provider.logic().pushKinds(pattern, 1, inputs(input, 100)), "the batch went in");
            // From now on the store answers as the kind that only executes; it still holds the input.
            store.executeOnly = true;
        }).thenIdle(30).thenExecute(() -> {
            helper.assertTrue(provider.logic().stuck() == null,
                    "waiting for the output is not blocked: " + provider.logic().stuck());
            helper.assertValueEqual(provider.logic().inFlight(), 1, "still in flight");
            store.key = PRODUCT;
            store.amount = 40;
        }).thenWaitUntil(
                () -> helper.assertValueEqual(network(provider).contents().amount(product), 40L, "the product pulled"))
                .thenExecute(() -> {
                    helper.assertValueEqual(store.amount, 0, "the store gave all of it");
                    helper.assertValueEqual(provider.logic().inFlight(), 0, "the batch is done");
                }).thenSucceed();
    }

    /** A network that is full refuses the output the store holds: the provider reports its output as blocked. */
    private static void outputBlocked(GameTestHelper helper) {
        StoredKey<Integer> input = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        StoredKey<Integer> product = new StoredKey<>(ResourceTestContent.SIMULATING, PRODUCT);
        CraftingPattern pattern = processing(List.of(in(input, 100, Optional.empty())), product, 40);
        ResourceTestContent.Store store = store(helper, 0);
        PatternProviderBlockEntity provider = provider(helper, List.of(pattern));
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            helper.assertTrue(provider.logic().pushKinds(pattern, 1, inputs(input, 100)), "the batch went in");
            NetworkState network = network(provider);
            StoredKey<Integer> filler = new StoredKey<>(ResourceTestContent.SIMULATING, 99);
            helper.assertValueEqual(NetworkGameTests.insert(network, filler, TestStorage.DEVICE_CAPACITY),
                    TestStorage.DEVICE_CAPACITY, "the network filled");
            store.key = PRODUCT;
            store.amount = 40;
        }).thenWaitUntil(() -> helper.assertTrue(provider.logic().stuck() == StuckReason.OUTPUT_BLOCKED,
                "the full network reported: " + provider.logic().stuck())).thenExecute(() -> {
                    helper.assertValueEqual(store.amount, 40, "the product stays in the store");
                    helper.assertValueEqual(network(provider).contents().amount(product), 0L, "none in the network");
                }).thenSucceed();
    }

    /**
     * A batch of a transactional input (first), a foreign input that goes in short and a foreign input after it, into
     * one store block. The one-way store keeps half of the short input, so the batch stays pushed: the transactional
     * input stays in, the rest of the short input and all of the input after it go into the network.
     */
    private static void mixedShortKept(GameTestHelper helper) {
        StoredKey<Integer> tx = new StoredKey<>(ResourceTestContent.TRANSACTIONAL, KEY);
        StoredKey<Integer> first = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        StoredKey<Integer> second = new StoredKey<>(ResourceTestContent.SIMULATING, 9);
        CraftingPattern pattern = processing(
                List.of(in(tx, 100, Optional.empty()), in(first, 100, Optional.empty()),
                        in(second, 100, Optional.empty())),
                new StoredKey<>(ResourceTestContent.SIMULATING, PRODUCT), 1);
        ResourceTestContent.Store store = store(helper, 0);
        store.lies = true;
        store.oneWay = true;
        ResourceTestContent.StoreEntity entity = storeEntity(helper);
        entity.txSide = true;
        PatternProviderBlockEntity provider = provider(helper, List.of(pattern));
        Object2LongOpenHashMap<StoredKey<?>> batch = inputs(tx, 100);
        batch.put(first, 100);
        batch.put(second, 100);
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            helper.assertTrue(provider.logic().pushKinds(pattern, 1, batch), "the batch stays pushed");
            NetworkState network = network(provider);
            helper.assertValueEqual(entity.tx.amount, 100, "the transactional input stays in");
            helper.assertValueEqual(network.contents().amount(tx), 0L, "none of it in the network");
            helper.assertValueEqual(store.amount, 50, "the store kept half of the short input");
            helper.assertValueEqual(network.contents().amount(first), 50L, "the rest of it in the network");
            helper.assertValueEqual(network.contents().amount(second), 100L, "the input after it in the network");
            helper.assertValueEqual(provider.logic().inFlight(), 1, "the batch in flight");
            helper.assertTrue(provider.logic().stuck() == StuckReason.SHORT_BATCH,
                    "the short batch reported: " + provider.logic().stuck());
        }).thenSucceed();
    }

    /**
     * The same batch's foreign input goes in short into a store that gives it all back: the batch is refused, and the
     * transactional input that went in first rolls back with it.
     */
    private static void mixedShortUndone(GameTestHelper helper) {
        StoredKey<Integer> tx = new StoredKey<>(ResourceTestContent.TRANSACTIONAL, KEY);
        StoredKey<Integer> first = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        CraftingPattern pattern = processing(List.of(in(tx, 100, Optional.empty()), in(first, 100, Optional.empty())),
                new StoredKey<>(ResourceTestContent.SIMULATING, PRODUCT), 1);
        ResourceTestContent.Store store = store(helper, 0);
        store.shortInserts = true;
        ResourceTestContent.StoreEntity entity = storeEntity(helper);
        entity.txSide = true;
        PatternProviderBlockEntity provider = provider(helper, List.of(pattern));
        Object2LongOpenHashMap<StoredKey<?>> batch = inputs(tx, 100);
        batch.put(first, 100);
        helper.startSequence().thenWaitUntil(() -> network(provider)).thenExecute(() -> {
            helper.assertFalse(provider.logic().pushKinds(pattern, 1, batch), "the batch is refused");
            NetworkState network = network(provider);
            helper.assertValueEqual(entity.tx.executes, 1, "the transactional input went in");
            helper.assertValueEqual(entity.tx.amount, 0, "and rolled back");
            helper.assertValueEqual(store.amount, 0, "the store gave back all it took");
            helper.assertValueEqual(network.contents().amount(first), 0L, "nothing in the network");
            helper.assertValueEqual(provider.logic().inFlight(), 0, "nothing in flight");
            helper.assertTrue(provider.logic().stuck() == StuckReason.MACHINE_FULL,
                    "a refused batch: " + provider.logic().stuck());
        }).thenSucceed();
    }

    /**
     * The pattern terminal takes a key of another kind: a ghost sets a bucket of it (1,000 of a kind counted in mB),
     * adjusting steps by a bucket, the draft saves and loads with it, encodes into a pattern that reads back the same,
     * and the ghost payload carries it while energy is still refused.
     */
    private static void draftAndGhost(GameTestHelper helper) {
        StoredKey<Integer> input = new StoredKey<>(ResourceTestContent.SIMULATING, KEY);
        StoredKey<Integer> product = new StoredKey<>(ResourceTestContent.SIMULATING, PRODUCT);
        PatternEncoder encoder = new PatternEncoder(() -> {
        });
        encoder.setMode(PatternDraft.Mode.PROCESSING);
        encoder.setKey(0, input);
        encoder.setKey(PatternDraft.INPUTS, product);
        encoder.adjust(helper.getLevel(), 0, true);
        PatternDraft draft = encoder.draft();
        helper.assertValueEqual(draft.inputs().getFirst().map(PatternDraft.Input::amount).orElse(0L), 2_000L,
                "a bucket, and a bucket more");
        helper.assertValueEqual(draft.outputs().getFirst().map(PatternDraft.Output::key).orElse(null), product,
                "the output");
        Tag saved = PatternDraft.CODEC.encodeStart(NbtOps.INSTANCE, draft).getOrThrow();
        helper.assertValueEqual(PatternDraft.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow(), draft,
                "the draft read back");
        CraftingPattern pattern = draft.toPattern().orElseThrow();
        helper.assertValueEqual(PatternItem.pattern(PatternItem.encode(pattern)), pattern, "the pattern read back");
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                helper.getLevel().registryAccess());
        PatternPanel.Ghost.CODEC.encode(buffer, new PatternPanel.Ghost(1, 2, input));
        helper.assertValueEqual(PatternPanel.Ghost.CODEC.decode(buffer).key(), input, "the ghost read back");
        boolean refused = false;
        try {
            PatternPanel.Ghost.CODEC.encode(buffer,
                    new PatternPanel.Ghost(1, 2, new StoredKey<>(ResourceTypes.ENERGY, EnergyKey.INSTANCE)));
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        helper.assertTrue(refused, "energy is never sent as a ghost");
        helper.succeed();
    }

    /** A shift-click on a pattern slot with a hydrogen tank sets a bucket of hydrogen, not the tank. */
    private static void mekanismTank(GameTestHelper helper) {
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        ItemStack tank = new ItemStack(
                BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("mekanism", "basic_chemical_tank")));
        helper.assertValueEqual(fill(tank, hydrogen, 500), 500L, "filled the tank");
        PatternEncoder encoder = new PatternEncoder(() -> {
        });
        encoder.setMode(PatternDraft.Mode.PROCESSING);
        encoder.set(0, tank, true);
        helper.assertValueEqual(encoder.draft().inputs().getFirst().orElse(null),
                PatternDraft.Input.of(hydrogen, 1_000), "a bucket of hydrogen");
        helper.succeed();
    }

    private static <K> long fill(ItemStack tank, StoredKey<K> key, long amount) {
        ResourceStorage<K> storage = Platform.get().transfer().kind(key.type()).flatMap(lookup -> lookup.item(tank))
                .orElseThrow();
        try (Transaction transaction = Transaction.openRoot()) {
            long in = storage.insert(key.key(), amount, transaction);
            transaction.commit();
            return in;
        }
    }

    /**
     * A crafting job for 100 mB of hydrogen chloride runs end to end in a real chemical infuser: the planner finds the
     * pattern, the CPU takes the hydrogen and chlorine from the network, the provider puts each into its own face
     * (found by asking the infuser, as its side configuration decides them), and pulls the product from the face it
     * touches. The infuser is turned until that face is one its configuration lets the product out of.
     */
    private static void mekanismInfuser(GameTestHelper helper) {
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        StoredKey<?> chlorine = PortResourceGameTests.chemical(helper, "mekanism:chlorine");
        StoredKey<?> product = PortResourceGameTests.chemical(helper, "mekanism:hydrogen_chloride");
        Block infuser = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("mekanism:chemical_infuser"));
        Direction[] faces = null;
        for (Direction front : Direction.Plane.HORIZONTAL) {
            place(helper, infuser, front);
            faces = infuserFaces(helper, hydrogen, chlorine);
            if (faces != null) {
                break;
            }
        }
        if (faces == null) {
            StringBuilder seen = new StringBuilder();
            for (Direction side : Direction.values()) {
                TypeHandler<?> handler = handler(helper, hydrogen, side);
                seen.append(side).append(handler == null
                        ? "=none "
                        : "=" + simulateInsert(handler, hydrogen) + "/" + simulateInsert(handler, chlorine) + " ");
            }
            throw new GameTestAssertException(
                    "no facing gives the infuser an output face west and two input faces: " + seen);
        }
        CraftingPattern pattern = processing(
                List.of(in(hydrogen, 100, Optional.of(faces[0])), in(chlorine, 100, Optional.of(faces[1]))), product,
                100);
        PatternProviderBlockEntity provider = provider(helper, List.of(pattern));
        BlockPos cpu = NetworkGameTests.at(2).above();
        helper.setBlock(cpu, CpuContent.CORE_1.get());
        UUID[] id = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(network(provider).patterns().isCraftable(product),
                "the provider's chemical pattern on the network")).thenExecute(() -> {
                    NetworkState network = network(provider);
                    helper.assertValueEqual(NetworkGameTests.insert(network, hydrogen, 100), 100L, "hydrogen stored");
                    helper.assertValueEqual(NetworkGameTests.insert(network, chlorine, 100), 100L, "chlorine stored");
                    CraftingPlanner.Result plan = CraftingPlanner.planNow(network, product, 100);
                    JobQueue.Submission submission = JobQueue.submit(network, network.nodes().iterator().nextLong(),
                            plan, JobQueue.Request.player(UUID.randomUUID()));
                    id[0] = submission.job()
                            .orElseThrow(() -> new GameTestAssertException("refused: " + submission.refusal())).id();
                    helper.assertTrue(
                            id[0].equals(GameTestHelpers.getBlockEntity(helper, cpu, CpuCoreBlockEntity.class).job()),
                            "on the CPU");
                }).thenWaitUntil(() -> {
                    power(helper);
                    CraftingJob job = CraftingJobs.get(helper.getLevel()).get(id[0]);
                    helper.assertValueEqual(job == null ? JobState.DONE : job.state(), JobState.DONE, "done");
                }).thenExecute(() -> {
                    NetworkState network = network(provider);
                    helper.assertValueEqual(network.contents().amount(product), 100L, "the product, counted once");
                    helper.assertValueEqual(network.contents().amount(hydrogen), 0L, "hydrogen used");
                    helper.assertValueEqual(network.contents().amount(chlorine), 0L, "chlorine used");
                }).thenSucceed();
    }

    /**
     * The infuser's hydrogen face and chlorine face (two faces that take them), when its west face has a chemical
     * handler that takes neither (its output); null otherwise.
     */
    private static Direction @Nullable [] infuserFaces(GameTestHelper helper, StoredKey<?> hydrogen,
            StoredKey<?> chlorine) {
        TypeHandler<?> west = handler(helper, hydrogen, Direction.WEST);
        if (west == null || simulateInsert(west, hydrogen) > 0 || simulateInsert(west, chlorine) > 0) {
            return null;
        }
        Direction left = null;
        Direction right = null;
        for (Direction side : Direction.values()) {
            TypeHandler<?> handler = handler(helper, hydrogen, side);
            if (handler == null) {
                continue;
            }
            boolean takesHydrogen = simulateInsert(handler, hydrogen) > 0;
            boolean takesChlorine = simulateInsert(handler, chlorine) > 0;
            // Each input tank takes either chemical (the infuser finds its recipe both ways round).
            if (takesHydrogen && left == null) {
                left = side;
            } else if (takesChlorine && right == null) {
                right = side;
            }
        }
        return left == null || right == null ? null : new Direction[]{left, right};
    }

    /** Places {@code block} facing {@code front} as a player would, so its side configuration is set. */
    private static void place(GameTestHelper helper, Block block, Direction front) {
        BlockState state = block.defaultBlockState();
        Property<?> facing = state.getBlock().getStateDefinition().getProperty("facing");
        if (facing instanceof DirectionProperty direction && direction.getPossibleValues().contains(front)) {
            state = state.setValue(direction, front);
        }
        helper.setBlock(MACHINE, state);
        Objects.requireNonNull(helper.getLevel().getBlockEntity(helper.absolutePos(MACHINE)), "no block entity")
                .applyComponentsFromItemStack(new ItemStack(block));
    }

    /** Fills the machine's energy through every face that takes FE. */
    private static void power(GameTestHelper helper) {
        for (Direction side : Direction.values()) {
            IEnergyStorage energy = helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK,
                    helper.absolutePos(MACHINE), side);
            if (energy != null) {
                energy.receiveEnergy(Integer.MAX_VALUE, false);
            }
        }
    }

    @SuppressWarnings("unchecked") // the key is of the kind the handler is looked up for
    private static <K> @Nullable TypeHandler<K> handler(GameTestHelper helper, StoredKey<?> key, Direction side) {
        ResourceType<K> kind = (ResourceType<K>) key.type();
        return ResourceBridges.get(kind).orElseThrow()
                .cache(helper.getLevel(), helper.absolutePos(MACHINE), side, () -> true, () -> {
                }).handler().orElse(null);
    }

    @SuppressWarnings("unchecked") // as above
    private static <K> long simulateInsert(TypeHandler<K> handler, StoredKey<?> key) {
        try (Transaction transaction = Transaction.openRoot()) {
            return handler.simulateInsert((K) key.key(), 100, transaction);
        }
    }
}
