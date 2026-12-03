package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.storage.logic.nodes.StorageNodes;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.entity.player.Player;
import dev.silencebound.maxtech.lib.api.registry.Registrar;
import dev.silencebound.maxtech.lib.api.registry.Registrars;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceType;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.platform.ResourceStorage;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.lib.shim.gametest.FunctionGameTestInstance;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestRegistries;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestData;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.display.DisplayMenu;
import dev.silencebound.maxtech.storage.display.DisplayPanelBlockEntity;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.display.DisplaySourceKind;
import dev.silencebound.maxtech.storage.display.DisplayText;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate;
import dev.silencebound.maxtech.storage.display.template.LayoutScript;
import dev.silencebound.maxtech.storage.display.template.Templates;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.network.ResourcePicks;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.neoforge.compat.mekanism.ChemicalCellContent;
import dev.silencebound.maxtech.storage.smartlabel.LabelSettings;
import dev.silencebound.maxtech.storage.smartlabel.LabelUpdate;
import dev.silencebound.maxtech.storage.smartlabel.SmartLabelBlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Displays, smart labels and logic over kinds other than items and fluids (Mekanism PR 3b): a display and a label pick
 * a chemical from a filled tank and count it, a tag count sums a chemical tag, templates and shared graphs name a
 * chemical by its id, and a logic rule compares a chemical's amount. Labels saved before other kinds load unchanged.
 * The chemical tests run only with Mekanism ({@code -PwithMekanism=true}); no test names a Mekanism class.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class ResourceDisplayGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final Registrar<Consumer<GameTestHelper>> FUNCTIONS = Registrars.create(MaxtechStorage.MOD_ID,
            GameTestRegistries.TEST_FUNCTION);
    private static final List<String> NAMES = new ArrayList<>();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        test("kind_label_old_settings_load", ResourceDisplayGameTests::labelOldSettingsLoad);
        test("kind_label_bucket_counts_bucket", ResourceDisplayGameTests::labelBucketCountsBucket);
        test("kind_label_unknown_kind_kept", ResourceDisplayGameTests::labelUnknownKindKept);
        test("kind_picks_refuse_energy_and_unknown", ResourceDisplayGameTests::picksRefuse);
        if (ModList.get().isLoaded(ChemicalCellContent.MEKANISM)) {
            test("mekanism_display_picks_and_counts_chemical", ResourceDisplayGameTests::displayCountsChemical);
            test("mekanism_display_tag_counts_chemicals", ResourceDisplayGameTests::displayTagCounts);
            test("mekanism_kind_ids_resolve", ResourceDisplayGameTests::idsResolve);
            test("mekanism_template_icons_name_chemicals", ResourceDisplayGameTests::templateIcons);
            test("mekanism_label_counts_chemical", ResourceDisplayGameTests::labelCountsChemical);
            test("mekanism_logic_compares_chemical", ResourceDisplayGameTests::logicComparesChemical);
        }
    }

    private ResourceDisplayGameTests() {
    }

    private static void test(String name, Consumer<GameTestHelper> function) {
        NAMES.add(name);
        FUNCTIONS.register(name, () -> StorageTestEnvironment.clearing(function));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        // Its own batch: the display tests swap the display payload sender like DisplayGameTests.
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("kind_display"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            event.registerTest(MaxtechStorage.id(name),
                    new FunctionGameTestInstance(
                            ResourceKey.create(GameTestRegistries.TEST_FUNCTION, MaxtechStorage.id(name)),
                            new TestData<>(environment, STRUCTURE, 300, 0, true)));
        }
    }

    /** A basic chemical tank holding {@code amount} of {@code key}. */
    private static ItemStack tank(GameTestHelper helper, StoredKey<?> key, long amount) {
        ItemStack tank = new ItemStack(
                BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("mekanism", "basic_chemical_tank")));
        helper.assertFalse(tank.isEmpty(), "Mekanism's basic chemical tank");
        helper.assertValueEqual(fill(tank, key, amount), amount, "filled the tank");
        return tank;
    }

    private static <K> long fill(ItemStack tank, StoredKey<K> key, long amount) {
        ResourceType<K> kind = key.type();
        ResourceStorage<K> storage = Platform.get().transfer().kind(kind).flatMap(lookup -> lookup.item(tank))
                .orElseThrow();
        try (Transaction transaction = Transaction.openRoot()) {
            long in = storage.insert(key.key(), amount, transaction);
            transaction.commit();
            return in;
        }
    }

    /**
     * A right click on the display menu's ghost slot with a hydrogen tank counts hydrogen (a left click with the same
     * tank still counts the tank item), and the screen shows the network's hydrogen.
     */
    private static void displayCountsChemical(GameTestHelper helper) {
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        DisplayPanelBlockEntity panel = DisplayGameTests.poweredPanel(helper,
                DisplaySettings.DEFAULT.withSource(DisplaySourceKind.ITEM_COUNT));
        ServerPlayer editor = DisplayGameTests.editor(helper, "kind_display_editor", NetworkGameTests.at(3), panel);
        DisplayMenu menu = (DisplayMenu) editor.containerMenu;
        ItemStack tank = tank(helper, hydrogen, 1_000);
        menu.setCarried(tank);
        menu.clicked(0, 0, ClickType.PICKUP, editor);
        helper.assertValueEqual(panel.settings().item(), Optional.<StoredKey<?>>of(StorageKeys.of(ItemKey.of(tank))),
                "a left click counts the tank");
        menu.clicked(0, 1, ClickType.PICKUP, editor);
        helper.assertValueEqual(panel.settings().item(), Optional.<StoredKey<?>>of(hydrogen),
                "a right click counts " + "hydrogen");
        helper.assertValueEqual(DisplaySettings.CODEC
                .parse(CellGameTests.ops(helper),
                        DisplaySettings.CODEC.encodeStart(CellGameTests.ops(helper), panel.settings()).getOrThrow())
                .getOrThrow(), panel.settings(), "saved and loaded");
        helper.assertValueEqual(menu.getCarried().getCount(), 1, "the tank stays on the cursor");
        DisplayStoredKeyGameTests.firstValue(helper, panel, "kind_display_viewer",
                network -> NetworkGameTests.insert(network, hydrogen, 12_000), 12_000);
    }

    /** A tag count of a chemical with the tag {@code mekanism:gaseous} sums hydrogen and oxygen, not water. */
    private static void displayTagCounts(GameTestHelper helper) {
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        StoredKey<?> oxygen = PortResourceGameTests.chemical(helper, "mekanism:oxygen");
        TagKey<Item> gaseous = TagKey.create(Registries.ITEM,
                ResourceLocation.fromNamespaceAndPath("mekanism", "gaseous"));
        helper.assertTrue(DisplayMenu.tags(hydrogen).contains(gaseous),
                "hydrogen's tags: " + DisplayMenu.tags(hydrogen));
        DisplayPanelBlockEntity panel = DisplayGameTests.poweredPanel(helper,
                DisplaySettings.DEFAULT.withSource(DisplaySourceKind.TAG_COUNT).withItem(hydrogen).withTag(gaseous));
        DisplayStoredKeyGameTests.firstValue(helper, panel, "kind_display_tag_viewer", network -> {
            NetworkGameTests.insert(network, hydrogen, 3_000);
            NetworkGameTests.insert(network, oxygen, 500);
            NetworkGameTests.insert(network, StorageKeys.of(ItemKey.of(Items.COBBLESTONE)), 64);
        }, 3_500);
    }

    /**
     * A template's {@code count} placeholder, a layout script's item and a shared graph's item setting name hydrogen by
     * its id; an item id still names the item.
     */
    private static void idsResolve(GameTestHelper helper) {
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        helper.assertValueEqual(Templates.key("mekanism:hydrogen"), hydrogen, "a template slot's key");
        helper.assertValueEqual(Templates.key("minecraft:cobblestone"), StorageKeys.of(ItemKey.of(Items.COBBLESTONE)),
                "an item's key");
        helper.assertValueEqual(DisplayText.count("mekanism:hydrogen").map(DisplayText.CountTarget::other),
                Optional.of(hydrogen), "a text count");
        helper.assertValueEqual(DisplayText.count("minecraft:cobblestone").map(DisplayText.CountTarget::item),
                Optional.of(Items.COBBLESTONE), "a text count of an item");
        helper.assertTrue(Templates.key("mekanism:no_such_chemical") == null, "an unknown id has a key");
        helper.succeed();
    }

    /** A label given a hydrogen tank counts the network's hydrogen; its settings save and load. */
    private static void labelCountsChemical(GameTestHelper helper) {
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 1_000_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        SmartLabelBlockEntity label = SmartLabelGameTests.label(helper, NetworkGameTests.at(3), Direction.EAST,
                LabelSettings.DEFAULT);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack tank = tank(helper, hydrogen, 1_000);
        player.setItemInHand(InteractionHand.MAIN_HAND, tank);
        BlockPos at = helper.absolutePos(NetworkGameTests.at(3));
        helper.getBlockState(NetworkGameTests.at(3)).useItemOn(tank, helper.getLevel(), player,
                InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.EAST, at, false));
        helper.assertValueEqual(label.settings(), LabelSettings.DEFAULT.withOther(hydrogen), "the label's settings");
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        helper.assertValueEqual(LabelSettings.CODEC
                .parse(ops, LabelSettings.CODEC.encodeStart(ops, label.settings()).getOrThrow()).getOrThrow(),
                label.settings(), "saved and loaded");
        ServerPlayer viewer = NetworkGameTests.player(helper.getLevel(), "kind_label_viewer");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(label.network() != null, "no network"))
                .thenExecute(() -> NetworkGameTests.insert(label.network(), hydrogen, 7_000))
                .thenWaitUntil(() -> SmartLabelGameTests.watch(helper, viewer, label))
                .thenWaitUntil(() -> SmartLabelGameTests.assertSent(helper, label, LabelUpdate.FROM_NETWORK, 7_000, 0))
                .thenSucceed();
    }

    /**
     * A label used with a water bucket counts buckets: labels never take a bucket's fluid. Pins behaviour that predates
     * other kinds (a guard for later changes, not a regression test of a fix).
     */
    private static void labelBucketCountsBucket(GameTestHelper helper) {
        SmartLabelBlockEntity label = SmartLabelGameTests.label(helper, NetworkGameTests.at(3), Direction.EAST,
                LabelSettings.DEFAULT);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack bucket = new ItemStack(Items.WATER_BUCKET);
        player.setItemInHand(InteractionHand.MAIN_HAND, bucket);
        BlockPos at = helper.absolutePos(NetworkGameTests.at(3));
        helper.getBlockState(NetworkGameTests.at(3)).useItemOn(bucket, helper.getLevel(), player,
                InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.EAST, at, false));
        helper.assertValueEqual(label.settings(), LabelSettings.DEFAULT.withItem(Items.WATER_BUCKET),
                "the bucket item, not water");
        helper.succeed();
    }

    /**
     * A label counting a kind no loaded mod registers keeps it through a save and a load, unchanged. Pins what
     * {@code StoredKey.CODEC} already does for unknown resources (a guard, not a regression test of a fix).
     */
    private static void labelUnknownKindKept(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CompoundTag other = new CompoundTag();
        other.putString(StoredKey.TYPE_FIELD, "maxtech_missing:essence");
        other.putString("id", "maxtech_missing:ignis");
        CompoundTag saved = new CompoundTag();
        saved.putString("mode", "item");
        saved.put("other", other);
        LabelSettings loaded = LabelSettings.CODEC.parse(ops, saved).getOrThrow();
        helper.assertTrue(loaded.other().isPresent() && loaded.other().get().isUnknown(), "an unknown resource");
        CompoundTag again = (CompoundTag) LabelSettings.CODEC.encodeStart(ops, loaded).getOrThrow();
        helper.assertValueEqual(again.get("other"), other, "saved back unchanged");
        helper.succeed();
    }

    /**
     * Settings never name energy or an unknown resource: no id finds one, a kind no mod registers or an item's id finds
     * nothing, energy has no keys to pick, and containers give a bucket's fluid only when asked, nothing for a plain
     * item.
     */
    private static void picksRefuse(GameTestHelper helper) {
        ResourceLocation energy = ResourceLocation.fromNamespaceAndPath("maxtech_lib", "energy");
        helper.assertTrue(ResourcePicks.otherById(energy).isEmpty(), "energy by its kind's id");
        helper.assertTrue(ResourcePicks.byId(ResourceTypes.ENERGY, energy).isEmpty(), "energy by id");
        helper.assertTrue(
                ResourcePicks.otherById(ResourceLocation.fromNamespaceAndPath("maxtech_missing", "ignis")).isEmpty(),
                "a resource of a kind no mod registers");
        helper.assertTrue(ResourcePicks.otherById(ResourceLocation.withDefaultNamespace("stone")).isEmpty(),
                "an item is no other kind");
        List<StoredKey<?>> found = new ArrayList<>();
        ResourcePicks.search("", key -> true, 1_000, found);
        for (StoredKey<?> key : found) {
            helper.assertTrue(StorageKeys.storable(key) && key.type() != ResourceTypes.ENERGY, "searched " + key);
        }
        helper.assertTrue(ResourcePicks.contained(new ItemStack(Items.WATER_BUCKET), false).isEmpty(),
                "no fluid unless asked");
        helper.assertValueEqual(ResourcePicks.contained(new ItemStack(Items.WATER_BUCKET), true),
                Optional.<StoredKey<?>>of(StorageKeys.of(FluidKey.of(Fluids.WATER))), "water when asked");
        helper.assertTrue(ResourcePicks.contained(new ItemStack(Items.STONE), true).isEmpty(),
                "a plain item holds none");
        helper.succeed();
    }

    /**
     * Templates and layout scripts name a chemical by its id where they name an item: {@code {icon}} and
     * {@code {count}} in a template, {@code icon} and {@code grid} in a script parse without a problem, and the icon's
     * id resolves to the chemical the screen draws; an id nothing has is still a problem.
     */
    private static void templateIcons(GameTestHelper helper) {
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        DisplayTemplate template = Templates.parse("{icon mekanism:hydrogen} {count mekanism:hydrogen}");
        helper.assertValueEqual(template.problems(), List.of(), "the template's problems");
        DisplayTemplate.Icon icon = null;
        for (DisplayTemplate.Line line : template.lines()) {
            for (DisplayTemplate.Run run : line.left()) {
                if (run instanceof DisplayTemplate.Icon found) {
                    icon = found;
                }
            }
        }
        helper.assertTrue(icon != null, "an icon widget");
        helper.assertValueEqual(Templates.key(Objects.requireNonNull(icon).item()), hydrogen, "the icon's chemical");
        LayoutScript script = Templates.parseScript("#script\nicon mekanism:hydrogen\ngrid mekanism:hydrogen");
        helper.assertValueEqual(script.problems(), List.of(), "the script's problems");
        helper.assertFalse(Templates.parse("{icon mekanism:no_such_chemical}").problems().isEmpty(),
                "an id nothing has");
        helper.succeed();
    }

    /** A label saved with an item and no other kind loads as before and saves back the same tag. */
    private static void labelOldSettingsLoad(GameTestHelper helper) {
        RegistryOps<Tag> ops = CellGameTests.ops(helper);
        CompoundTag old = new CompoundTag();
        old.putString("mode", "item");
        old.putString("item", "minecraft:cobblestone");
        LabelSettings loaded = LabelSettings.CODEC.parse(ops, old).getOrThrow();
        helper.assertValueEqual(loaded, LabelSettings.DEFAULT.withItem(Items.COBBLESTONE), "the old label");
        helper.assertValueEqual(loaded.other(), Optional.<StoredKey<?>>empty(), "no other kind");
        CompoundTag again = (CompoundTag) LabelSettings.CODEC.encodeStart(ops, loaded).getOrThrow();
        helper.assertValueEqual(again.getString("item"), "minecraft:cobblestone", "the item saved back");
        helper.assertFalse(again.contains("other"), "saved back without another kind");
        helper.succeed();
    }

    /** A fluid amount node reading hydrogen feeds a compare: no below 1,000 mB, yes once the network holds 5,000. */
    private static void logicComparesChemical(GameTestHelper helper) {
        StoredKey<?> hydrogen = PortResourceGameTests.chemical(helper, "mekanism:hydrogen");
        LogicControllerBlockEntity entity = LogicControllerGameTests.setUp(helper, "kind_logic");
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph()
                .node(1, StorageNodes.FLUID_AMOUNT, s -> s.withItem("fluid", LogicKey.of(hydrogen)))
                .node(2, NodeTypes.COMPARE, s -> s.withNumber("threshold", 1_000)).wire(1, "amount_mb", 2, "value")
                .build();
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity)).thenExecute(() -> {
            NetworkGameTests.insert(LogicControllerGameTests.network(helper, entity), hydrogen, 400);
            entity.worker().setGraph(0, "Hydrogen", graph);
        }).thenWaitUntil(() -> helper.assertValueEqual(value(entity, 1, "amount_mb"), 400L, "400 mB read"))
                .thenExecute(() -> {
                    helper.assertValueEqual(value(entity, 2, "result"), 0L, "below the limit");
                    NetworkState network = LogicControllerGameTests.network(helper, entity);
                    NetworkGameTests.insert(network, hydrogen, 4_600);
                }).thenWaitUntil(() -> helper.assertValueEqual(value(entity, 2, "result"), 1L, "above the limit"))
                .thenExecute(() -> helper.assertValueEqual(value(entity, 1, "amount_mb"), 5_000L, "5,000 mB read"))
                .thenSucceed();
    }

    private static long value(LogicControllerBlockEntity entity, int node, String output) {
        return entity.worker().evaluator(0).map(evaluator -> evaluator.value(evaluator.graph().slot(node, output)))
                .orElse(-1L);
    }
}
