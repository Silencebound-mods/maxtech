package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.lib.shim.saving.ProblemReporter;
import dev.silencebound.maxtech.lib.shim.saving.TagValueInput;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.crafting.book.EditorPayloads;
import dev.silencebound.maxtech.storage.crafting.book.RecipeDraft;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.part.CablePart;
import dev.silencebound.maxtech.storage.part.CableParts;
import dev.silencebound.maxtech.storage.part.PartTypes;
import dev.silencebound.maxtech.storage.terminal.TerminalAction;
import dev.silencebound.maxtech.storage.terminal.TerminalMenu;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingPanel;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingState;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingTerminal;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingTerminalBlock;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingTerminalBlockEntity;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingTerminalContent;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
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
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * The encoding terminal: Save from its ghost slots writes the same book recipe as the Recipe Book editor's draft; no
 * click on a ghost slot moves or copies a real item, and breaking the block or the cable with the part drops no ghost;
 * its menu takes and stores items as any terminal's; and its block, part, recipes and texts are there. Network layout
 * as in the crafting terminal tests (controller and two test drives along x, the terminal south of the second), the
 * Save test on the Recipe Book's layout ({@link BookTabGameTests}) with the encoding terminal on top of its terminal.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class EncodingTerminalGameTests {
    private static final String[] NAMES = {"encoding_save_matches_editor", "encoding_ghost_clicks_move_nothing",
            "encoding_grid_take_and_store", "encoding_content"};
    private static final StoredKey<ItemKey> PLANKS = StorageKeys.of(ItemKey.of(Items.OAK_PLANKS));
    private static final StoredKey<ItemKey> STICK = StorageKeys.of(ItemKey.of(Items.STICK));
    private static final WorkerType GROUP = new WorkerType.Machine(new WorkerType.Target.Group("Infusers"));
    private static final int TERMINAL_X = 3;
    /** The Recipe Book layout's terminal; the encoding terminal sits on it. */
    private static final BlockPos BOOK_TERMINAL = NetworkGameTests.at(2).above();

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        register(NAMES[0], EncodingTerminalGameTests::saveMatchesEditor);
        register(NAMES[1], EncodingTerminalGameTests::ghostClicksMoveNothing);
        register(NAMES[2], EncodingTerminalGameTests::gridTakeAndStore);
        register(NAMES[3], EncodingTerminalGameTests::content);
    }

    private EncodingTerminalGameTests() {
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        StorageTests.function(name, StorageTestEnvironment.clearing(test));
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event
                .registerEnvironment(MaxtechStorage.id("encoding_terminal"), StorageTestEnvironment.plain());
        for (String name : NAMES) {
            StorageTests.test(event, environment, name, MaxtechStorage.id("empty_16x12x16"), 400);
        }
    }

    private static BlockPos terminalPos() {
        return NetworkGameTests.at(TERMINAL_X).south();
    }

    private static BlockState facing(Direction direction) {
        return EncodingTerminalContent.TERMINAL.get().defaultBlockState().setValue(EncodingTerminalBlock.FACING,
                direction);
    }

    /** A powered controller, two test drives and an encoding terminal facing away from the second one. */
    private static EncodingTerminalBlockEntity network(GameTestHelper helper) {
        BlockPos controller = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, controller, 100_000);
        NetworkGameTests.device(helper, NetworkGameTests.at(2));
        NetworkGameTests.device(helper, NetworkGameTests.at(TERMINAL_X));
        helper.setBlock(terminalPos(), facing(Direction.SOUTH));
        return GameTestHelpers.getBlockEntity(helper, terminalPos(), EncodingTerminalBlockEntity.class);
    }

    private static NetworkState net(EncodingTerminal terminal) {
        NetworkState network = terminal.network();
        if (network == null) {
            throw new GameTestAssertException("the encoding terminal has no network");
        }
        return network;
    }

    private static ServerPlayer player(GameTestHelper helper, String name, BlockPos near) {
        ServerPlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        player.getAbilities().instabuild = false;
        player.setPos(helper.absoluteVec(near.above().getCenter()));
        return player;
    }

    /** The server's menu over {@code terminal}, open for {@code player}, sending its payloads into {@code sent}. */
    private static TerminalMenu open(EncodingTerminal terminal, ServerPlayer player, int containerId,
            List<CustomPacketPayload> sent) {
        TerminalMenu menu = TerminalMenu.server(containerId, player.getInventory(), terminal, update -> {
        }, sent::add);
        player.containerMenu = menu;
        return menu;
    }

    private static EncodingPanel panel(TerminalMenu menu) {
        EncodingPanel panel = menu.encodingPanel();
        if (panel == null) {
            throw new GameTestAssertException("the menu has no encoding panel");
        }
        return panel;
    }

    /** The menu index of ghost input cell {@code cell} (0 to 8) or output {@code 9 + n}. */
    private static int ghost(TerminalMenu menu, int cell) {
        return panel(menu).slots().get(cell).index;
    }

    /** Clicks {@code slot} with {@code carried} on the cursor, as the player's click packet would. */
    private static void click(TerminalMenu menu, ServerPlayer player, ItemStack carried, int slot, int button,
            ClickType type) {
        menu.setCarried(carried);
        menu.clicked(slot, button, type, player);
    }

    private static void encoding(TerminalMenu menu, ServerPlayer player, int op, int argument) {
        menu.clickMenuButton(player,
                new TerminalAction(TerminalAction.Kind.ENCODING, EncodingPanel.action(op, argument)).buttonId());
    }

    /** {@code recipe} with {@code id}, to compare two saves of the same recipe. */
    private static Recipe withId(Recipe recipe, UUID id) {
        return new Recipe(id, recipe.mode(), recipe.inputs(), recipe.picked(), recipe.outputs(), recipe.recipeType(),
                recipe.recipe(), recipe.worker(), recipe.priority(), recipe.enabled(), recipe.source(),
                recipe.substitutes(), recipe.overrides());
    }

    private static Recipe built(GameTestHelper helper, RecipeDraft draft) {
        RecipeDraft.Built built = draft.build(helper.getLevel(), UUID.randomUUID());
        return built.recipe()
                .orElseThrow(() -> new GameTestAssertException("not built: " + built.problem().orElse(null)));
    }

    /**
     * Planks over planks in crafting mode, then two planks to three sticks for a group in processing mode: each Save
     * from the encoding terminal puts into the book exactly the recipe the editor's draft of the same contents builds.
     */
    private static void saveMatchesEditor(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        helper.setBlock(BOOK_TERMINAL, facing(Direction.NORTH));
        List<CustomPacketPayload> sent = new ArrayList<>();
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenWaitUntil(() -> net(
                        GameTestHelpers.getBlockEntity(helper, BOOK_TERMINAL, EncodingTerminalBlockEntity.class)))
                .thenExecute(() -> {
                    EncodingTerminalBlockEntity terminal = GameTestHelpers.getBlockEntity(helper, BOOK_TERMINAL,
                            EncodingTerminalBlockEntity.class);
                    helper.assertTrue(net(terminal) == BookTabGameTests.network(helper), "one network");
                    ServerPlayer owner = players[0];
                    TerminalMenu menu = open(terminal, owner, 31, sent);
                    click(menu, owner, new ItemStack(Items.OAK_PLANKS, 8), ghost(menu, 0), 0, ClickType.PICKUP);
                    click(menu, owner, new ItemStack(Items.OAK_PLANKS, 8), ghost(menu, 3), 0, ClickType.PICKUP);
                    helper.assertValueEqual(terminal.encoding().getItem(EncodingState.INPUTS).getItem(), Items.STICK,
                            "the panel finds sticks");
                    Recipe encoded = built(helper, panel(menu).state().draft(Optional.empty()));
                    BookTabGameTests.is(helper, EditorPayloads.save(new EditorPayloads.Save(31, encoded, true), owner),
                            EditorPayloads.Result.SAVED, "crafting saved");
                    Recipe held = BookTabGameTests.core(helper).book().get(encoded.id()).orElseThrow();
                    Recipe editor = built(helper, RecipeDraft.empty().withInput(0, RecipeDraft.Slot.of(PLANKS, 1))
                            .withInput(3, RecipeDraft.Slot.of(PLANKS, 1)));
                    helper.assertValueEqual(held, withId(editor, held.id()), "the editor's crafting recipe");
                }).thenIdle(1).thenExecute(() -> {
                    EncodingTerminalBlockEntity terminal = GameTestHelpers.getBlockEntity(helper, BOOK_TERMINAL,
                            EncodingTerminalBlockEntity.class);
                    ServerPlayer owner = players[0];
                    TerminalMenu menu = (TerminalMenu) owner.containerMenu;
                    encoding(menu, owner, EncodingPanel.CLEAR, 0);
                    encoding(menu, owner, EncodingPanel.SET_MODE, EncodingState.MODES.indexOf(Recipe.Mode.PROCESSING));
                    helper.assertValueEqual(terminal.encoding().mode(), Recipe.Mode.PROCESSING, "processing mode");
                    click(menu, owner, new ItemStack(Items.OAK_PLANKS, 2), ghost(menu, 0), 0, ClickType.PICKUP);
                    click(menu, owner, new ItemStack(Items.STICK, 3), ghost(menu, EncodingState.INPUTS), 0,
                            ClickType.PICKUP);
                    Recipe encoded = built(helper, panel(menu).state().draft(Optional.of(GROUP)));
                    BookTabGameTests.is(helper, EditorPayloads.save(new EditorPayloads.Save(31, encoded, true), owner),
                            EditorPayloads.Result.SAVED, "processing saved");
                    Recipe held = BookTabGameTests.core(helper).book().get(encoded.id()).orElseThrow();
                    Recipe editor = built(helper,
                            RecipeDraft.empty().withMode(Recipe.Mode.PROCESSING)
                                    .withInput(0, RecipeDraft.Slot.of(PLANKS, 2))
                                    .withOutput(0, new PatternOutput(STICK, 3, 1f)).withWorker(Optional.of(GROUP)));
                    helper.assertValueEqual(held, withId(editor, held.id()), "the editor's processing recipe");
                }).thenSucceed();
    }

    private static int count(ServerPlayer player, Item item) {
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /**
     * Every kind of click on a ghost slot (left, right, shift, hotbar swap, throw, creative clone, double click) leaves
     * the cursor and the inventory as they were and drops nothing; a left click sets a ghost of the whole cursor stack,
     * a right click one of a single item. The ghosts survive a save, and breaking the block or the cable with the part
     * drops the terminal alone.
     */
    private static void ghostClicksMoveNothing(GameTestHelper helper) {
        EncodingTerminalBlockEntity terminal = network(helper);
        ServerPlayer player = player(helper, "ghosts", NetworkGameTests.at(TERMINAL_X));
        NetworkGameTests.cables(helper, 6, 6, CableContent.STORAGE_CABLE_TIER_1.type().get());
        helper.startSequence().thenWaitUntil(() -> net(terminal)).thenExecute(() -> {
            player.getInventory().setItem(0, new ItemStack(Items.STICK, 5));
            TerminalMenu menu = open(terminal, player, 1, new ArrayList<>());
            encoding(menu, player, EncodingPanel.SET_MODE, EncodingState.MODES.indexOf(Recipe.Mode.PROCESSING));
            int input = ghost(menu, 0);
            click(menu, player, new ItemStack(Items.OAK_PLANKS, 10), input, 0, ClickType.PICKUP);
            helper.assertValueEqual(menu.getCarried().getCount(), 10, "the cursor keeps its ten planks");
            helper.assertTrue(menu.getCarried().is(Items.OAK_PLANKS), "the cursor keeps planks");
            helper.assertValueEqual(terminal.encoding().getItem(0).getCount(), 10, "a ghost of ten");
            click(menu, player, new ItemStack(Items.OAK_PLANKS, 10), ghost(menu, 1), 1, ClickType.PICKUP);
            helper.assertValueEqual(terminal.encoding().getItem(1).getCount(), 1, "a ghost of one");
            click(menu, player, ItemStack.EMPTY, ghost(menu, 2), 0, ClickType.SWAP);
            helper.assertValueEqual(terminal.encoding().getItem(2).getItem(), Items.STICK, "a ghost of the hotbar");
            helper.assertValueEqual(count(player, Items.STICK), 5, "the hotbar keeps its sticks");
            for (ClickType type : ClickType.values()) {
                for (int button = 0; button < 2; button++) {
                    click(menu, player, ItemStack.EMPTY, ghost(menu, 0), button, type);
                    helper.assertTrue(menu.getCarried().isEmpty(), type + " put nothing on the cursor");
                }
            }
            player.getAbilities().instabuild = true;
            click(menu, player, ItemStack.EMPTY, ghost(menu, 1), 2, ClickType.CLONE);
            helper.assertTrue(menu.getCarried().isEmpty(), "a creative clone copies no ghost");
            player.getAbilities().instabuild = false;
            click(menu, player, new ItemStack(Items.OAK_PLANKS, 3), ghost(menu, 1), 0, ClickType.PICKUP_ALL);
            helper.assertValueEqual(menu.getCarried().getCount(), 3, "a double click collects no ghost");
            helper.assertValueEqual(count(player, Items.STICK), 5, "five sticks in the inventory");
            helper.assertValueEqual(count(player, Items.OAK_PLANKS), 0, "no planks in the inventory");
            helper.assertTrue(menu.slots.get(ghost(menu, 1)).remove(1).isEmpty(), "a ghost slot gives nothing");
            helper.assertItemEntityNotPresent(Items.OAK_PLANKS, terminalPos(), 3);
            helper.assertItemEntityNotPresent(Items.STICK, terminalPos(), 3);

            CompoundTag saved = terminal.saveWithoutMetadata(helper.getLevel().registryAccess());
            EncodingTerminalBlockEntity copy = new EncodingTerminalBlockEntity(terminal.getBlockPos(),
                    terminal.getBlockState());
            copy.loadWithComponents(saved, helper.getLevel().registryAccess());
            helper.assertValueEqual(copy.encoding().mode(), Recipe.Mode.PROCESSING, "the mode after a reload");
            helper.assertValueEqual(copy.encoding().getItem(1).getCount(), 1, "the ghosts after a reload");
            menu.removed(player);
            helper.getLevel().destroyBlock(helper.absolutePos(terminalPos()), true);
            helper.assertItemEntityCountIs(EncodingTerminalContent.TERMINAL.item().get(), terminalPos(), 1.5, 1);
            helper.assertItemEntityNotPresent(Items.OAK_PLANKS, terminalPos(), 3);
            helper.assertItemEntityNotPresent(Items.STICK, terminalPos(), 3);
            helper.killAllEntitiesOfClass(ItemEntity.class);

            CableParts parts = PartGameTests.parts(helper, 6);
            helper.assertTrue(parts.place(Direction.UP, EncodingTerminalContent.TERMINAL_PART, null,
                    new ItemStack(EncodingTerminalContent.TERMINAL_PART_ITEM.get())), "part placed");
            CablePart part = PartGameTests.part(helper, parts, Direction.UP);
            if (!(part instanceof EncodingTerminal partTerminal)) {
                throw new GameTestAssertException("not an encoding terminal part");
            }
            partTerminal.encoding().setGhost(4, new ItemStack(Items.OAK_PLANKS, 5), 5, helper.getLevel());
            TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING,
                    helper.getLevel().registryAccess());
            partTerminal.encoding().save(output);
            EncodingState loaded = EncodingState.detached();
            loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(),
                    output.buildResult()));
            helper.assertTrue(loaded.getItem(4).is(Items.OAK_PLANKS), "the part's ghost after a reload");
            helper.getLevel().destroyBlock(helper.absolutePos(NetworkGameTests.at(6)), true);
            helper.assertItemEntityCountIs(EncodingTerminalContent.TERMINAL_PART_ITEM.get(), NetworkGameTests.at(6),
                    1.5, 1);
            helper.assertItemEntityNotPresent(Items.OAK_PLANKS, NetworkGameTests.at(6), 3);
        }).thenSucceed();
    }

    /** The entry id of {@code key} in {@code terminal}'s contents; fails when it is not stored. */
    private static int idOf(EncodingTerminal terminal, StoredKey<?> key) {
        for (Int2LongMap.Entry entry : terminal.contents().int2LongEntrySet()) {
            if (key.equals(terminal.key(entry.getIntKey()))) {
                return entry.getIntKey();
            }
        }
        throw new GameTestAssertException(key + " is not stored");
    }

    /** The encoding terminal's grid takes a stack onto the cursor and stores it again, as the terminal's does. */
    private static void gridTakeAndStore(GameTestHelper helper) {
        EncodingTerminalBlockEntity terminal = network(helper);
        ServerPlayer player = player(helper, "grid", NetworkGameTests.at(TERMINAL_X));
        helper.startSequence().thenWaitUntil(() -> net(terminal)).thenExecute(() -> {
            NetworkState network = net(terminal);
            NetworkGameTests.insert(network, PLANKS, 100);
            TerminalMenu menu = open(terminal, player, 1, new ArrayList<>());
            int id = idOf(terminal, PLANKS);
            helper.assertTrue(
                    menu.clickMenuButton(player, new TerminalAction(TerminalAction.Kind.TAKE_STACK, id).buttonId()),
                    "taken");
            helper.assertValueEqual(menu.getCarried().getCount(), 64, "a stack on the cursor");
            helper.assertValueEqual(network.contents().amount(PLANKS), 36L, "36 left in the network");
            helper.assertTrue(
                    menu.clickMenuButton(player, new TerminalAction(TerminalAction.Kind.DEPOSIT_ALL, -1).buttonId()),
                    "stored");
            helper.assertTrue(menu.getCarried().isEmpty(), "the cursor is empty");
            helper.assertValueEqual(network.contents().amount(PLANKS), 100L, "all back in the network");
        }).thenSucceed();
    }

    /** The block with its item and block entity, the part, the recipes and every text of the terminal are there. */
    private static void content(GameTestHelper helper) {
        helper.assertTrue(
                EncodingTerminalContent.TERMINAL.item().get().getBlock() == EncodingTerminalContent.TERMINAL.get(),
                "the block item places the block");
        helper.setBlock(BlockPos.ZERO.above(), facing(Direction.EAST));
        GameTestHelpers.getBlockEntity(helper, BlockPos.ZERO.above(), EncodingTerminalBlockEntity.class);
        helper.assertTrue(
                PartTypes.byId(MaxtechStorage.id("encoding_terminal")) == EncodingTerminalContent.TERMINAL_PART,
                "the part type is registered");
        helper.assertTrue(
                EncodingTerminalContent.TERMINAL_PART.item() == EncodingTerminalContent.TERMINAL_PART_ITEM.get(),
                "the part drops its item");
        for (String recipe : List.of("encoding_terminal", "encoding_terminal_part", "encoding_terminal_from_part")) {
            helper.assertTrue(helper.getLevel().getRecipeManager().byKey(MaxtechStorage.id(recipe)).isPresent(),
                    "recipe " + recipe);
        }
        List<String> keys = new ArrayList<>(List.of(EncodingTerminalContent.TERMINAL.get().getDescriptionId(),
                EncodingTerminalContent.TERMINAL_PART_ITEM.get().getDescriptionId(), EncodingTerminalContent.TITLE_KEY,
                EncodingTerminalContent.CLEAR_KEY, EncodingTerminalContent.SAVE_HINT_KEY,
                EncodingTerminalContent.GHOST_HINT_KEY, EncodingTerminalContent.MODE_STONECUTTING_KEY));
        for (String key : keys) {
            helper.assertTrue(Language.getInstance().has(key), "lang for " + key);
        }
        helper.succeed();
    }
}
