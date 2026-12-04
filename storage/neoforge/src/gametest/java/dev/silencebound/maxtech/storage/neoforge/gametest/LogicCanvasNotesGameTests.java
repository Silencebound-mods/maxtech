package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.logic.CanvasLayout;
import dev.silencebound.maxtech.lib.logic.GraphText;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.Wire;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.logic.controller.EditorPayloads;
import dev.silencebound.maxtech.storage.logic.controller.EditorTexts;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerMenu;
import dev.silencebound.maxtech.storage.logic.controller.LogicEditing;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.logic.controller.LogicWorker;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.jspecify.annotations.Nullable;

/**
 * Sticky notes and reroute points (logic canvas batch 3) save with a rule from the editor, travel in its exports and
 * leave the rule running as before; the server refuses notes past their caps.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class LogicCanvasNotesGameTests {
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    private static final List<String> NAMES = new ArrayList<>();
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register("logic_canvas_notes_saved_and_exported", LogicCanvasNotesGameTests::savedAndExported);
        register("logic_canvas_notes_caps_refused", LogicCanvasNotesGameTests::capsRefused);
    }

    private LogicCanvasNotesGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        NAMES.add(name);
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("logic_canvas_notes"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, STRUCTURE, 200);
        }
    }

    private static ServerPlayer near(GameTestHelper helper, String name) {
        ServerPlayer player = NetworkGameTests.player(helper.getLevel(), name);
        player.setPos(helper.absolutePos(NetworkGameTests.at(3)).getCenter());
        return player;
    }

    private static <T> T present(@Nullable T value, String what) {
        if (value == null) {
            throw new GameTestAssertException("expected " + what);
        }
        return value;
    }

    /** "More than 100 cobblestone" into a notice, with a note and its wire bent twice. */
    private static LogicGraph<LogicKey> annotated() {
        LogicGraph<LogicKey> graph = LogicControllerGameTests.crossesNotify(COBBLE, 100, "full");
        Wire wire = graph.wires().get(0);
        return graph
                .withLayout(new CanvasLayout(List.of(new CanvasLayout.Note(1, 0, -40, "Warns when cobble piles up")),
                        List.of(new CanvasLayout.Reroute(wire, List.of(60, 40, 100, 40)))));
    }

    private static LogicControllerBlockEntity opened(GameTestHelper helper, ServerPlayer owner, int containerId) {
        LogicControllerBlockEntity entity = LogicControllerGameTests.setUp(helper, owner.getGameProfile().getName());
        entity.setOwner(OwnerRecord.of(owner));
        LogicControllerMenu menu = LogicControllerMenu.forController(containerId, entity);
        owner.containerMenu = menu;
        return entity;
    }

    /** Saved from the editor, the notes and points come back with the rule and in its export; the rule runs. */
    private static void savedAndExported(GameTestHelper helper) {
        ServerPlayer owner = near(helper, "ln_saver");
        LogicControllerBlockEntity entity = opened(helper, owner, 31);
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity)).thenExecute(() -> {
            present(LogicEditing.open(owner, 31, 0), "the editor");
            LogicGraph<LogicKey> graph = annotated();
            EditorPayloads.Saved saved = present(
                    LogicEditing
                            .save(owner,
                                    new EditorPayloads.Save(31, 0, "Cobble",
                                            LogicEditing.encode(helper.getLevel().registryAccess(), graph))),
                    "an answer");
            helper.assertTrue(saved.saved(), "saved: " + saved.refusal());
            helper.assertValueEqual(entity.worker().graph(0).layout(), graph.layout(), "notes and points kept");
            helper.assertValueEqual(entity.worker().status(0), LogicWorker.Status.RUNNING, "the rule runs");
            var ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
            String text = GraphText.write(LogicKey.GRAPH_CODEC, ops, "Cobble", entity.worker().graph(0)).orElseThrow();
            GraphText.Read<LogicKey> read = GraphText.read(text, GraphText.HARD_MAX_LENGTH, 64, LogicKey.GRAPH_CODEC,
                    ops);
            helper.assertValueEqual(read.graph().orElseThrow().layout(), graph.layout(), "in the export");
        }).thenSucceed();
    }

    /** A note text over the cap, or with a formatting code, does not decode: the save is refused and nothing saved. */
    private static void capsRefused(GameTestHelper helper) {
        ServerPlayer owner = near(helper, "ln_capper");
        LogicControllerBlockEntity entity = opened(helper, owner, 32);
        helper.startSequence().thenWaitUntil(() -> LogicControllerGameTests.network(helper, entity)).thenExecute(() -> {
            present(LogicEditing.open(owner, 32, 0), "the editor");
            CompoundTag tag = LogicEditing.encode(helper.getLevel().registryAccess(), annotated());
            ListTag notes = tag.getList("notes", Tag.TAG_COMPOUND);
            notes.getCompound(0).putString("text", "x".repeat(CanvasLayout.MAX_TEXT + 1));
            EditorPayloads.Saved refused = present(
                    LogicEditing.save(owner, new EditorPayloads.Save(32, 0, "Cobble", tag)), "an answer");
            helper.assertTrue(!refused.saved(), "a note over the cap is refused");
            helper.assertValueEqual(refused.refusal(), EditorTexts.REFUSED_UNREADABLE, "as unreadable");
            helper.assertValueEqual(entity.worker().size(), 0, "nothing saved");
        }).thenSucceed();
    }
}
