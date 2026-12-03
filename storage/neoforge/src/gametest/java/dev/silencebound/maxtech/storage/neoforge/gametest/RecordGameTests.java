package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.crafting.book.EditorPayloads;
import dev.silencebound.maxtech.storage.crafting.book.RecipeDraft;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.record.RecordContent;
import dev.silencebound.maxtech.storage.crafting.record.Recordings;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.iface.InterfaceMenu;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Record once (batch D): a hand craft in the furnace an interface faces becomes a kept recorded draft for the furnace,
 * or for the interface's group label, which saves as a new recorded recipe only while it is kept; Stop ends a recording
 * with what it saw; breaking the interface or logging out cancels it; the recorder and the interface's button start and
 * stop it, and a player without access is refused. Layout as in {@link BookTabGameTests}; the furnace has no fuel, so
 * only the test changes its slots.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class RecordGameTests {
    private static final String[] NAMES = {"record_furnace", "record_group_stop", "record_cancel", "recorder_use",
            "record_timeout", "record_unload", "record_edited"};
    private static final BlockPos IFACE = NetworkGameTests.at(4);
    private static final BlockPos FACED = NetworkGameTests.at(5);
    private static final StoredKey<ItemKey> RAW_IRON = StorageKeys.of(ItemKey.of(Items.RAW_IRON));
    private static final StoredKey<ItemKey> INGOT = StorageKeys.of(ItemKey.of(Items.IRON_INGOT));

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], RecordGameTests::smeltOnce);
        register(NAMES[1], RecordGameTests::groupStop);
        register(NAMES[2], RecordGameTests::cancel);
        register(NAMES[3], RecordGameTests::recorder);
        register(NAMES[4], RecordGameTests::timeout);
        register(NAMES[5], RecordGameTests::unload);
        register(NAMES[6], RecordGameTests::edited);
    }

    private RecordGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(MaxtechStorage.id("record"),
                StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    private static InterfaceBlockEntity iface(GameTestHelper helper) {
        return GameTestHelpers.getBlockEntity(helper, IFACE, InterfaceBlockEntity.class);
    }

    private static AbstractFurnaceBlockEntity furnace(GameTestHelper helper) {
        return GameTestHelpers.getBlockEntity(helper, FACED, AbstractFurnaceBlockEntity.class);
    }

    /** The furnace "smelts" by hand: the raw iron goes, an ingot shows up in the result slot. */
    private static void smelt(GameTestHelper helper) {
        furnace(helper).setItem(0, ItemStack.EMPTY);
        furnace(helper).setItem(2, new ItemStack(Items.IRON_INGOT));
        furnace(helper).setChanged();
    }

    private static void putIn(GameTestHelper helper) {
        furnace(helper).setItem(0, new ItemStack(Items.RAW_IRON));
        furnace(helper).setChanged();
    }

    private static Recipe kept(ServerPlayer player) {
        return Recordings.kept(player.getUUID()).orElseThrow(() -> new GameTestAssertException("nothing kept"));
    }

    /**
     * Raw iron in, an ingot out: once the furnace is still, the draft is kept for the furnace block, nothing goes into
     * the book, the editor info carries it, it saves as a recorded recipe once and is then gone; a recorded recipe
     * without a kept recording is refused.
     */
    private static void smeltOnce(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        ServerPlayer owner = players[0];
        Recipe[] again = new Recipe[1];
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    Recordings.dropKept(owner.getUUID());
                    helper.assertValueEqual(Recordings.start(owner, iface(helper).craft()), Recordings.Start.STARTED,
                            "started");
                    helper.assertTrue(Recordings.recordingOn(owner.getUUID(), iface(helper).craft()), "recording");
                }).thenIdle(5).thenExecute(() -> putIn(helper)).thenIdle(25).thenExecute(() -> smelt(helper))
                .thenWaitUntil(() -> helper.assertFalse(Recordings.recording(owner.getUUID()), "still recording"))
                .thenExecute(() -> {
                    Recipe recipe = kept(owner);
                    helper.assertValueEqual(recipe.source(), Recipe.Source.RECORDED, "recorded");
                    helper.assertValueEqual(recipe.mode(), Recipe.Mode.PROCESSING, "processing");
                    helper.assertValueEqual(recipe.picked(), List.<StoredKey<?>>of(RAW_IRON), "raw iron in");
                    helper.assertValueEqual(recipe.inputs().stream().map(PatternInput::amount).toList(), List.of(1L),
                            "one");
                    helper.assertValueEqual(recipe.outputs(), List.of(new PatternOutput(INGOT, 1, 1f)), "one ingot");
                    helper.assertValueEqual(recipe.worker(),
                            new WorkerType.Machine(
                                    new WorkerType.Target.Block(ResourceLocation.withDefaultNamespace("furnace"))),
                            "the furnace");
                    helper.assertValueEqual(BookTabGameTests.core(helper).book().size(), 0, "nothing saved");
                    BookTabGameTests.open(helper, owner, new ArrayList<>(), 31);
                    EditorPayloads.Info info = EditorPayloads.info(new EditorPayloads.AskInfo(31), owner);
                    helper.assertTrue(info != null && info.recorded().equals(Optional.of(recipe)) && !info.recording(),
                            "the info carries the kept draft");
                    RecipeDraft draft = RecipeDraft.recorded(recipe, helper.getLevel());
                    helper.assertFalse(draft.editing(), "a new recipe");
                    Recipe built = draft.build(helper.getLevel(), UUID.randomUUID()).recipe()
                            .orElseThrow(() -> new GameTestAssertException("the draft builds"));
                    BookTabGameTests.is(helper, EditorPayloads.save(new EditorPayloads.Save(31, built, true), owner),
                            EditorPayloads.Result.SAVED, "saved");
                    helper.assertValueEqual(
                            BookTabGameTests.core(helper).book().get(built.id()).map(Recipe::source).orElse(null),
                            Recipe.Source.RECORDED, "in the book as recorded");
                    helper.assertTrue(Recordings.kept(owner.getUUID()).isEmpty(), "the kept draft went");
                    again[0] = draft.build(helper.getLevel(), UUID.randomUUID()).recipe().orElseThrow();
                }).thenIdle(1).thenExecute(() -> {
                    BookTabGameTests.is(helper, EditorPayloads.save(new EditorPayloads.Save(31, again[0], true), owner),
                            EditorPayloads.Result.INVALID, "recorded without a kept recording");
                    helper.assertValueEqual(BookTabGameTests.core(helper).book().size(), 1, "not added");
                }).thenSucceed();
    }

    /** With a group label the draft is for the group; Stop ends the recording at once with what it saw. */
    private static void groupStop(GameTestHelper helper) {
        ServerPlayer owner = BookTabGameTests.setUp(helper)[0];
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    Recordings.dropKept(owner.getUUID());
                    iface(helper).setLabel(DeviceLabel.of("Smelters", null));
                    Recordings.start(owner, iface(helper).craft());
                }).thenIdle(5).thenExecute(() -> putIn(helper)).thenIdle(25).thenExecute(() -> smelt(helper))
                .thenIdle(25).thenExecute(() -> {
                    helper.assertTrue(Recordings.recording(owner.getUUID()), "not still yet");
                    helper.assertTrue(Recordings.stop(owner), "stopped");
                    helper.assertFalse(Recordings.recording(owner.getUUID()), "ended");
                    helper.assertValueEqual(kept(owner).worker(),
                            new WorkerType.Machine(new WorkerType.Target.Group("Smelters")), "the group");
                    helper.assertFalse(Recordings.stop(owner), "nothing to stop");
                }).thenSucceed();
    }

    /** Breaking the interface cancels its recording, as does logging out; neither keeps anything. */
    private static void cancel(GameTestHelper helper) {
        ServerPlayer owner = BookTabGameTests.setUp(helper)[0];
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    Recordings.dropKept(owner.getUUID());
                    Recordings.start(owner, iface(helper).craft());
                }).thenIdle(5).thenExecute(() -> putIn(helper)).thenIdle(25).thenExecute(() -> {
                    smelt(helper);
                    helper.setBlock(IFACE, Blocks.AIR);
                    helper.assertFalse(Recordings.recording(owner.getUUID()), "cancelled with the interface");
                    helper.assertTrue(Recordings.kept(owner.getUUID()).isEmpty(), "nothing kept");
                    helper.setBlock(IFACE, dev.silencebound.maxtech.storage.iface.InterfaceContent.INTERFACE.get());
                }).thenWaitUntil(() -> helper.assertTrue(iface(helper).craft().activeCount() == 1, "sees the furnace"))
                .thenExecute(() -> {
                    helper.assertValueEqual(Recordings.start(owner, iface(helper).craft()), Recordings.Start.STARTED,
                            "started again");
                    Recordings.loggedOut(owner.getUUID());
                    helper.assertFalse(Recordings.recording(owner.getUUID()), "cancelled on logout");
                    helper.assertTrue(Recordings.kept(owner.getUUID()).isEmpty(), "still nothing kept");
                }).thenSucceed();
    }

    /**
     * The recorder used on the interface starts a recording and used again stops it; the interface's Record button does
     * the same; a player who may only view is refused.
     */
    private static void recorder(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        ServerPlayer owner = players[0];
        ServerPlayer viewer = players[1];
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    use(helper, owner);
                    helper.assertTrue(Recordings.recordingOn(owner.getUUID(), iface(helper).craft()), "started");
                    use(helper, owner);
                    helper.assertFalse(Recordings.recording(owner.getUUID()), "stopped");
                    use(helper, viewer);
                    helper.assertFalse(Recordings.recording(viewer.getUUID()), "a viewer is refused");
                    InterfaceMenu menu = InterfaceMenu.forDevice(41, owner.getInventory(), iface(helper));
                    helper.assertTrue(menu.clickMenuButton(owner, InterfaceMenu.RECORD), "the button");
                    helper.assertTrue(Recordings.recordingOn(owner.getUUID(), iface(helper).craft()),
                            "started by the button");
                    menu.clickMenuButton(owner, InterfaceMenu.RECORD);
                    helper.assertFalse(Recordings.recording(owner.getUUID()), "stopped by the button");
                }).thenSucceed();
    }

    /**
     * A recording times out even while its interface is stopped (here by its redstone mode), when the scheduler skips
     * its task; inputs without outputs make no recipe, so nothing is kept.
     */
    private static void timeout(GameTestHelper helper) {
        ServerPlayer owner = BookTabGameTests.setUp(helper)[0];
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    Recordings.dropKept(owner.getUUID());
                    Recordings.start(owner, iface(helper).craft());
                }).thenIdle(5).thenExecute(() -> {
                    putIn(helper);
                    iface(helper).deviceLink().setRedstoneOff(true);
                    helper.assertTrue(iface(helper).deviceLink().stopped(), "the interface is stopped");
                    Recordings.timeOutInForTests(owner, 20);
                }).thenIdle(10)
                .thenExecute(() -> helper.assertTrue(Recordings.recording(owner.getUUID()), "not before its time"))
                .thenWaitUntil(() -> helper.assertFalse(Recordings.recording(owner.getUUID()), "timed out"))
                .thenExecute(() -> {
                    helper.assertTrue(iface(helper).deviceLink().stopped(), "while still stopped");
                    helper.assertTrue(Recordings.kept(owner.getUUID()).isEmpty(), "no outputs, nothing kept");
                    iface(helper).deviceLink().setRedstoneOff(false);
                }).thenSucceed();
    }

    /** Unloading the interface's chunk (its block entity removed as an unload does) cancels the recording. */
    private static void unload(GameTestHelper helper) {
        ServerPlayer owner = BookTabGameTests.setUp(helper)[0];
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    Recordings.dropKept(owner.getUUID());
                    Recordings.start(owner, iface(helper).craft());
                }).thenIdle(5).thenExecute(() -> putIn(helper)).thenIdle(25).thenExecute(() -> {
                    smelt(helper);
                    BlockPos at = helper.absolutePos(IFACE);
                    InterfaceBlockEntity entity = iface(helper);
                    entity.onChunkUnloaded();
                    helper.getLevel().getChunkAt(at).removeBlockEntity(at);
                    helper.assertFalse(Recordings.recording(owner.getUUID()), "cancelled with the chunk");
                    helper.assertTrue(Recordings.kept(owner.getUUID()).isEmpty(), "nothing kept");
                    helper.setBlock(IFACE, Blocks.AIR);
                }).thenSucceed();
    }

    /**
     * A kept recording saved with other amounts and priority goes into the book as recorded; recorded again and saved
     * with another output it is the player's own recipe and goes into the book as manual. Either way the kept recording
     * is used up.
     */
    private static void edited(GameTestHelper helper) {
        ServerPlayer owner = BookTabGameTests.setUp(helper)[0];
        Recipe[] saved = new Recipe[1];
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenExecute(() -> {
                    Recordings.dropKept(owner.getUUID());
                    Recordings.start(owner, iface(helper).craft());
                }).thenIdle(5).thenExecute(() -> putIn(helper)).thenIdle(25).thenExecute(() -> smelt(helper))
                .thenWaitUntil(() -> helper.assertFalse(Recordings.recording(owner.getUUID()), "still recording"))
                .thenExecute(() -> {
                    Recipe recipe = kept(owner);
                    Recipe amounts = with(recipe, List.of(new PatternOutput(INGOT, 3, 1f)), 9);
                    helper.assertTrue(EditorPayloads.sameRecording(recipe, amounts), "amounts and priority edited");
                    BookTabGameTests.open(helper, owner, new ArrayList<>(), 33);
                    BookTabGameTests.is(helper, EditorPayloads.save(new EditorPayloads.Save(33, amounts, true), owner),
                            EditorPayloads.Result.SAVED, "saved");
                    Recipe stored = BookTabGameTests.core(helper).book().get(amounts.id())
                            .orElseThrow(() -> new GameTestAssertException("not in the book"));
                    helper.assertValueEqual(stored.source(), Recipe.Source.RECORDED, "in the book as recorded");
                    helper.assertValueEqual(stored.outputs().getFirst().amount(), 3L, "with the edited amount");
                    helper.assertTrue(Recordings.kept(owner.getUUID()).isEmpty(), "the kept draft went");
                    saved[0] = stored;
                    furnace(helper).setItem(2, ItemStack.EMPTY);
                    Recordings.start(owner, iface(helper).craft());
                }).thenIdle(5).thenExecute(() -> putIn(helper)).thenIdle(25).thenExecute(() -> smelt(helper))
                .thenWaitUntil(() -> helper.assertFalse(Recordings.recording(owner.getUUID()), "still recording"))
                .thenExecute(() -> {
                    Recipe recipe = kept(owner);
                    Recipe other = with(recipe,
                            List.of(new PatternOutput(StorageKeys.of(ItemKey.of(Items.GOLD_INGOT)), 1, 1f)), 0);
                    helper.assertFalse(EditorPayloads.sameRecording(recipe, other), "another output");
                    BookTabGameTests.is(helper, EditorPayloads.save(new EditorPayloads.Save(33, other, true), owner),
                            EditorPayloads.Result.SAVED, "saved");
                    helper.assertValueEqual(
                            BookTabGameTests.core(helper).book().get(other.id()).map(Recipe::source).orElse(null),
                            Recipe.Source.MANUAL, "in the book as manual");
                    helper.assertTrue(Recordings.kept(owner.getUUID()).isEmpty(), "the kept draft went");
                    helper.assertValueEqual(BookTabGameTests.core(helper).book().get(saved[0].id()),
                            Optional.of(saved[0]), "the recorded one unchanged");
                }).thenSucceed();
    }

    private static Recipe with(Recipe recipe, List<PatternOutput> outputs, int priority) {
        return new Recipe(UUID.randomUUID(), recipe.mode(), recipe.inputs(), recipe.picked(), outputs,
                recipe.recipeType(), recipe.recipe(), recipe.worker(), priority, recipe.enabled(), recipe.source(),
                recipe.substitutes(), recipe.overrides());
    }

    private static void use(GameTestHelper helper, ServerPlayer player) {
        ItemStack recorder = new ItemStack(RecordContent.RECORDER.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, recorder);
        BlockPos at = helper.absolutePos(IFACE);
        UseOnContext context = new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
        helper.assertTrue(recorder.getItem().onItemUseFirst(recorder, context).consumesAction(), "the recorder acts");
    }
}
