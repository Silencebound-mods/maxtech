package dev.silencebound.maxtech.storage.neoforge.gametest;

import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.controller.ControllerContent;
import dev.silencebound.maxtech.storage.controller.module.ExpansionContent;
import dev.silencebound.maxtech.storage.controller.module.SecuritySettings;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.job.JobQueue;
import dev.silencebound.maxtech.storage.neoforge.compat.computercraft.CcStorage;
import dev.silencebound.maxtech.storage.neoforge.compat.computercraft.ControllerPeripheral;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.ChemicalCellContent;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import org.jspecify.annotations.Nullable;

/**
 * The CC: Tweaked peripheral on the controller, with CC: Tweaked loaded; registered only then, so these run only with
 * {@code -PwithCc=true} (with Storage's whole suite, never in CI). A powered controller at x = 1, a test storage device
 * at x = 2, a pattern host with the stick pattern at x = 3 and a CPU core at x = 4. The logic is called through
 * {@link CcStorage}; one test goes through the capability and the peripheral's own methods.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class CcGameTests {
    private static final List<String> NAMES = new ArrayList<>();
    private static final StoredKey<ItemKey> PLANKS = StorageKeys.of(ItemKey.of(Items.OAK_PLANKS));
    private static final StoredKey<ItemKey> STICK = StorageKeys.of(ItemKey.of(Items.STICK));
    private static final CraftingPattern STICKS = new CraftingPattern(CraftingPattern.Kind.CRAFTING,
            List.of(new PatternInput(new PatternIngredient.Exact(PLANKS), 2, Optional.empty(), false)),
            List.of(new PatternOutput(STICK, 4, 1f)), Optional.empty(), Optional.empty());

    static {
        if (ModList.get().isLoaded(CcStorage.MOD_ID)) {
            TestStorage.init();
            StorageTestEnvironment.init();
            CraftingTestContent.init();
            register("cc_list_and_count", CcGameTests::listAndCount);
            register("cc_security", CcGameTests::security);
            register("cc_request_craft", CcGameTests::requestCraft);
            register("cc_peripheral_capability", helper -> WithCc.capability(helper));
            register("cc_kindkey_same_shape", CcGameTests::sameShape);
            ResourceTestContent.init();
            register("cc_other_kinds", CcGameTests::otherKinds);
            if (ModList.get().isLoaded(ChemicalCellContent.MEKANISM)) {
                register("mekanism_cc_chemicals", CcGameTests::chemicals);
            }
        }
    }

    private CcGameTests() {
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
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("cc"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    private static ControllerBlockEntity setUp(GameTestHelper helper) {
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        BlockPos hostPos = NetworkGameTests.at(3);
        helper.setBlock(hostPos, CraftingTestContent.HOST.get());
        GameTestHelpers.getBlockEntity(helper, hostPos, CraftingTestContent.Host.class).setPatterns(List.of(STICKS));
        helper.setBlock(NetworkGameTests.at(4), CpuContent.CORE_1.get());
        return NetworkGameTests.controllerEntity(helper, core);
    }

    private static NetworkState network(ControllerBlockEntity controller) {
        NetworkState network = controller.network();
        if (network == null) {
            throw new GameTestAssertException("the controller is in no network");
        }
        return network;
    }

    /** What a script that breaks the rule sees. */
    private static String refusal(ThrowingCall call) {
        try {
            call.run();
        } catch (CcStorage.CcError e) {
            return e.getMessage();
        }
        throw new GameTestAssertException("expected an error");
    }

    private static Object at(Map<String, Object> map, String key) {
        return Objects.requireNonNull(map.get(key));
    }

    private static List<?> items(Map<String, Object> page) {
        return (List<?>) at(page, "items");
    }

    private static String jobId(Map<String, Object> job) {
        return Objects.requireNonNull((String) job.get("job"));
    }

    @FunctionalInterface
    private interface ThrowingCall {
        void run() throws CcStorage.CcError;
    }

    private static void listAndCount(GameTestHelper helper) {
        ControllerBlockEntity controller = setUp(helper);
        helper.startSequence().thenWaitUntil(() -> network(controller)).thenExecute(() -> {
            NetworkState network = network(controller);
            NetworkGameTests.insert(network, PLANKS, 16);
            NetworkGameTests.insert(network, STICK, 3);
            try {
                Map<String, Object> page = CcStorage.list(controller, 0, 0, null);
                List<?> items = items(page);
                helper.assertValueEqual(items.size(), 2, "both stored keys listed");
                helper.assertValueEqual(at(page, "more"), false, "no more pages");
                Map<?, ?> first = (Map<?, ?>) items.getFirst();
                helper.assertTrue(first.get("name") instanceof String && first.get("count") instanceof Long
                        && first.get("displayName") instanceof String, "entry shape");
                Map<String, Object> one = CcStorage.list(controller, 1, 1, "item");
                helper.assertValueEqual(items(one).size(), 1, "second page has one");
                helper.assertValueEqual(at(CcStorage.list(controller, 0, 1, null), "more"), true,
                        "first page has more");
                helper.assertValueEqual(items(CcStorage.list(controller, 0, 0, "fluid")).size(), 0, "no fluids");
                helper.assertValueEqual(CcStorage.count(controller, "minecraft:oak_planks", null), 16L, "planks");
                helper.assertValueEqual(CcStorage.count(controller, "minecraft:diamond", "item"), 0L, "none held");
                helper.assertValueEqual(CcStorage.countByTag(controller, "#minecraft:planks", null), 16L, "tag");
                helper.assertValueEqual(CcStorage.countByTag(controller, "c:nothing_here", null), 0L, "empty tag");
                helper.assertTrue(CcStorage.isCraftable(controller, "minecraft:stick", null), "sticks craftable");
                helper.assertTrue(!CcStorage.isCraftable(controller, "minecraft:diamond", null), "diamonds not");
                List<?> craftable = items(CcStorage.listCraftable(controller, 0, 0, null));
                helper.assertValueEqual(craftable.size(), 1, "one craftable");
                helper.assertTrue(
                        refusal(() -> CcStorage.count(controller, "minecraft:nothing", null)).startsWith("unknown"),
                        "unknown name");
                helper.assertTrue(refusal(() -> CcStorage.list(controller, 0, 0, "gas")).contains("kind"), "bad kind");
            } catch (CcStorage.CcError e) {
                throw new GameTestAssertException(String.valueOf(e.getMessage()));
            }
        }).thenSucceed();
    }

    /**
     * A stored kind with no registry behind it (the GameTest kind) is listed with its kind id as {@code kind} and, with
     * no id of its own, as {@code name}; a kind filter by that id lists only it. It has no names to count by, no tags,
     * and a kind id no mod registers is refused.
     */
    private static void otherKinds(GameTestHelper helper) {
        ControllerBlockEntity controller = setUp(helper);
        StoredKey<Integer> key = new StoredKey<>(ResourceTestContent.SIMULATING, 7);
        String kind = ResourceTestContent.SIMULATING.id().toString();
        helper.startSequence().thenWaitUntil(() -> network(controller)).thenExecute(() -> {
            NetworkState network = network(controller);
            NetworkGameTests.insert(network, key, 300);
            NetworkGameTests.insert(network, PLANKS, 16);
            try {
                helper.assertValueEqual(items(CcStorage.list(controller, 0, 0, null)).size(), 2, "both listed");
                List<?> only = items(CcStorage.list(controller, 0, 0, kind));
                helper.assertValueEqual(only.size(), 1, "only the test kind by its id");
                Map<?, ?> row = (Map<?, ?>) only.getFirst();
                helper.assertValueEqual(row.get("kind"), kind, "its kind");
                helper.assertValueEqual(row.get("name"), kind, "named by its kind id");
                helper.assertValueEqual(row.get("count"), 300L, "its amount");
                helper.assertValueEqual(items(CcStorage.list(controller, 0, 0, "item")).size(), 1, "items only");
                helper.assertValueEqual(CcStorage.countByTag(controller, "#minecraft:planks", kind), 0L,
                        "a kind filter leaves out the planks");
                helper.assertTrue(
                        refusal(() -> CcStorage.count(controller, "maxtech_storage:seven", kind)).startsWith("unknown"),
                        "no id to count by");
                helper.assertTrue(refusal(() -> CcStorage.list(controller, 0, 0, "maxtech_missing:essence"))
                        .contains("kind must be"), "a kind no mod registers");
            } catch (CcStorage.CcError e) {
                throw new GameTestAssertException(String.valueOf(e.getMessage()));
            }
        }).thenSucceed();
    }

    /**
     * With Mekanism, chemicals are one more kind for scripts: listed with the chemical kind's id as {@code kind} and
     * their own id as {@code name}, filtered by that kind id, counted by id (with the kind, or alone when no item or
     * fluid has the id), craftable and requested through a pattern that makes one; energy is no kind a script may name.
     */
    private static void chemicals(GameTestHelper helper) {
        ControllerBlockEntity controller = setUp(helper);
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        StoredKey<?> chlorine = PortResourceGameTests.chemical(helper, "mekanism:chlorine");
        StoredKey<?> product = PortResourceGameTests.chemical(helper, "mekanism:hydrogen_chloride");
        StoredKey<?> carbon = PortResourceGameTests.chemical(helper, "mekanism:carbon");
        String kind = ChemicalCellContent.KIND.toString();
        GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(3), CraftingTestContent.Host.class)
                .setPatterns(List.of(new CraftingPattern(CraftingPattern.Kind.PROCESSING,
                        List.of(new PatternInput(new PatternIngredient.Exact(hydrogen), 100, Optional.empty(), false),
                                new PatternInput(new PatternIngredient.Exact(chlorine), 100, Optional.empty(), false)),
                        List.of(new PatternOutput(product, 100, 1f)), Optional.empty(), Optional.empty())));
        List<Map<String, Object>> jobs = new ArrayList<>();
        helper.startSequence().thenWaitUntil(() -> network(controller)).thenExecute(() -> {
            NetworkState network = network(controller);
            NetworkGameTests.insert(network, hydrogen, 500);
            NetworkGameTests.insert(network, chlorine, 300);
            NetworkGameTests.insert(network, carbon, 50);
            NetworkGameTests.insert(network, PLANKS, 16);
            try {
                List<?> all = items(CcStorage.list(controller, 0, 0, null));
                helper.assertValueEqual(all.size(), 4, "planks and the three chemicals listed");
                List<?> chemicals = items(CcStorage.list(controller, 0, 0, kind));
                helper.assertValueEqual(chemicals.size(), 3, "only the chemicals by their kind's id");
                boolean seen = false;
                for (Object row : chemicals) {
                    Map<?, ?> map = (Map<?, ?>) row;
                    helper.assertValueEqual(map.get("kind"), kind, "a chemical's kind");
                    if ("mekanism:hydrogen".equals(map.get("name"))) {
                        seen = true;
                        helper.assertValueEqual(map.get("count"), 500L, "hydrogen in mB");
                    }
                }
                helper.assertTrue(seen, "hydrogen named by its id");
                // Mekanism has a hydrogen fluid too: without a kind, an item or fluid of the name comes first.
                helper.assertValueEqual(CcStorage.count(controller, "mekanism:hydrogen", null), 0L, "the fluid");
                helper.assertValueEqual(CcStorage.count(controller, "mekanism:hydrogen", kind), 500L, "by kind");
                helper.assertValueEqual(CcStorage.count(controller, "mekanism:carbon", null), 50L, "by id alone");
                helper.assertValueEqual(CcStorage.count(controller, "mekanism:chlorine", kind), 300L, "by kind");
                helper.assertValueEqual(CcStorage.countByTag(controller, "#mekanism:gaseous", kind), 500L,
                        "hydrogen by a chemical tag");
                helper.assertValueEqual(CcStorage.countByTag(controller, "#mekanism:gaseous", null), 500L,
                        "the same without a kind");
                helper.assertTrue(CcStorage.isCraftable(controller, "mekanism:hydrogen_chloride", kind),
                        "hydrogen chloride craftable");
                helper.assertValueEqual(items(CcStorage.listCraftable(controller, 0, 0, kind)).size(), 1,
                        "one craftable chemical");
                helper.assertTrue(
                        refusal(() -> CcStorage.list(controller, 0, 0, "maxtech_lib:energy")).contains("kind"),
                        "energy is no kind for scripts");
                String refused = CcStorage.requestCraft(controller, "mekanism:hydrogen_chloride", kind, 100,
                        (job, error) -> {
                            if (job != null) {
                                jobs.add(job);
                            }
                        });
                helper.assertTrue(refused == null, "taken: " + refused);
            } catch (CcStorage.CcError e) {
                throw new GameTestAssertException(String.valueOf(e.getMessage()));
            }
        }).thenWaitUntil(() -> helper.assertValueEqual(jobs.size(), 1, "job queued")).thenExecute(() -> {
            Map<String, Object> job = jobs.getFirst();
            try {
                Map<String, Object> state = CcStorage.job(controller, jobId(job));
                helper.assertTrue(state != null && "mekanism:hydrogen_chloride".equals(state.get("name"))
                        && kind.equals(state.get("kind")), "the job's resource and kind: " + state);
                helper.assertValueEqual(CcStorage.jobs(controller).size(), 1, "listed with the jobs");
            } catch (CcStorage.CcError e) {
                throw new GameTestAssertException(String.valueOf(e.getMessage()));
            }
            JobQueue.cancel(helper.getLevel(), UUID.fromString(jobId(job)));
        }).thenSucceed();
    }

    /**
     * The Lua tables keep their shape on stored keys (StoredKey part d): a stored row has exactly name, displayName,
     * kind, data and count, a craftable row the same without count; kind is "item" or "fluid" as before, and fluids
     * count in mB.
     */
    private static void sameShape(GameTestHelper helper) {
        ControllerBlockEntity controller = setUp(helper);
        helper.startSequence().thenWaitUntil(() -> network(controller)).thenExecute(() -> {
            NetworkState network = network(controller);
            NetworkGameTests.insert(network, PLANKS, 16);
            NetworkGameTests.insert(network, StorageKeys.of(FluidKey.of(Fluids.WATER)), 1500);
            try {
                List<?> items = items(CcStorage.list(controller, 0, 0, "item"));
                helper.assertValueEqual(items.size(), 1, "one item");
                Map<?, ?> planks = (Map<?, ?>) items.getFirst();
                helper.assertValueEqual(planks.keySet(), Set.of("name", "displayName", "kind", "data", "count"),
                        "an item row's fields");
                helper.assertValueEqual(planks.get("name"), "minecraft:oak_planks", "its name");
                helper.assertValueEqual(planks.get("kind"), "item", "its kind");
                helper.assertValueEqual(planks.get("data"), false, "no data components");
                helper.assertValueEqual(planks.get("count"), 16L, "its count");
                List<?> fluids = items(CcStorage.list(controller, 0, 0, "fluid"));
                helper.assertValueEqual(fluids.size(), 1, "one fluid");
                Map<?, ?> water = (Map<?, ?>) fluids.getFirst();
                helper.assertValueEqual(water.keySet(), planks.keySet(), "a fluid row's fields");
                helper.assertValueEqual(water.get("name"), "minecraft:water", "its name");
                helper.assertValueEqual(water.get("kind"), "fluid", "its kind");
                helper.assertValueEqual(water.get("count"), 1500L, "in mB");
                helper.assertValueEqual(CcStorage.count(controller, "minecraft:water", "fluid"), 1500L, "count");
                Map<?, ?> stick = (Map<?, ?>) items(CcStorage.listCraftable(controller, 0, 0, null)).getFirst();
                helper.assertValueEqual(stick.keySet(), Set.of("name", "displayName", "kind", "data"),
                        "a craftable row's fields");
                helper.assertValueEqual(stick.get("kind"), "item", "the craftable's kind");
            } catch (CcStorage.CcError e) {
                throw new GameTestAssertException(String.valueOf(e.getMessage()));
            }
        }).thenSucceed();
    }

    /**
     * Another controller block of the multiblock, owned by someone else, is the computer's host. With no security
     * module the network's owner security turns it away; with a module its owner gets the rule's level: view reads but
     * does not craft, craft does.
     */
    private static void security(GameTestHelper helper) {
        ServerPlayer owner = NetworkGameTests.player(helper.getLevel(), "cc_owner");
        ServerPlayer reader = NetworkGameTests.player(helper.getLevel(), "cc_reader");
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        NetworkGameTests.controllerEntity(helper, core).setOwner(OwnerRecord.of(owner));
        BlockPos otherPos = NetworkGameTests.at(2);
        helper.setBlock(otherPos, ControllerContent.CONTROLLER.get());
        ControllerBlockEntity other = GameTestHelpers.getBlockEntity(helper, otherPos, ControllerBlockEntity.class);
        other.setOwner(OwnerRecord.of(reader));
        BlockPos hostPos = NetworkGameTests.at(3);
        helper.setBlock(hostPos, CraftingTestContent.HOST.get());
        GameTestHelpers.getBlockEntity(helper, hostPos, CraftingTestContent.Host.class).setPatterns(List.of(STICKS));
        helper.startSequence().thenWaitUntil(() -> {
            NetworkGameTests.state(helper, core);
            helper.assertTrue(other.primary() != null && other.primary() != other, "joined the multiblock");
        }).thenExecute(() -> {
            String denied = refusal(() -> CcStorage.list(other, 0, 0, null));
            helper.assertTrue(denied.contains("access denied") && denied.contains("none"),
                    "no module: stranger's computer turned away: " + denied);
            BlockPos module = core.above();
            ControllerClusterGameTests.expansion(helper, module, ExpansionContent.SECURITY_MODULE);
            NetworkGameTests.controllerEntity(helper, core).setSecurity(SecuritySettings.DEFAULT
                    .withPlayer(reader.getUUID(), reader.getGameProfile().getName(), AccessLevel.VIEW));
        }).thenWaitUntil(
                () -> helper.assertTrue(NetworkGameTests.controllerEntity(helper, core).secured(), "module active"))
                .thenExecute(() -> {
                    try {
                        CcStorage.list(other, 0, 0, null);
                        CcStorage.count(other, "minecraft:stick", null);
                    } catch (CcStorage.CcError e) {
                        throw new GameTestAssertException("view should read: " + e.getMessage());
                    }
                    String denied = refusal(
                            () -> CcStorage.requestCraft(other, "minecraft:stick", null, 4, (job, error) -> {
                            }));
                    helper.assertTrue(denied.contains("access denied") && denied.contains("craft"),
                            "view cannot craft: " + denied);
                    NetworkGameTests.controllerEntity(helper, core).setSecurity(SecuritySettings.DEFAULT
                            .withPlayer(reader.getUUID(), reader.getGameProfile().getName(), AccessLevel.CRAFT));
                    try {
                        helper.assertTrue(CcStorage.network(other, AccessLevel.CRAFT) != null, "craft level crafts");
                    } catch (CcStorage.CcError e) {
                        throw new GameTestAssertException("craft should work: " + e.getMessage());
                    }
                }).thenSucceed();
    }

    /**
     * 4 sticks from 16 planks through the background queue: the callback gets the job's id, the job is listed and runs;
     * cancelled, getJob still answers "cancelled" after the job left the level's data. A craft nothing makes, a bad
     * amount and a planner refusal come back as text or an error.
     */
    private static void requestCraft(GameTestHelper helper) {
        ControllerBlockEntity controller = setUp(helper);
        List<Map<String, Object>> jobs = new ArrayList<>();
        List<@Nullable String> errors = new ArrayList<>();
        helper.startSequence().thenWaitUntil(() -> network(controller)).thenExecute(() -> {
            NetworkState network = network(controller);
            NetworkGameTests.insert(network, PLANKS, 16);
            try {
                helper.assertTrue(CcStorage.requestCraft(controller, "minecraft:diamond", null, 1, (j, e) -> {
                }) != null, "not craftable is refused");
                helper.assertTrue(
                        refusal(() -> CcStorage.requestCraft(controller, "minecraft:stick", null, 0, (j, e) -> {
                        })).contains("amount"), "zero amount");
                String refused = CcStorage.requestCraft(controller, "minecraft:stick", null, 4, (job, error) -> {
                    if (job != null) {
                        jobs.add(job);
                    }
                    errors.add(error);
                });
                helper.assertTrue(refused == null, "taken: " + refused);
                helper.assertTrue(jobs.isEmpty(), "never answers inside the call");
            } catch (CcStorage.CcError e) {
                throw new GameTestAssertException(String.valueOf(e.getMessage()));
            }
        }).thenWaitUntil(() -> helper.assertValueEqual(jobs.size(), 1, "job queued")).thenExecute(() -> {
            helper.assertTrue(errors.getFirst() == null, "no error");
            Map<String, Object> job = jobs.getFirst();
            helper.assertValueEqual(at(job, "amount"), 4L, "amount");
            try {
                Map<String, Object> state = CcStorage.job(controller, jobId(job));
                helper.assertTrue(state != null && "minecraft:stick".equals(state.get("name")), "job known: " + state);
            } catch (CcStorage.CcError e) {
                throw new GameTestAssertException(String.valueOf(e.getMessage()));
            }
        }).thenExecute(() -> {
            try {
                Map<String, Object> state = CcStorage.job(controller, jobId(jobs.getFirst()));
                helper.assertTrue(state != null && "running".equals(state.get("state")), "job runs: " + state);
                helper.assertValueEqual(CcStorage.jobs(controller).size(), 1, "listed");
                helper.assertTrue(JobQueue.cancel(helper.getLevel(), UUID.fromString(jobId(jobs.getFirst()))),
                        "cancelled");
            } catch (CcStorage.CcError e) {
                throw new GameTestAssertException(String.valueOf(e.getMessage()));
            }
        }).thenWaitUntil(() -> {
            try {
                Map<String, Object> state = CcStorage.job(controller, jobId(jobs.getFirst()));
                helper.assertTrue(state != null && "cancelled".equals(state.get("state")),
                        "the end is remembered: " + state);
            } catch (CcStorage.CcError e) {
                throw new GameTestAssertException(String.valueOf(e.getMessage()));
            }
        }).thenSucceed();
    }

    /** The CC-typed calls, in a class of their own so nothing loads CC: Tweaked's classes without it. */
    private static final class WithCc {
        private WithCc() {
        }

        static void capability(GameTestHelper helper) {
            ControllerBlockEntity controller = setUp(helper);
            helper.startSequence().thenWaitUntil(() -> network(controller)).thenExecute(() -> {
                NetworkGameTests.insert(network(controller), PLANKS, 16);
                IPeripheral peripheral = helper.getLevel().getCapability(PeripheralCapability.get(),
                        helper.absolutePos(NetworkGameTests.at(1)), Direction.UP);
                helper.assertTrue(peripheral instanceof ControllerPeripheral, "peripheral on the controller");
                helper.assertValueEqual(Objects.requireNonNull(peripheral).getType(), "maxtech_storage:controller",
                        "type");
                try {
                    ControllerPeripheral controllerPeripheral = (ControllerPeripheral) peripheral;
                    helper.assertValueEqual(controllerPeripheral.getCount("minecraft:oak_planks", Optional.empty()),
                            16L, "count through the peripheral");
                    helper.assertValueEqual(
                            at(controllerPeripheral.list(Optional.empty(), Optional.empty(), Optional.empty()), "more"),
                            false, "list through the peripheral");
                    CcStorage.overrideEnabled(false);
                    try {
                        helper.assertTrue(
                                helper.getLevel().getCapability(PeripheralCapability.get(),
                                        helper.absolutePos(NetworkGameTests.at(1)), Direction.UP) == null,
                                "no peripheral while the config switch is off");
                    } finally {
                        CcStorage.overrideEnabled(null);
                    }
                } catch (dan200.computercraft.api.lua.LuaException e) {
                    throw new GameTestAssertException(String.valueOf(e.getMessage()));
                }
            }).thenSucceed();
        }
    }
}
