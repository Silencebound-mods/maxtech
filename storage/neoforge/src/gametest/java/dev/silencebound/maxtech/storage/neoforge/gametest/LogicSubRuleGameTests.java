package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.SubRule;
import dev.silencebound.maxtech.lib.logic.SubRules;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.logic.controller.EditorPayloads;
import dev.silencebound.maxtech.storage.logic.controller.EditorTexts;
import dev.silencebound.maxtech.storage.logic.controller.GraphSharing;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicEditing;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.logic.controller.SharePayloads;
import dev.silencebound.maxtech.storage.logic.nodes.StorageActions;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Sub-rules on a network (canvas batch 2): a sub-rule changed in one rule's editor reaches every rule on the network
 * that uses it, a save from an editor that did not change it keeps the network's version, a rule saves and loads with
 * its sub-rules, an exported rule carries its sub-rules and an import never overwrites the network's, and the server
 * refuses damaged sub-rule data.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class LogicSubRuleGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final List<String> NAMES = new ArrayList<>();
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final long ID = 5;

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("logic_subrule_change_reaches_the_network", LogicSubRuleGameTests::spreads);
        register("logic_subrule_export_carries_it", LogicSubRuleGameTests::export);
        register("logic_subrule_bad_data_refused", LogicSubRuleGameTests::refused);
        register("logic_subrule_editor_offers_the_networks", LogicSubRuleGameTests::offered);
    }

    private LogicSubRuleGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("logic_subrule"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 300);
        }
    }

    /** A cobblestone crossing whose notice is a sub-rule (id {@link #ID}) saying {@code text}. */
    static LogicGraph<LogicKey> rule(String text) {
        return SubRules.extract(LogicControllerGameTests.crossesNotify(COBBLE, 10, "full"), List.of(2), ID, "Alarm")
                .made().map(made -> withText(made.graph(), text)).orElseThrow();
    }

    /** {@code graph} with its sub-rule's notice saying {@code text}. */
    private static LogicGraph<LogicKey> withText(LogicGraph<LogicKey> graph, String text) {
        SubRule<LogicKey> rule = graph.subRule(ID).orElseThrow();
        List<LogicNode<LogicKey>> nodes = new ArrayList<>();
        for (LogicNode<LogicKey> node : rule.body().nodes()) {
            nodes.add(node.type() == StorageActions.NOTIFY
                    ? node.withSettings(node.settings().withText("text", text))
                    : node);
        }
        return graph.withSubRules(List.of(rule.withBody(new LogicGraph<>(nodes, rule.body().wires()))));
    }

    /** The text of the notice inside graph {@code index}'s sub-rule on {@code entity}. */
    private static String text(LogicControllerBlockEntity entity, int index) {
        for (LogicNode<LogicKey> node : entity.worker().graph(index).subRule(ID).orElseThrow().body().nodes()) {
            if (node.type() == StorageActions.NOTIFY) {
                return node.settings().text("text").orElse("");
            }
        }
        return "";
    }

    private static EditorPayloads.Save save(GameTestHelper helper, int id, LogicGraph<LogicKey> graph,
            List<Long> edited) {
        return new EditorPayloads.Save(id, 0, "Alarm rule",
                LogicEditing.encode(helper.getLevel().registryAccess(), graph), List.of(), edited);
    }

    /**
     * Two controllers on one network each run a rule with sub-rule {@link #ID}. Changing it in the first controller's
     * editor changes the second's rule too; a later save of the first from an editor that did not change it (an older
     * copy) keeps the change. The rule saves and loads with its sub-rule unchanged.
     */
    private static void spreads(GameTestHelper helper) {
        LogicControllerBlockEntity first = LogicControllerGameTests.setUp(helper, "sr_owner");
        ServerPlayer owner = LogicShareGameTests.near(helper, "sr_owner");
        first.setOwner(OwnerRecord.of(owner));
        LogicControllerBlockEntity second = LogicShareGameTests.second(helper, owner);
        helper.startSequence().thenWaitUntil(() -> {
            LogicControllerGameTests.network(helper, first);
            LogicControllerGameTests.network(helper, second);
        }).thenExecute(() -> {
            first.worker().setGraph(0, "Alarm rule", rule("full"));
            second.worker().setGraph(0, "Other", rule("full"));
            helper.assertTrue(first.worker().errors(0).isEmpty(), "compiles: " + first.worker().errors(0));
            LogicShareGameTests.menu(owner, 3, first);
            LogicShareGameTests.present(helper, LogicEditing.open(owner, 3, 0), "the editor");
            EditorPayloads.Saved saved = LogicShareGameTests.present(helper,
                    LogicEditing.save(owner, save(helper, 3, rule("cobble is full"), List.of(ID))), "an answer");
            helper.assertTrue(saved.saved(), "saved: " + saved.refusal());
            helper.assertValueEqual(text(second, 0), "cobble is full", "the other controller's rule follows");
            helper.assertTrue(second.worker().errors(0).isEmpty(), "and still compiles");
        }).thenIdle(LogicEditing.SAVE_INTERVAL + 1).thenExecute(() -> {
            EditorPayloads.Saved stale = LogicShareGameTests.present(helper,
                    LogicEditing.save(owner, save(helper, 3, rule("full"), List.of())), "an answer");
            helper.assertTrue(stale.saved(), "saved: " + stale.refusal());
            helper.assertValueEqual(text(first, 0), "cobble is full", "an editor that did not change it keeps it");
            helper.assertValueEqual(text(second, 0), "cobble is full", "and so does the network");

            LogicGraph<LogicKey> graph = first.worker().graph(0);
            Tag tag = LogicKey.GRAPH_CODEC
                    .encodeStart(helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE), graph)
                    .getOrThrow();
            helper.assertValueEqual(LogicKey.GRAPH_CODEC
                    .parse(helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE), tag)
                    .getOrThrow(), graph, "saves and loads with its sub-rule");
            helper.succeed();
        });
    }

    /**
     * A rule exported from one controller carries its sub-rule; imported into a controller whose network has another
     * version of the same id, it keeps its own under a new id and the network's rule is untouched.
     */
    private static void export(GameTestHelper helper) {
        LogicControllerBlockEntity from = LogicControllerGameTests.setUp(helper, "sr_export");
        ServerPlayer owner = LogicShareGameTests.near(helper, "sr_export");
        from.setOwner(OwnerRecord.of(owner));
        LogicControllerBlockEntity to = LogicShareGameTests.second(helper, owner);
        helper.startSequence().thenWaitUntil(() -> {
            LogicControllerGameTests.network(helper, from);
            LogicControllerGameTests.network(helper, to);
        }).thenExecute(() -> {
            from.worker().setGraph(0, "Exported", rule("exported"));
            to.worker().setGraph(0, "Resident", rule("resident"));
            LogicShareGameTests.menu(owner, 3, from);
            SharePayloads.Exported exported = LogicShareGameTests.present(helper,
                    GraphSharing.export(owner, 3, 0, SharePayloads.TO_CLIPBOARD), "an export");
            LogicShareGameTests.menu(owner, 4, to);
            SharePayloads.Imported imported = LogicShareGameTests.present(helper,
                    GraphSharing.importGraph(owner, 4, exported.text()), "an answer");
            helper.assertTrue(imported.added(), "imported: " + imported.message() + " " + imported.args());
            LogicGraph<LogicKey> copy = to.worker().graph(imported.index());
            helper.assertValueEqual(copy.subRules().size(), 1, "the sub-rule came along");
            SubRule<LogicKey> carried = copy.subRules().get(0);
            helper.assertTrue(carried.id() != ID, "a clash gets a new id");
            helper.assertValueEqual(text(to, 0), "resident", "the network's version is untouched");
            helper.assertTrue(to.worker().errors(imported.index()).isEmpty(),
                    "the import compiles: " + to.worker().errors(imported.index()));
            helper.assertValueEqual(carried.withId(ID), rule("exported").subRules().get(0), "the same sub-rule");
            helper.succeed();
        });
    }

    /**
     * The editor opening a rule of another controller on the network gets the network's sub-rules with it, for the
     * palette; saving the rule without using them saves none.
     */
    private static void offered(GameTestHelper helper) {
        LogicControllerBlockEntity first = LogicControllerGameTests.setUp(helper, "sr_offer");
        ServerPlayer owner = LogicShareGameTests.near(helper, "sr_offer");
        first.setOwner(OwnerRecord.of(owner));
        LogicControllerBlockEntity second = LogicShareGameTests.second(helper, owner);
        helper.startSequence().thenWaitUntil(() -> {
            LogicControllerGameTests.network(helper, first);
            LogicControllerGameTests.network(helper, second);
        }).thenExecute(() -> {
            first.worker().setGraph(0, "Uses it", rule("full"));
            second.worker().setGraph(0, "Plain", LogicControllerGameTests.crossesNotify(COBBLE, 10, "plain"));
            LogicShareGameTests.menu(owner, 3, second);
            EditorPayloads.Graph opened = LogicShareGameTests.present(helper, LogicEditing.open(owner, 3, 0),
                    "the editor");
            LogicGraph<LogicKey> sent = LogicEditing.decode(helper.getLevel().registryAccess(), opened.graph())
                    .orElseThrow();
            helper.assertValueEqual(sent.subRules().size(), 1, "the network's sub-rule comes along");
            helper.assertValueEqual(sent.subRules().get(0).id(), ID, "by id");
            EditorPayloads.Saved saved = LogicShareGameTests.present(helper,
                    LogicEditing.save(owner, save(helper, 3, SubRules.pruned(sent), List.of())), "an answer");
            helper.assertTrue(saved.saved(), "saved: " + saved.refusal());
            helper.assertValueEqual(second.worker().graph(0).subRules().size(), 0, "unused, so not saved");
            helper.succeed();
        });
    }

    /** A save whose sub-rules share an id, or have id 0, is refused and saves nothing. */
    private static void refused(GameTestHelper helper) {
        LogicControllerBlockEntity entity = LogicControllerGameTests.setUp(helper, "sr_refused");
        ServerPlayer owner = LogicShareGameTests.near(helper, "sr_refused");
        entity.setOwner(OwnerRecord.of(owner));
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity)).thenExecute(() -> {
            LogicShareGameTests.menu(owner, 3, entity);
            LogicShareGameTests.present(helper, LogicEditing.open(owner, 3, 0), "the editor");
            LogicGraph<LogicKey> good = rule("x");
            SubRule<LogicKey> rule = good.subRules().get(0);
            EditorPayloads.Saved twice = LogicShareGameTests.present(helper,
                    LogicEditing.save(owner, save(helper, 3, good.withSubRules(List.of(rule, rule)), List.of())),
                    "an answer");
            helper.assertTrue(!twice.saved(), "one id twice is refused");
            helper.assertValueEqual(twice.refusal(), EditorTexts.REFUSED_SUBRULES, "refusal");
            helper.assertValueEqual(entity.worker().size(), 0, "nothing saved");
        }).thenIdle(LogicEditing.SAVE_INTERVAL + 1).thenExecute(() -> {
            CompoundTag tag = LogicEditing.encode(helper.getLevel().registryAccess(), rule("x"));
            tag.getList("subrules", Tag.TAG_COMPOUND).getCompound(0).putLong("id", 0);
            EditorPayloads.Saved zero = LogicShareGameTests.present(helper,
                    LogicEditing.save(owner, new EditorPayloads.Save(3, 0, "x", tag)), "an answer");
            helper.assertValueEqual(zero.refusal(), EditorTexts.REFUSED_UNREADABLE, "id 0 does not decode");
            helper.assertValueEqual(entity.worker().size(), 0, "nothing saved");
            helper.succeed();
        });
    }
}
