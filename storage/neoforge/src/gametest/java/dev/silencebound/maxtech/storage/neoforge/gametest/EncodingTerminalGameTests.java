package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.conduit.ConduitBlockEntity;
import dev.silencebound.maxtech.storage.crafting.terminal.PatternTransfer;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingPayloads;
import dev.silencebound.maxtech.storage.terminal.encoding.EncodingRecipe;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.lib.shim.gametest.TestEnvironmentDefinition;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.cable.CableContent;
import dev.silencebound.maxtech.storage.crafting.book.EditorPayloads;
import dev.silencebound.maxtech.storage.crafting.book.RecipeDraft;
import dev.silencebound.maxtech.storage.crafting.book.WorkerNames;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.part.CablePart;
import dev.silencebound.maxtech.storage.part.CableParts;
import dev.silencebound.maxtech.storage.part.PartTypes;
import dev.silencebound.maxtech.storage.crafting.detect.DetectPayloads;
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
            "encoding_grid_take_and_store", "encoding_content", "encoding_pickup_all_skips_ghosts",
            "encoding_drag_skips_ghosts", "encoding_part_saves_with_cable", "encoding_save_refused_for_viewer",
            "encoding_processing_to_crafting", "encoding_drops_keep_recipe", "encoding_viewer_fill_moves_nothing",
            "encoding_more_and_fluids", "encoding_fill_cuts_to_nine_and_three", "encoding_book_new_clears_grid",
            "encoding_book_page_needs_encoding_menu", "encoding_worker_tag_name"};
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
        register(NAMES[4], EncodingTerminalGameTests::pickupAllSkipsGhosts);
        register(NAMES[5], EncodingTerminalGameTests::dragSkipsGhosts);
        register(NAMES[6], EncodingTerminalGameTests::partSavesWithCable);
        register(NAMES[7], EncodingTerminalGameTests::saveRefusedForViewer);
        register(NAMES[8], EncodingTerminalGameTests::processingToCrafting);
        register(NAMES[9], EncodingTerminalGameTests::dropsKeepRecipe);
        register(NAMES[10], EncodingTerminalGameTests::viewerFillMovesNothing);
        register(NAMES[11], EncodingTerminalGameTests::moreAndFluids);
        register(NAMES[12], EncodingTerminalGameTests::fillCutsToNineAndThree);
        register(NAMES[13], EncodingTerminalGameTests::bookNewClearsGrid);
        register(NAMES[14], EncodingTerminalGameTests::bookPageNeedsEncodingMenu);
        register(NAMES[15], EncodingTerminalGameTests::workerTagName);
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
            helper.assertValueEqual(terminal.encoding().amount(0), 10L, "a ghost of ten");
            click(menu, player, new ItemStack(Items.OAK_PLANKS, 10), ghost(menu, 1), 1, ClickType.PICKUP);
            helper.assertValueEqual(terminal.encoding().amount(1), 1L, "a ghost of one");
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
            helper.assertValueEqual(copy.encoding().recipe(), terminal.encoding().recipe(),
                    "the ghosts after a reload");
            menu.removed(player);
            helper.getLevel().destroyBlock(helper.absolutePos(terminalPos()), true);
            helper.assertItemEntityCountIs(EncodingTerminalContent.TERMINAL.item().get(), terminalPos(), 1.5, 1);
            helper.assertItemEntityNotPresent(Items.OAK_PLANKS, terminalPos(), 3);
            helper.assertItemEntityNotPresent(Items.STICK, terminalPos(), 3);
            helper.killAllEntitiesOfClass(ItemEntity.class);

            CableParts parts = PartGameTests.parts(helper, 6);
            helper.assertTrue(parts.place(Direction.UP, EncodingTerminalContent.TERMINAL_PART, null,
                    new ItemStack(EncodingTerminalContent.TERMINAL_PART_ITEM.get())), "part placed");
            EncodingTerminal partTerminal = encodingPart(helper, parts);
            partTerminal.encoding().setGhost(4, new ItemStack(Items.OAK_PLANKS, 5), 5, helper.getLevel());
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

    /** A JEI smelting recipe's worker shows as the furnace's name, not the recipe type id. */
    private static void workerTagName(GameTestHelper helper) {
        WorkerType smelting = new WorkerType.Machine(
                new WorkerType.Target.RecipeType(ResourceLocation.withDefaultNamespace("smelting")));
        String name = WorkerNames.of(smelting).getString();
        helper.assertTrue(name.equals(Language.getInstance().getOrDefault("block.minecraft.furnace")),
                "smelting is named for the furnace, was " + name);
        helper.assertTrue(!name.contains("minecraft:"), "no raw id: " + name);
        helper.succeed();
    }

    /** The encoding terminal part on {@code parts}' top face; fails while there is none. */
    private static EncodingTerminal encodingPart(GameTestHelper helper, CableParts parts) {
        CablePart part = PartGameTests.part(helper, parts, Direction.UP);
        if (!(part instanceof EncodingTerminal terminal)) {
            throw new GameTestAssertException("not an encoding terminal part");
        }
        return terminal;
    }

    /** The menu index of the player's inventory slot {@code index} (hotbar 0 to 8, then the three rows). */
    private static int inventorySlot(int index) {
        return index < 9 ? 27 + index : index - 9;
    }

    /**
     * A double click with planks on the cursor over an empty inventory slot collects the planks of the inventory but
     * never the ghost that shows planks: the cursor gets exactly the real ones and the ghost stays.
     */
    private static void pickupAllSkipsGhosts(GameTestHelper helper) {
        EncodingTerminalBlockEntity terminal = network(helper);
        ServerPlayer player = player(helper, "pick_all", NetworkGameTests.at(TERMINAL_X));
        helper.startSequence().thenWaitUntil(() -> net(terminal)).thenExecute(() -> {
            player.getInventory().setItem(5, new ItemStack(Items.OAK_PLANKS, 5));
            TerminalMenu menu = open(terminal, player, 1, new ArrayList<>());
            encoding(menu, player, EncodingPanel.SET_MODE, EncodingState.MODES.indexOf(Recipe.Mode.PROCESSING));
            click(menu, player, new ItemStack(Items.OAK_PLANKS, 7), ghost(menu, 0), 0, ClickType.PICKUP);
            helper.assertTrue(menu.slots.get(ghost(menu, 0)).getItem().is(Items.OAK_PLANKS), "the ghost shows planks");
            click(menu, player, new ItemStack(Items.OAK_PLANKS, 3), inventorySlot(9), 0, ClickType.PICKUP_ALL);
            helper.assertValueEqual(menu.getCarried().getCount(), 8, "three carried and the five of the inventory");
            helper.assertValueEqual(count(player, Items.OAK_PLANKS), 0, "none left in the inventory");
            helper.assertValueEqual(terminal.encoding().amount(0), 7L, "the ghost stays");
            helper.assertItemEntityNotPresent(Items.OAK_PLANKS, terminalPos(), 3);
            Slot ghost = menu.slots.get(ghost(menu, 0));
            helper.assertFalse(ghost.mayPickup(player), "a ghost is never picked up");
            helper.assertFalse(ghost.mayPlace(new ItemStack(Items.OAK_PLANKS)), "nothing is placed into a ghost");
            helper.assertTrue(ghost.remove(3).isEmpty(), "a ghost gives nothing when removed from");
        }).thenSucceed();
    }

    /**
     * The Recipe Book's New sends {@link EncodingPanel#NEW_RECIPE} and goes back to the encoding terminal: every cell
     * is empty afterwards and the mode stays, with no editor in between (the screen opens none).
     */
    private static void bookNewClearsGrid(GameTestHelper helper) {
        EncodingTerminalBlockEntity terminal = network(helper);
        ServerPlayer player = player(helper, "book_new", NetworkGameTests.at(TERMINAL_X));
        helper.startSequence().thenWaitUntil(() -> net(terminal)).thenExecute(() -> {
            TerminalMenu menu = open(terminal, player, 1, new ArrayList<>());
            encoding(menu, player, EncodingPanel.SET_MODE, EncodingState.MODES.indexOf(Recipe.Mode.PROCESSING));
            click(menu, player, new ItemStack(Items.OAK_PLANKS, 7), ghost(menu, 0), 0, ClickType.PICKUP);
            helper.assertFalse(terminal.encoding().isEmpty(), "a recipe in the grid");
            menu.clickMenuButton(player,
                    new TerminalAction(TerminalAction.Kind.ENCODING, EncodingPanel.NEW_RECIPE).buttonId());
            helper.assertTrue(terminal.encoding().isEmpty(), "the grid is empty");
            helper.assertValueEqual(panel(menu).mode(), Recipe.Mode.PROCESSING, "the mode stays");
        }).thenSucceed();
    }

    /** The Recipe Book's pages are taken only for an encoding terminal's menu, not for a plain terminal's. */
    private static void bookPageNeedsEncodingMenu(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        helper.setBlock(BOOK_TERMINAL, facing(Direction.NORTH));
        helper.startSequence().thenWaitUntil(
                () -> net(GameTestHelpers.getBlockEntity(helper, BOOK_TERMINAL, EncodingTerminalBlockEntity.class)))
                .thenExecute(() -> {
                    List<CustomPacketPayload> sent = new ArrayList<>();
                    BookTabGameTests.open(helper, players[0], sent, 41);
                    helper.assertFalse(DetectPayloads.open(players[0], 41), "a plain terminal's menu gets no page");
                    open(GameTestHelpers.getBlockEntity(helper, BOOK_TERMINAL, EncodingTerminalBlockEntity.class),
                            players[0], 42, sent);
                    helper.assertTrue(DetectPayloads.open(players[0], 42), "the encoding terminal's menu does");
                    helper.assertFalse(DetectPayloads.open(players[0], 41), "another container's id does not");
                }).thenSucceed();
    }

    /**
     * A left drag of ten planks over a ghost cell and two empty inventory slots puts five in each inventory slot and
     * none into the ghost cell: no item is lost or made, and the ghost stays as it was.
     */
    private static void dragSkipsGhosts(GameTestHelper helper) {
        EncodingTerminalBlockEntity terminal = network(helper);
        ServerPlayer player = player(helper, "drag", NetworkGameTests.at(TERMINAL_X));
        helper.startSequence().thenWaitUntil(() -> net(terminal)).thenExecute(() -> {
            TerminalMenu menu = open(terminal, player, 1, new ArrayList<>());
            menu.setCarried(new ItemStack(Items.OAK_PLANKS, 10));
            menu.clicked(-999, AbstractContainerMenu.getQuickcraftMask(0, 0), ClickType.QUICK_CRAFT, player);
            for (int slot : new int[]{inventorySlot(9), ghost(menu, 4), inventorySlot(10)}) {
                menu.clicked(slot, AbstractContainerMenu.getQuickcraftMask(1, 0), ClickType.QUICK_CRAFT, player);
            }
            menu.clicked(-999, AbstractContainerMenu.getQuickcraftMask(2, 0), ClickType.QUICK_CRAFT, player);
            helper.assertValueEqual(player.getInventory().getItem(9).getCount(), 5, "five in the first slot");
            helper.assertValueEqual(player.getInventory().getItem(10).getCount(), 5, "five in the second slot");
            helper.assertTrue(menu.getCarried().isEmpty(), "nothing left on the cursor");
            helper.assertTrue(terminal.encoding().recipe().isEmpty(), "the drag set no ghost");
        }).thenSucceed();
    }

    /** A part's recipe comes back from its cable's saved data into a fresh cable block entity. */
    private static void partSavesWithCable(GameTestHelper helper) {
        NetworkGameTests.cables(helper, 2, 2, CableContent.STORAGE_CABLE_TIER_1.type().get());
        helper.startSequence().thenExecute(() -> {
            CableParts parts = PartGameTests.parts(helper, 2);
            helper.assertTrue(parts.place(Direction.UP, EncodingTerminalContent.TERMINAL_PART, null,
                    new ItemStack(EncodingTerminalContent.TERMINAL_PART_ITEM.get())), "part placed");
            EncodingTerminal part = encodingPart(helper, parts);
            part.encoding().setMode(Recipe.Mode.PROCESSING, helper.getLevel());
            part.encoding().setGhost(4, new ItemStack(Items.OAK_PLANKS), 5, helper.getLevel());
            part.encoding().setSettings(Optional.of(GROUP), 7, false);
            ConduitBlockEntity cable = GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(2),
                    ConduitBlockEntity.class);
            CompoundTag saved = cable.saveCustomOnly(helper.getLevel().registryAccess());
            ConduitBlockEntity loaded = new ConduitBlockEntity(helper.absolutePos(NetworkGameTests.at(2)),
                    helper.getBlockState(NetworkGameTests.at(2)));
            loaded.loadCustomOnly(saved, helper.getLevel().registryAccess());
            if (!(loaded.conduit().state() instanceof CableParts loadedParts)) {
                throw new GameTestAssertException("no parts after loading");
            }
            EncodingRecipe recipe = encodingPart(helper, loadedParts).encoding().recipe();
            helper.assertValueEqual(recipe, part.encoding().recipe(), "the recipe after loading");
            helper.assertValueEqual(recipe.input(4).orElseThrow().amount(), 5L, "five planks after loading");
            helper.assertValueEqual(recipe.priority(), 7, "the priority after loading");
        }).thenSucceed();
    }

    /**
     * A player with view access only cannot save from the encoding terminal: Save answers VIEW_ONLY and the book stays
     * as it was.
     */
    private static void saveRefusedForViewer(GameTestHelper helper) {
        ServerPlayer[] players = BookTabGameTests.setUp(helper);
        helper.setBlock(BOOK_TERMINAL, facing(Direction.NORTH));
        helper.startSequence().thenWaitUntil(() -> BookTabGameTests.ready(helper, LibraryContent.MEMORY_4.get()))
                .thenWaitUntil(() -> net(
                        GameTestHelpers.getBlockEntity(helper, BOOK_TERMINAL, EncodingTerminalBlockEntity.class)))
                .thenExecute(() -> {
                    EncodingTerminalBlockEntity terminal = GameTestHelpers.getBlockEntity(helper, BOOK_TERMINAL,
                            EncodingTerminalBlockEntity.class);
                    ServerPlayer viewer = players[1];
                    TerminalMenu menu = open(terminal, viewer, 41, new ArrayList<>());
                    terminal.encoding().setGhost(0, new ItemStack(Items.OAK_PLANKS), 1, helper.getLevel());
                    terminal.encoding().setGhost(3, new ItemStack(Items.OAK_PLANKS), 1, helper.getLevel());
                    Recipe encoded = built(helper, panel(menu).state().draft(Optional.empty()));
                    int before = BookTabGameTests.core(helper).book().size();
                    BookTabGameTests.is(helper, EditorPayloads.save(new EditorPayloads.Save(41, encoded, true), viewer),
                            EditorPayloads.Result.VIEW_ONLY, "a viewer's save");
                    helper.assertValueEqual(BookTabGameTests.core(helper).book().size(), before, "the book's size");
                    helper.assertTrue(BookTabGameTests.core(helper).book().get(encoded.id()).isEmpty(),
                            "the recipe is not in the book");
                }).thenSucceed();
    }

    /**
     * Four planks over four planks in processing, switched to crafting: the cells take one each and the draft builds
     * the planks-to-sticks crafting recipe with inputs of one, as the editor's.
     */
    private static void processingToCrafting(GameTestHelper helper) {
        EncodingState state = EncodingState.detached();
        state.setMode(Recipe.Mode.PROCESSING, helper.getLevel());
        state.setGhost(0, new ItemStack(Items.OAK_PLANKS), 4, helper.getLevel());
        state.setGhost(3, new ItemStack(Items.OAK_PLANKS), 4, helper.getLevel());
        state.setSettings(Optional.of(GROUP), 0, true);
        state.setMode(Recipe.Mode.CRAFTING, helper.getLevel());
        helper.assertValueEqual(state.amount(0), 1L, "one plank in crafting");
        helper.assertTrue(state.recipe().worker().isEmpty(), "the machine worker went");
        helper.assertTrue(state.getItem(EncodingState.INPUTS).is(Items.STICK), "sticks found");
        Recipe recipe = built(helper, state.draft(Optional.empty()));
        Recipe editor = built(helper, RecipeDraft.empty().withInput(0, RecipeDraft.Slot.of(PLANKS, 1)).withInput(3,
                RecipeDraft.Slot.of(PLANKS, 1)));
        helper.assertValueEqual(recipe, withId(editor, recipe.id()), "the editor's crafting recipe");
        helper.succeed();
    }

    /** The first item entity of {@code item} around {@code pos}; fails when there is none. */
    private static ItemStack dropped(GameTestHelper helper, Item item, BlockPos pos) {
        for (ItemEntity entity : helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(helper.absolutePos(pos)).inflate(2))) {
            if (entity.getItem().is(item)) {
                return entity.getItem().copy();
            }
        }
        throw new GameTestAssertException("no dropped " + item);
    }

    /**
     * Breaking the block or the cable with the part drops the terminal with the recipe being written and its settings;
     * placing it again brings them back. A fresh terminal's item carries nothing.
     */
    private static void dropsKeepRecipe(GameTestHelper helper) {
        EncodingTerminalBlockEntity terminal = network(helper);
        NetworkGameTests.cables(helper, 6, 6, CableContent.STORAGE_CABLE_TIER_1.type().get());
        helper.startSequence().thenWaitUntil(() -> net(terminal)).thenExecute(() -> {
            EncodingState state = terminal.encoding();
            state.setMode(Recipe.Mode.PROCESSING, helper.getLevel());
            state.setGhost(0, new ItemStack(Items.OAK_PLANKS), 2, helper.getLevel());
            state.setKey(EncodingState.INPUTS, STICK, 3, helper.getLevel());
            state.setSettings(Optional.of(GROUP), 5, false);
            EncodingRecipe written = state.recipe();
            helper.getLevel().destroyBlock(helper.absolutePos(terminalPos()), true);
            ItemStack block = dropped(helper, EncodingTerminalContent.TERMINAL.item().get(), terminalPos());
            helper.assertTrue(written.equals(block.get(EncodingTerminalContent.RECIPE.get())),
                    "the block's item keeps the recipe");
            helper.killAllEntitiesOfClass(ItemEntity.class);
            helper.setBlock(terminalPos(), facing(Direction.SOUTH));
            EncodingTerminalBlockEntity placed = GameTestHelpers.getBlockEntity(helper, terminalPos(),
                    EncodingTerminalBlockEntity.class);
            placed.applyComponentsFromItemStack(block);
            helper.assertValueEqual(placed.encoding().recipe(), written, "the placed block's recipe");

            CableParts parts = PartGameTests.parts(helper, 6);
            helper.assertTrue(parts.place(Direction.UP, EncodingTerminalContent.TERMINAL_PART, null,
                    new ItemStack(EncodingTerminalContent.TERMINAL_PART_ITEM.get())), "part placed");
            EncodingTerminal fresh = encodingPart(helper, parts);
            helper.assertTrue(((CablePart) fresh).toItem().get(EncodingTerminalContent.RECIPE.get()) == null,
                    "a fresh part's item carries nothing");
            fresh.encoding().set(written);
            helper.getLevel().destroyBlock(helper.absolutePos(NetworkGameTests.at(6)), true);
            ItemStack part = dropped(helper, EncodingTerminalContent.TERMINAL_PART_ITEM.get(), NetworkGameTests.at(6));
            helper.assertTrue(written.equals(part.get(EncodingTerminalContent.RECIPE.get())),
                    "the part's item keeps the recipe");
            helper.killAllEntitiesOfClass(ItemEntity.class);
            NetworkGameTests.cables(helper, 6, 6, CableContent.STORAGE_CABLE_TIER_1.type().get());
            CableParts again = PartGameTests.parts(helper, 6);
            helper.assertTrue(again.place(Direction.UP, EncodingTerminalContent.TERMINAL_PART, null, part),
                    "part placed again");
            helper.assertValueEqual(encodingPart(helper, again).encoding().recipe(), written,
                    "the placed part's recipe");
        }).thenSucceed();
    }

    /** What the player holds, carries and the network stores of planks: a fill must leave all three alone. */
    private static long planksEverywhere(ServerPlayer player, TerminalMenu menu, NetworkState network) {
        return count(player, Items.OAK_PLANKS)
                + (menu.getCarried().is(Items.OAK_PLANKS) ? menu.getCarried().getCount() : 0)
                + network.contents().amount(PLANKS);
    }

    /**
     * A recipe viewer's crafting recipe and then a machine recipe fill the cells through the server's fill: the mode,
     * the cells and, for the machine recipe, the worker of its recipe type are set, while the cursor, the inventory and
     * the network keep every item. A second fill in the same tick is dropped.
     */
    private static void viewerFillMovesNothing(GameTestHelper helper) {
        EncodingTerminalBlockEntity terminal = network(helper);
        ServerPlayer player = player(helper, "viewer_fill", NetworkGameTests.at(TERMINAL_X));
        ResourceLocation smelting = ResourceLocation.withDefaultNamespace("smelting");
        EncodingPayloads.FillTransfer machine = new EncodingPayloads.FillTransfer(3, Optional.of(smelting),
                Optional.empty(),
                List.of(new PatternTransfer.Entry(StorageKeys.of(ItemKey.of(Items.RAW_IRON)), 2, Optional.empty(), 1f)),
                List.of(new PatternTransfer.Entry(StorageKeys.of(ItemKey.of(Items.IRON_INGOT)), 2, Optional.empty(),
                        1f)));
        long[] before = new long[1];
        helper.startSequence().thenWaitUntil(() -> net(terminal)).thenExecute(() -> {
            NetworkState network = net(terminal);
            NetworkGameTests.insert(network, PLANKS, 20);
            player.getInventory().setItem(0, new ItemStack(Items.OAK_PLANKS, 6));
            TerminalMenu menu = open(terminal, player, 3, new ArrayList<>());
            menu.setCarried(new ItemStack(Items.OAK_PLANKS, 2));
            before[0] = planksEverywhere(player, menu, network);
            List<List<ItemStack>> cells = new ArrayList<>();
            for (int cell = 0; cell < 9; cell++) {
                cells.add(cell == 0 || cell == 3 ? List.of(new ItemStack(Items.OAK_PLANKS)) : List.of());
            }
            helper.assertTrue(
                    EncodingPayloads.fillCrafting(new EncodingPayloads.FillCrafting(3, cells), player) != null,
                    "the crafting fill ran");
            EncodingRecipe crafting = terminal.encoding().recipe();
            helper.assertValueEqual(crafting.mode(), Recipe.Mode.CRAFTING, "crafting mode");
            helper.assertTrue(crafting.input(0).isPresent() && crafting.input(3).isPresent(), "two planks placed");
            helper.assertTrue(terminal.encoding().getItem(EncodingState.INPUTS).is(Items.STICK), "sticks found");
            helper.assertTrue(EncodingPayloads.fillTransfer(machine, player) == null,
                    "a second fill in one tick is dropped");
            helper.assertValueEqual(planksEverywhere(player, menu, network), before[0], "every plank stays");
        }).thenIdle(1).thenExecute(() -> {
            TerminalMenu menu = (TerminalMenu) player.containerMenu;
            helper.assertTrue(EncodingPayloads.fillTransfer(machine, player) != null, "the machine fill ran");
            EncodingRecipe smelted = terminal.encoding().recipe();
            helper.assertValueEqual(smelted.mode(), Recipe.Mode.PROCESSING, "processing mode");
            helper.assertValueEqual(smelted.worker(),
                    Optional.of(new WorkerType.Machine(new WorkerType.Target.RecipeType(smelting))),
                    "the worker of the recipe type");
            helper.assertValueEqual(smelted.input(0).orElseThrow().amount(), 2L, "two raw iron");
            helper.assertValueEqual(smelted.output(0).orElseThrow().key(), StorageKeys.of(ItemKey.of(Items.IRON_INGOT)),
                    "iron out");
            helper.assertTrue(smelted.input(3).isEmpty(), "the crafting cells went");
            helper.assertValueEqual(planksEverywhere(player, menu, net(terminal)), before[0], "every plank stays");
            helper.assertItemEntityNotPresent(Items.OAK_PLANKS, terminalPos(), 3);
        }).thenSucceed();
    }

    private static final List<Item> CUT_ITEMS = List.of(Items.OAK_PLANKS, Items.STICK, Items.COBBLESTONE,
            Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT, Items.REDSTONE, Items.COAL, Items.DIAMOND,
            Items.EMERALD);

    private static List<PatternTransfer.Entry> entries(int count) {
        List<PatternTransfer.Entry> entries = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            entries.add(
                    new PatternTransfer.Entry(StorageKeys.of(ItemKey.of(CUT_ITEMS.get(i))), 1, Optional.empty(), 1f));
        }
        return entries;
    }

    /**
     * A machine recipe of nine inputs and three outputs fits whole; one of ten and four keeps the first nine inputs and
     * the first three outputs and says both were cut.
     */
    private static void fillCutsToNineAndThree(GameTestHelper helper) {
        EncodingTerminalBlockEntity terminal = network(helper);
        ServerPlayer player = player(helper, "cut", NetworkGameTests.at(TERMINAL_X));
        Optional<ResourceLocation> type = Optional.of(ResourceLocation.withDefaultNamespace("smelting"));
        helper.startSequence().thenWaitUntil(() -> net(terminal)).thenExecute(() -> {
            open(terminal, player, 8, new ArrayList<>());
            EncodingRecipe.Fitted whole = EncodingPayloads.fillTransfer(
                    new EncodingPayloads.FillTransfer(8, type, Optional.empty(), entries(9), entries(3)), player);
            helper.assertTrue(whole != null && !whole.inputsCut() && !whole.outputsCut(), "nine and three fit");
        }).thenIdle(1).thenExecute(() -> {
            EncodingRecipe.Fitted cut = EncodingPayloads.fillTransfer(
                    new EncodingPayloads.FillTransfer(8, type, Optional.empty(), entries(10), entries(4)), player);
            helper.assertTrue(cut != null && cut.inputsCut() && cut.outputsCut(), "ten and four are cut");
            EncodingRecipe recipe = terminal.encoding().recipe();
            for (int cell = 0; cell < EncodingRecipe.INPUTS; cell++) {
                helper.assertValueEqual(recipe.input(cell).map(RecipeDraft.Slot::key),
                        Optional.<StoredKey<?>>of(StorageKeys.of(ItemKey.of(CUT_ITEMS.get(cell)))), "input " + cell);
            }
            for (int cell = 0; cell < EncodingRecipe.OUTPUTS; cell++) {
                helper.assertValueEqual(recipe.output(cell).map(PatternOutput::key),
                        Optional.<StoredKey<?>>of(StorageKeys.of(ItemKey.of(CUT_ITEMS.get(cell)))), "output " + cell);
            }
        }).thenSucceed();
    }

    /**
     * The "More" popup's settings, a cell's amount and a fluid: a dropped fluid sets a processing cell to a bucket and
     * is refused in crafting, an amount edit changes the cell, and Save's draft carries the worker, priority and
     * enabled state picked; a player the network's owner did not let in changes nothing through their own open menu.
     */
    private static void moreAndFluids(GameTestHelper helper) {
        EncodingTerminalBlockEntity terminal = network(helper);
        ServerPlayer player = player(helper, "more", NetworkGameTests.at(TERMINAL_X));
        ServerPlayer stranger = player(helper, "stranger", NetworkGameTests.at(TERMINAL_X));
        NetworkGameTests.controllerEntity(helper, NetworkGameTests.at(1)).setOwner(OwnerRecord.of(player));
        StoredKey<FluidKey> water = StorageKeys.of(FluidKey.of(Fluids.WATER));
        helper.startSequence().thenWaitUntil(() -> net(terminal)).thenExecute(() -> {
            helper.assertFalse(net(terminal).canAccess(stranger), "the stranger has no access");
            open(terminal, stranger, 7, new ArrayList<>());
            helper.assertFalse(
                    EncodingPayloads.ghost(new EncodingPayloads.Ghost(7, 0, Optional.of(STICK), 1), stranger),
                    "no access: no ghost");
            helper.assertFalse(
                    EncodingPayloads.settings(new EncodingPayloads.Settings(7, Optional.of(GROUP), 3, false), stranger),
                    "no access: no settings");
            List<List<ItemStack>> cells = new ArrayList<>();
            for (int cell = 0; cell < 9; cell++) {
                cells.add(cell == 0 ? List.of(new ItemStack(Items.OAK_PLANKS)) : List.of());
            }
            helper.assertTrue(
                    EncodingPayloads.fillCrafting(new EncodingPayloads.FillCrafting(7, cells), stranger) == null,
                    "no access: no fill");
            helper.assertValueEqual(terminal.encoding().recipe(), EncodingRecipe.EMPTY, "the stranger changed nothing");
            TerminalMenu menu = open(terminal, player, 5, new ArrayList<>());
            helper.assertFalse(
                    EncodingPayloads.ghost(new EncodingPayloads.Ghost(5, 0, Optional.of(water), 1000), player),
                    "crafting takes no fluid");
            encoding(menu, player, EncodingPanel.SET_MODE, EncodingState.MODES.indexOf(Recipe.Mode.PROCESSING));
            helper.assertTrue(
                    EncodingPayloads.ghost(new EncodingPayloads.Ghost(5, 0, Optional.of(water), 1000), player),
                    "a fluid in processing");
            helper.assertTrue(EncodingPayloads.ghost(
                    new EncodingPayloads.Ghost(5, EncodingState.INPUTS, Optional.of(STICK), 1), player), "an output");
            helper.assertTrue(EncodingPayloads.amount(new EncodingPayloads.Amount(5, 0, 250), player), "amount set");
            helper.assertTrue(EncodingPayloads.amount(new EncodingPayloads.Amount(5, EncodingState.INPUTS, 4), player),
                    "output amount set");
            helper.assertFalse(EncodingPayloads.amount(new EncodingPayloads.Amount(5, 1, 4), player),
                    "an empty cell has no amount");
            helper.assertTrue(
                    EncodingPayloads.settings(new EncodingPayloads.Settings(5, Optional.of(GROUP), 12, false), player),
                    "settings taken");
            helper.assertFalse(
                    EncodingPayloads.settings(new EncodingPayloads.Settings(6, Optional.empty(), 0, true), player),
                    "another menu's id changes nothing");
            Recipe recipe = built(helper, panel(menu).state().draft(Optional.empty()));
            helper.assertValueEqual(recipe.worker(), GROUP, "the picked worker");
            helper.assertValueEqual(recipe.priority(), 12, "the picked priority");
            helper.assertFalse(recipe.enabled(), "saved disabled");
            helper.assertValueEqual(recipe.picked().getFirst(), water, "water in");
            helper.assertValueEqual(recipe.inputs().getFirst().amount(), 250L, "250 mB");
            helper.assertValueEqual(recipe.outputs().getFirst().amount(), 4L, "four sticks out");
            helper.assertTrue(terminal.encoding().getItem(0).isEmpty(), "a fluid cell shows no item");
            ItemStack bucket = new ItemStack(Items.WATER_BUCKET);
            click(menu, player, bucket, ghost(menu, 1), 0, ClickType.QUICK_MOVE);
            helper.assertValueEqual(terminal.encoding().key(1), Optional.<StoredKey<?>>of(water),
                    "shift-click with a water bucket sets water");
            helper.assertValueEqual(terminal.encoding().amount(1), 1000L, "a bucket of it");
            helper.assertTrue(menu.getCarried().is(Items.WATER_BUCKET), "the bucket stays full on the cursor");
        }).thenSucceed();
    }
}
