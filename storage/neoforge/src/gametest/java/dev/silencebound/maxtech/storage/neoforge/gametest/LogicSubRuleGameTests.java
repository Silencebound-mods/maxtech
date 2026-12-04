package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.PortType;
import dev.silencebound.maxtech.lib.logic.SubRule;
import dev.silencebound.maxtech.lib.logic.SubRules;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.logic.controller.EditorPayloads;
import dev.silencebound.maxtech.storage.logic.controller.EditorTexts;
import dev.silencebound.maxtech.storage.logic.controller.GraphSharing;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlock;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicEditing;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.logic.controller.SharePayloads;
import dev.silencebound.maxtech.storage.logic.nodes.StorageActions;
import dev.silencebound.maxtech.storage.logic.nodes.StorageNodes;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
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
        register("logic_subrule_other_owner_untouched", LogicSubRuleGameTests::otherOwner);
        register("logic_subrule_open_rule_skipped", LogicSubRuleGameTests::openElsewhere);
        register("logic_subrule_newest_wins_after_merge", LogicSubRuleGameTests::splitAndMerge);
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
        return rule(text, 10);
    }

    /** A crossing of {@code limit} cobblestone whose notice is a sub-rule (id {@link #ID}) saying {@code text}. */
    static LogicGraph<LogicKey> rule(String text, long limit) {
        return SubRules.extract(LogicControllerGameTests.crossesNotify(COBBLE, limit, "full"), List.of(2), ID, "Alarm")
                .made().map(made -> withText(made.graph(), text)).orElseThrow();
    }

    /** {@code graph} with its sub-rule at revision {@code rev}. */
    private static LogicGraph<LogicKey> withRev(LogicGraph<LogicKey> graph, long rev) {
        return graph.withSubRules(List.of(graph.subRule(ID).orElseThrow().withRev(rev)));
    }

    /** The crossing limit of graph {@code index} on {@code entity}. */
    private static long limit(LogicControllerBlockEntity entity, int index) {
        for (LogicNode<LogicKey> node : entity.worker().graph(index).nodes()) {
            if (node.type() == StorageNodes.COUNT_CROSSES) {
                return node.settings().number("threshold").orElse(-1);
            }
        }
        return -1;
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
            helper.assertValueEqual(saved.spread(), new EditorPayloads.Spread(1, 0, 0), "the saver hears of it");
            SubRule<LogicKey> spread = second.worker().graph(0).subRule(ID).orElseThrow();
            helper.assertValueEqual(spread, first.worker().graph(0).subRule(ID).orElseThrow(), "one version");
            helper.assertValueEqual(spread.rev(), 1L, "one revision on");
        }).thenIdle(LogicEditing.SAVE_INTERVAL + 1).thenExecute(() -> {
            // The editor still shows the version from before the change, and the player only changed the limit.
            EditorPayloads.Saved stale = LogicShareGameTests.present(helper,
                    LogicEditing.save(owner, save(helper, 3, rule("full", 20), List.of())), "an answer");
            helper.assertTrue(stale.saved(), "saved: " + stale.refusal());
            helper.assertValueEqual(limit(first, 0), 20L, "the rest of the save went through");
            helper.assertValueEqual(text(first, 0), "cobble is full", "an editor that did not change it keeps it");
            helper.assertValueEqual(first.worker().graph(0).subRule(ID).orElseThrow().rev(), 1L, "at its revision");
            helper.assertValueEqual(text(second, 0), "cobble is full", "and so does the network");
            helper.assertValueEqual(stale.spread(), EditorPayloads.Spread.NONE, "nothing to carry");
            helper.assertValueEqual(limit(second, 0), 10L, "the other rule's own nodes are its own");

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

            // A player who may edit only the second controller is offered nothing from the first.
            ServerPlayer stranger = LogicShareGameTests.near(helper, "sr_offer_other");
            second.setOwner(OwnerRecord.of(stranger));
            LogicShareGameTests.menu(stranger, 4, second);
            EditorPayloads.Graph theirs = LogicShareGameTests.present(helper, LogicEditing.open(stranger, 4, 0),
                    "the stranger's editor");
            helper.assertValueEqual(LogicEditing.decode(helper.getLevel().registryAccess(), theirs.graph())
                    .orElseThrow().subRules().size(), 0, "no sub-rule from a controller they may not edit");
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
        }).thenIdle(LogicEditing.SAVE_INTERVAL + 1).thenExecute(() -> {
            int max = StorageServerConfig.LOGIC_MAX_NODES.getAsInt();
            refusedBody(helper, owner, entity, body -> {
                for (int i = 0; i < max; i++) {
                    body.add(new LogicNode<>(100 + i, NodeTypes.CONSTANT, 0, i, NodeSettings.empty()));
                }
            }, "a body over logic.maxNodes");
        }).thenIdle(LogicEditing.SAVE_INTERVAL + 1).thenExecute(() -> refusedBody(helper, owner, entity, body -> {
            for (int i = 0; i <= SubRules.MAX_PORTS; i++) {
                body.add(new LogicNode<>(100 + i, NodeTypes.SUBRULE_INPUT, 0, i,
                        SubRules.boundary("in " + i, PortType.NUMBER)));
            }
        }, "more than " + SubRules.MAX_PORTS + " inputs")).thenIdle(LogicEditing.SAVE_INTERVAL + 1)
                .thenExecute(() -> refusedBody(helper, owner, entity,
                        body -> body.add(new LogicNode<>(100, NodeTypes.SUBRULE, 0, 0,
                                NodeSettings.<LogicKey>empty().withNumber(SubRules.ID, 999))),
                        "a sub-rule node inside naming no sub-rule of the rule"))
                .thenSucceed();
    }

    /** Saves rule("x") with {@code grow} adding nodes to its sub-rule's body; checks the server refuses it. */
    private static void refusedBody(GameTestHelper helper, ServerPlayer owner, LogicControllerBlockEntity entity,
            Consumer<List<LogicNode<LogicKey>>> grow, String what) {
        LogicGraph<LogicKey> good = rule("x");
        SubRule<LogicKey> rule = good.subRules().get(0);
        List<LogicNode<LogicKey>> nodes = new ArrayList<>(rule.body().nodes());
        grow.accept(nodes);
        LogicGraph<LogicKey> bad = good
                .withSubRules(List.of(rule.withBody(new LogicGraph<>(nodes, rule.body().wires()))));
        EditorPayloads.Saved answer = LogicShareGameTests.present(helper,
                LogicEditing.save(owner, save(helper, 3, bad, List.of(ID))), "an answer");
        helper.assertValueEqual(answer.refusal(), EditorTexts.REFUSED_SUBRULES, what);
        helper.assertValueEqual(entity.worker().size(), 0, "nothing saved after " + what);
    }

    /**
     * Two controllers on one network, owned by two players who may not use each other's, both run sub-rule {@link #ID},
     * the second at a higher revision. A save in the first never takes the second's version, a change there never
     * reaches the second (and says it skipped one rule), and the second owner's save never takes the first's change.
     */
    private static void otherOwner(GameTestHelper helper) {
        LogicControllerBlockEntity first = LogicControllerGameTests.setUp(helper, "sr_alice");
        ServerPlayer alice = LogicShareGameTests.near(helper, "sr_alice");
        first.setOwner(OwnerRecord.of(alice));
        ServerPlayer bob = LogicShareGameTests.near(helper, "sr_bob");
        LogicControllerBlockEntity second = LogicShareGameTests.second(helper, bob);
        helper.startSequence().thenWaitUntil(() -> {
            LogicControllerGameTests.network(helper, first);
            LogicControllerGameTests.network(helper, second);
        }).thenExecute(() -> {
            helper.assertTrue(!LogicControllerBlock.canEdit(alice, second), "alice may not edit bob's controller");
            first.worker().setGraph(0, "Alice", rule("alice"));
            second.worker().setGraph(0, "Bob", withRev(rule("bob's secret"), 5));
            LogicShareGameTests.menu(alice, 3, first);
            LogicShareGameTests.present(helper, LogicEditing.open(alice, 3, 0), "alice's editor");
            EditorPayloads.Saved plain = LogicShareGameTests.present(helper,
                    LogicEditing.save(alice, save(helper, 3, rule("alice"), List.of())), "an answer");
            helper.assertTrue(plain.saved(), "saved: " + plain.refusal());
            helper.assertValueEqual(text(first, 0), "alice", "bob's newer version does not reach alice");
        }).thenIdle(LogicEditing.SAVE_INTERVAL + 1).thenExecute(() -> {
            EditorPayloads.Saved changed = LogicShareGameTests.present(helper,
                    LogicEditing.save(alice, save(helper, 3, rule("alice changed"), List.of(ID))), "an answer");
            helper.assertTrue(changed.saved(), "saved: " + changed.refusal());
            helper.assertValueEqual(text(first, 0), "alice changed", "alice's rule changed");
            helper.assertValueEqual(text(second, 0), "bob's secret", "bob's did not");
            helper.assertValueEqual(changed.spread(), new EditorPayloads.Spread(0, 1, 0), "one rule skipped");

            LogicShareGameTests.menu(bob, 4, second);
            LogicShareGameTests.present(helper, LogicEditing.open(bob, 4, 0), "bob's editor");
            EditorPayloads.Saved bobs = LogicShareGameTests.present(helper,
                    LogicEditing.save(bob,
                            new EditorPayloads.Save(4, 0, "Bob",
                                    LogicEditing.encode(helper.getLevel().registryAccess(), rule("bob's secret")),
                                    List.of(), List.of())),
                    "an answer");
            helper.assertTrue(bobs.saved(), "saved: " + bobs.refusal());
            helper.assertValueEqual(text(second, 0), "bob's secret", "bob's save does not take alice's change");
            helper.assertValueEqual(text(first, 0), "alice changed", "nor change alice's rule");
            helper.succeed();
        });
    }

    /**
     * A change to sub-rule {@link #ID} skips a rule another player has open in the editor and says so; the rule takes
     * it from the network on its next save.
     */
    private static void openElsewhere(GameTestHelper helper) {
        LogicControllerBlockEntity first = LogicControllerGameTests.setUp(helper, "sr_lock_owner");
        ServerPlayer owner = LogicShareGameTests.near(helper, "sr_lock_owner");
        ServerPlayer friend = LogicShareGameTests.near(helper, "sr_lock_friend");
        LogicControllerBlockEntity second = LogicShareGameTests.second(helper, owner);
        // The friend may edit both controllers, so their own save sets their rule against the first's version too.
        OwnerRecord shared = new OwnerRecord(owner.getUUID(), owner.getGameProfile().getName(),
                List.of(friend.getUUID()), false);
        first.setOwner(shared);
        second.setOwner(shared);
        helper.startSequence().thenWaitUntil(() -> {
            LogicControllerGameTests.network(helper, first);
            LogicControllerGameTests.network(helper, second);
        }).thenExecute(() -> {
            first.worker().setGraph(0, "Mine", rule("old"));
            second.worker().setGraph(0, "Open", rule("old"));
            LogicShareGameTests.menu(friend, 5, second);
            LogicShareGameTests.present(helper, LogicEditing.open(friend, 5, 0), "the friend's editor");
            helper.assertValueEqual(second.editors().editor(0).orElse(""), "sr_lock_friend", "held by the friend");
            LogicShareGameTests.menu(owner, 3, first);
            LogicShareGameTests.present(helper, LogicEditing.open(owner, 3, 0), "the owner's editor");
            EditorPayloads.Saved saved = LogicShareGameTests.present(helper,
                    LogicEditing.save(owner, save(helper, 3, rule("new"), List.of(ID))), "an answer");
            helper.assertTrue(saved.saved(), "saved: " + saved.refusal());
            helper.assertValueEqual(text(second, 0), "old", "the open rule is left alone");
            helper.assertValueEqual(saved.spread(), new EditorPayloads.Spread(0, 1, 0), "and counted as skipped");
            EditorPayloads.Saved friends = LogicShareGameTests.present(helper,
                    LogicEditing.save(friend,
                            new EditorPayloads.Save(5, 0, "Open",
                                    LogicEditing.encode(helper.getLevel().registryAccess(), rule("old")), List.of(),
                                    List.of())),
                    "an answer");
            helper.assertTrue(friends.saved(), "saved: " + friends.refusal());
            helper.assertValueEqual(text(second, 0), "new", "its next save takes the network's newer version");
            helper.succeed();
        });
    }

    /**
     * Two controllers sharing sub-rule {@link #ID} are cut apart: a change on one side stays there. The first side
     * changes it more often; once joined again, a save on the first side from an editor that did not change it keeps
     * the newer version and carries it to the second, though the second's controller comes first on the network.
     */
    private static void splitAndMerge(GameTestHelper helper) {
        LogicControllerBlockEntity first = LogicControllerGameTests.setUp(helper, "sr_split");
        ServerPlayer owner = LogicShareGameTests.near(helper, "sr_split");
        first.setOwner(OwnerRecord.of(owner));
        LogicControllerBlockEntity second = LogicShareGameTests.second(helper, owner);
        BlockPos link = NetworkGameTests.at(2);
        helper.startSequence().thenWaitUntil(() -> {
            LogicControllerGameTests.network(helper, first);
            LogicControllerGameTests.network(helper, second);
        }).thenExecute(() -> {
            first.worker().setGraph(0, "First", rule("base"));
            second.worker().setGraph(0, "Second", rule("base"));
            helper.setBlock(link, Blocks.AIR);
        }).thenWaitUntil(() -> helper.assertTrue(first.network() != second.network(), "split")).thenExecute(() -> {
            LogicShareGameTests.menu(owner, 3, first);
            LogicShareGameTests.present(helper, LogicEditing.open(owner, 3, 0), "the editor");
            EditorPayloads.Saved saved = LogicShareGameTests.present(helper,
                    LogicEditing.save(owner, save(helper, 3, rule("first side"), List.of(ID))), "an answer");
            helper.assertTrue(saved.saved(), "saved: " + saved.refusal());
            helper.assertValueEqual(text(second, 0), "base", "the other side keeps its version");
            // Changed twice more on this side, once on the other.
            first.worker().setGraph(0, "First", withRev(rule("first side"), 3));
            second.worker().setGraph(0, "Second", withRev(rule("second side"), 1));
            NetworkGameTests.device(helper, link);
        }).thenWaitUntil(
                () -> helper.assertTrue(first.network() != null && first.network() == second.network(), "joined"))
                .thenIdle(LogicEditing.SAVE_INTERVAL + 1).thenExecute(() -> {
                    EditorPayloads.Saved stale = LogicShareGameTests.present(helper,
                            LogicEditing.save(owner, save(helper, 3, rule("first side"), List.of())), "an answer");
                    helper.assertTrue(stale.saved(), "saved: " + stale.refusal());
                    helper.assertValueEqual(text(first, 0), "first side", "the newer version stays");
                    helper.assertValueEqual(text(second, 0), "first side", "and reaches the other side");
                    helper.assertValueEqual(stale.spread(), new EditorPayloads.Spread(1, 0, 0), "said so");
                    helper.succeed();
                });
    }
}
