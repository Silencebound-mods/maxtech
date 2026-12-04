package dev.silencebound.maxtech.storage.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchData;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.config.BalanceData;
import dev.silencebound.maxtech.lib.logic.CanvasLayout;
import dev.silencebound.maxtech.lib.logic.CoreNodes;
import dev.silencebound.maxtech.lib.logic.ListNodes;
import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NodeGroup;
import dev.silencebound.maxtech.lib.logic.NodeTypes;
import dev.silencebound.maxtech.lib.logic.Port;
import dev.silencebound.maxtech.lib.logic.PortType;
import dev.silencebound.maxtech.lib.logic.SubRule;
import dev.silencebound.maxtech.lib.logic.SubRules;
import dev.silencebound.maxtech.lib.logic.Wire;
import dev.silencebound.maxtech.lib.save.LegacySavedData;
import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.lib.shim.gametest.RegisterGameTestsEvent;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.cell.CellData;
import dev.silencebound.maxtech.storage.cell.CellStorage;
import dev.silencebound.maxtech.storage.cell.StorageCellItem;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.crafting.book.BookPreferences;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBooks;
import dev.silencebound.maxtech.storage.display.DisplaySettings;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.guide.task.GuideTasks;
import dev.silencebound.maxtech.storage.hologram.HologramProjectorBlockEntity;
import dev.silencebound.maxtech.storage.hologram.ProjectorContent;
import dev.silencebound.maxtech.storage.hologram.ProjectorPages;
import dev.silencebound.maxtech.storage.logic.controller.LogicKey;
import dev.silencebound.maxtech.storage.logic.controller.LogicContent;
import dev.silencebound.maxtech.storage.logic.controller.LogicControllerBlockEntity;
import dev.silencebound.maxtech.storage.logic.nodes.StorageActions;
import dev.silencebound.maxtech.storage.logic.nodes.StorageNodes;
import dev.silencebound.maxtech.storage.network.ChannelMode;
import dev.silencebound.maxtech.storage.network.NetworkNames;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.research.StorageResearch;
import dev.silencebound.maxtech.storage.tool.settings.CardSettings;
import dev.silencebound.maxtech.storage.tool.settings.SettingsCardContent;
import dev.silencebound.maxtech.storage.tool.settings.SettingsCards;
import dev.silencebound.maxtech.storage.tool.setup.SetupBlueprint;
import dev.silencebound.maxtech.storage.tool.setup.SetupContent;
import dev.silencebound.maxtech.storage.tool.setup.SetupCopy;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.SnbtPrinterTagVisitor;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Save compatibility from the beta on (owner decision 2026-12-04): a base saved by the build of 2026-12-04 is frozen in
 * {@code fixtures/save_2026_12_04/}, and every later build must load it with its content intact. The fixture holds what
 * a world keeps: the base's blocks with their block entity data as a structure ({@code blocks.snbt}: a powered
 * controller naming its network, a drive with an item cell and a fluid cell and its priorities, a Logic Controller with
 * a sub-rule, a group, a note and list and text wires, a hologram projector with two pages, a tier 1 crafting CPU, a
 * Recipe Library with recipes and machine preferences, and a chest holding a blueprint and a settings card), Storage's
 * and Lib's saved data files ({@code data/*.snbt}: the cells' contents, the recipe books, research progress and the
 * rest), the owner's player attachments ({@code player.snbt}: guide task progress), and a datapack balance file
 * ({@code data/maxtech_storage/maxtech_storage/balance_save_fixture/}).
 *
 * <p>
 * {@code save_fixture_2026_12_04_loads} reads it as the game would: the saved data files go into a folder of their own
 * as {@code .dat} files and load through the same lookups a world uses ({@link LegacySavedData}, {@link CellStorage}'s
 * shards), the block entities load from their tags as a chunk load does ({@link BlockEntity#loadStatic}), the player
 * attachments through {@code Entity.load}. It then checks counts, settings and rules by value, never by comparing tags,
 * so a later build that migrates the format still passes. Nothing goes into the running world.
 *
 * <p>
 * {@code save_fixture_write} builds the base and writes the fixture; it exists only when the GameTest server runs with
 * {@code -PwriteSaveFixture=true} (docs/workflow.md, "Refreshing the save fixture"): refresh only for a deliberate
 * breaking save change, which also needs a migration step.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
public final class SaveFixtureGameTests {
    /** Where the writer puts the fixture; set by the build with -PwriteSaveFixture=true. */
    static final String OUT_PROPERTY = "maxtech_storage.saveFixtureOut";
    private static final String FIXTURE = "/fixtures/save_2026_12_04/";
    private static final String LOADS = "save_fixture_2026_12_04_loads";
    private static final String WRITE = "save_fixture_write";
    private static final String BALANCE = "balance_save_fixture";
    private static final ResourceLocation STRUCTURE = MaxtechStorage.id("empty_42x4x27");
    /** The fixture area, from the test's origin. */
    private static final Vec3i SIZE = new Vec3i(8, 3, 6);
    /** The fixture owner, fixed so its team and research are found again. */
    private static final UUID OWNER = UUID.fromString("5a7e0000-0000-4000-8000-00000000f1c5");
    private static final String NETWORK = "Fixture Vault";
    private static final StoredKey<ItemKey> COBBLE = StorageKeys.of(ItemKey.of(Items.COBBLESTONE));
    private static final StoredKey<ItemKey> STONE = StorageKeys.of(ItemKey.of(Items.STONE));
    private static final StoredKey<FluidKey> WATER = StorageKeys.of(FluidKey.of(Fluids.WATER));
    private static final StoredKey<FluidKey> LAVA = StorageKeys.of(FluidKey.of(Fluids.LAVA));
    private static final ResourceLocation RESEARCH = MaxtechStorage.id("holo_displays");
    private static final List<ResourceLocation> GUIDE_DONE = List.of(MaxtechStorage.id("controller"),
            MaxtechStorage.id("drive"));
    private static final BlockPos LIBRARY = new BlockPos(2, 1, 4);
    private static final BlockPos CHEST = new BlockPos(6, 1, 4);
    private static final long SUB_RULE = 7001L;

    static {
        TestStorage.init();
        StorageTestEnvironment.init();
        StorageTests.function(LOADS, SaveFixtureGameTests::loads);
        if (System.getProperty(OUT_PROPERTY) != null) {
            StorageTests.function(WRITE, SaveFixtureGameTests::write);
        }
    }

    private SaveFixtureGameTests() {
    }

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        // Its own batch: the balance file changes the server config while it runs.
        StorageTests.test(event,
                event.registerEnvironment(MaxtechStorage.id("save_fixture"), StorageTestEnvironment.plain()), LOADS,
                STRUCTURE, 40);
        if (System.getProperty(OUT_PROPERTY) != null) {
            StorageTests.test(event,
                    event.registerEnvironment(MaxtechStorage.id("save_fixture_write"), StorageTestEnvironment.plain()),
                    WRITE, STRUCTURE, 400);
        }
    }

    // ---- the check

    private static void loads(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Map<String, BlockEntity> entities = blockEntities(helper);
        Path folder = dataFolder();
        try {
            DimensionDataStorage storage = new DimensionDataStorage(folder.toFile(), level.getServer().getFixerUpper(),
                    level.registryAccess());
            CellStorage cells = CellStorage.load(storage, folder, level.registryAccess());

            // The network: its name, the drive's cells and priorities, every stored amount.
            ControllerBlockEntity controller = entity(entities, "storage_controller", ControllerBlockEntity.class);
            helper.assertValueEqual(controller.networkName(), NETWORK, "network name");
            DriveBlockEntity drive = entity(entities, "storage_drive", DriveBlockEntity.class);
            helper.assertValueEqual(drive.cellCount(), 2, "cells in the drive");
            helper.assertValueEqual(drive.priorities().insert(), 7, "insert priority");
            helper.assertValueEqual(drive.priorities().extract(), 3, "extract priority");
            List<ItemStack> stacks = drive.cells().copyToList();
            long itemCell = cellId(helper, stacks, CellContent.ITEM_TYPE.id());
            long fluidCell = cellId(helper, stacks, CellContent.FLUID_TYPE.id());
            helper.assertTrue(cells.contains(itemCell) && cells.contains(fluidCell), "both cells' contents");
            helper.assertValueEqual(cells.amount(itemCell, COBBLE), 12_345L, "cobblestone");
            helper.assertValueEqual(cells.amount(itemCell, StorageKeys.of(gem())), 3L, "the named diamonds");
            helper.assertValueEqual(cells.kinds(itemCell), 2, "item kinds");
            helper.assertValueEqual(cells.amount(fluidCell, WATER), 64_000L, "water");
            helper.assertValueEqual(cells.amount(fluidCell, LAVA), 1_000L, "lava");
            helper.assertValueEqual(cells.keptKinds(itemCell) + cells.keptKinds(fluidCell), 0, "nothing kept unread");

            // The crafting CPU: a tier 1 core with no job.
            CpuCoreBlockEntity cpu = entity(entities, "crafting_cpu_tier_1", CpuCoreBlockEntity.class);
            helper.assertValueEqual(cpu.tier(), 1, "CPU tier");
            helper.assertTrue(cpu.job() == null && !cpu.busy(), "the CPU has no job");

            // The Recipe Library: its book's recipes and machine preferences.
            LibraryCoreBlockEntity core = entity(entities, "recipe_library_core", LibraryCoreBlockEntity.class);
            UUID library = core.libraryId();
            RecipeBooks.Shard shard = LegacySavedData.computeIfAbsent(storage, folder, level.registryAccess(),
                    RecipeBooks.shardType(RecipeBooks.shardOf(library)));
            RecipeBook book = shard.books().get(library);
            if (book == null) {
                throw new GameTestAssertException("no recipe book for the library " + library);
            }
            helper.assertValueEqual(book.size(), 2, "recipes in the book");
            int enabled = 0;
            int prioritised = 0;
            for (Recipe recipe : book.recipes()) {
                enabled += recipe.enabled() ? 1 : 0;
                prioritised += recipe.priority() == 5 ? 1 : 0;
                helper.assertValueEqual(recipe.inputs().size(), 1, "inputs of " + recipe.id());
            }
            helper.assertValueEqual(enabled, 1, "enabled recipes");
            helper.assertValueEqual(prioritised, 1, "recipes with priority 5");
            helper.assertValueEqual(book.preferences(), preferences(), "machine preferences");

            // The Logic Controller: two rules with a sub-rule, a group, a note, and list and text wires.
            LogicControllerBlockEntity logic = entity(entities, "logic_controller", LogicControllerBlockEntity.class);
            helper.assertValueEqual(logic.worker().size(), 2, "rules");
            helper.assertValueEqual(logic.worker().name(0), "Cobble alarm", "first rule's name");
            helper.assertValueEqual(logic.worker().name(1), "Stock report", "second rule's name");
            LogicGraph<LogicKey> alarm = logic.worker().graph(0);
            helper.assertValueEqual(alarm.subRules().size(), 1, "sub-rules");
            SubRule<LogicKey> sub = alarm.subRules().get(0);
            helper.assertValueEqual(sub.id(), SUB_RULE, "sub-rule id");
            helper.assertValueEqual(sub.name(), "Warn", "sub-rule name");
            helper.assertValueEqual(sub.body().nodes().size(), 2, "sub-rule body nodes");
            helper.assertValueEqual(alarm.groups().size(), 1, "groups");
            NodeGroup group = alarm.groups().get(0);
            helper.assertValueEqual(group.title(), "Watch", "group title");
            helper.assertValueEqual(group.colour(), 3, "group colour");
            helper.assertValueEqual(alarm.layout().notes().size(), 1, "notes");
            helper.assertValueEqual(alarm.layout().notes().get(0).text(), "Warns when cobble piles up", "note");
            LogicGraph<LogicKey> report = logic.worker().graph(1);
            helper.assertValueEqual(report.nodes().size(), 5, "report nodes");
            helper.assertValueEqual(report.wires().size(), 4, "report wires");
            helper.assertValueEqual(wiresOf(report, PortType.LIST), 1, "list wires");
            helper.assertValueEqual(wiresOf(report, PortType.TEXT), 1, "text wires");
            helper.assertValueEqual(templateOf(report), "Kinds: {a}", "the text format's template");

            // The hologram projector's pages.
            HologramProjectorBlockEntity projector = entity(entities, "hologram_projector",
                    HologramProjectorBlockEntity.class);
            ProjectorPages pages = projector.pages();
            helper.assertValueEqual(pages.count(), 2, "pages");
            helper.assertValueEqual(pages.page(), 1, "the page shown");
            helper.assertValueEqual(pages.pages().get(0).text(), "Fixture page one", "first page");
            helper.assertValueEqual(pages.pages().get(1).text(), "Fixture page two", "second page");
            helper.assertValueEqual(pages.pages().get(1).accent(), 4, "second page's accent");

            // The chest's blueprint and settings card.
            ChestBlockEntity chest = entity(entities, "chest", ChestBlockEntity.class);
            SetupBlueprint blueprint = chest.getItem(0).get(SetupContent.BLUEPRINT.get());
            if (blueprint == null) {
                throw new GameTestAssertException("the blueprint lost its copy");
            }
            helper.assertValueEqual(blueprint.entries().size(), 2, "blocks in the blueprint");
            CardSettings card = chest.getItem(1).get(SettingsCardContent.SETTINGS.get());
            if (card == null) {
                throw new GameTestAssertException("the settings card lost its settings");
            }
            DriveBlockEntity pasted = new DriveBlockEntity(drive.getBlockPos(), drive.getBlockState());
            helper.assertTrue(SettingsCards.paste(pasted, card), "the card pastes onto a drive");
            helper.assertValueEqual(pasted.priorities().insert(), 7, "the card's insert priority");
            helper.assertValueEqual(pasted.priorities().extract(), 3, "the card's extract priority");

            // Research progress of the owner's team.
            ResearchData research = LegacySavedData.computeIfAbsent(storage, folder, level.registryAccess(),
                    StorageResearch.TREE.savedDataType());
            ResearchState team = research.stateOf(OWNER);
            helper.assertTrue(team.completed(RESEARCH), "research entry completed");
            helper.assertValueEqual(team.points(), 25L, "research points");
        } finally {
            delete(folder);
        }

        // Guide task progress, from the owner's player data.
        ServerPlayer owner = owner(level);
        owner.load(fixtureTag("player.snbt"));
        helper.assertValueEqual(GuideTasks.progress(owner).done(), GUIDE_DONE, "guide tasks done");

        // The datapack balance file, laid over the preset, then the real balance files again.
        ResourceManager manager = level.getServer().getResourceManager();
        try {
            helper.assertValueEqual(BalanceData.reload(manager, BALANCE), List.of(), "balance file problems");
            helper.assertValueEqual(StorageServerConfig.CABLE_CHANNELS_TIER_1.getAsInt(), 12, "tier-1 channels");
            helper.assertValueEqual(StorageServerConfig.CONTROLLER_BUFFER_MU_KEY.getAsLong(), 20_000L,
                    "controller buffer");
            helper.assertValueEqual(StorageServerConfig.CHANNEL_MODE.get(), ChannelMode.LIMITED, "channel mode");
        } finally {
            BalanceData.reload(manager, BalanceData.FOLDER);
        }
        helper.succeed();
    }

    /**
     * The fixture's block entities loaded from their tags as a chunk load does, by their block's path (such as
     * {@code drive}); none goes into the level.
     */
    private static Map<String, BlockEntity> blockEntities(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CompoundTag structure;
        try {
            structure = NbtUtils.snbtToStructure(fixtureText("blocks.snbt"));
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new GameTestAssertException("blocks.snbt unreadable: " + e.getMessage());
        }
        ListTag palette = structure.getList("palette", Tag.TAG_COMPOUND);
        List<BlockState> states = new ArrayList<>();
        for (int i = 0; i < palette.size(); i++) {
            states.add(NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), palette.getCompound(i)));
        }
        Map<String, BlockEntity> loaded = new HashMap<>();
        ListTag blocks = structure.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag block = blocks.getCompound(i);
            if (!block.contains("nbt")) {
                continue;
            }
            ListTag at = block.getList("pos", Tag.TAG_INT);
            BlockPos pos = helper.absolutePos(new BlockPos(at.getInt(0), at.getInt(1), at.getInt(2)));
            BlockState state = states.get(block.getInt("state"));
            CompoundTag nbt = block.getCompound("nbt").copy();
            nbt.putInt("x", pos.getX());
            nbt.putInt("y", pos.getY());
            nbt.putInt("z", pos.getZ());
            BlockEntity entity = BlockEntity.loadStatic(pos, state, nbt, level.registryAccess());
            if (entity == null) {
                throw new GameTestAssertException("the block entity at " + at + " did not load");
            }
            loaded.put(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath(), entity);
        }
        return loaded;
    }

    private static <T extends BlockEntity> T entity(Map<String, BlockEntity> entities, String path, Class<T> type) {
        BlockEntity entity = entities.get(path);
        if (!type.isInstance(entity)) {
            throw new GameTestAssertException("the fixture's " + path + " did not load: " + entity);
        }
        return type.cast(entity);
    }

    private static long cellId(GameTestHelper helper, List<ItemStack> stacks, ResourceLocation type) {
        for (ItemStack stack : stacks) {
            CellData data = StorageCellItem.data(stack);
            if (data != null && data.type().equals(type)) {
                helper.assertTrue(data.hasId(), "the " + type + " cell has its id");
                return data.id();
            }
        }
        throw new GameTestAssertException("no " + type + " cell in the drive");
    }

    private static int wiresOf(LogicGraph<LogicKey> graph, PortType type) {
        int count = 0;
        for (Wire wire : graph.wires()) {
            LogicNode<LogicKey> from = graph.node(wire.from());
            if (from == null) {
                throw new GameTestAssertException("a wire from no node: " + wire);
            }
            for (Port port : from.type().outputs(from.settings())) {
                if (port.name().equals(wire.output()) && port.type() == type) {
                    count++;
                }
            }
        }
        return count;
    }

    private static String templateOf(LogicGraph<LogicKey> graph) {
        for (LogicNode<LogicKey> node : graph.nodes()) {
            if (node.type() == CoreNodes.TEXT_FORMAT) {
                return node.settings().text("template").orElse("");
            }
        }
        throw new GameTestAssertException("no text format node");
    }

    // ---- the writer

    private static void write(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = owner(level);
        BlockPos core = NetworkGameTests.controller(helper, 1);
        NetworkGameTests.power(helper, core, 1_000_000);
        DriveBlockEntity drive = CellGameTests.drive(helper, NetworkGameTests.at(2));
        drive.insertCell(CellGameTests.cell(CellContent.ITEM_TYPE.id(), 2));
        drive.insertCell(CellGameTests.cell(CellContent.FLUID_TYPE.id(), 2));
        drive.setPriorities(7, 3, false);
        helper.setBlock(NetworkGameTests.at(3), LogicContent.CONTROLLER.get());
        LogicControllerBlockEntity logic = LogicControllerGameTests.entity(helper, NetworkGameTests.at(3));
        logic.setOwner(OwnerRecord.of(owner));
        helper.setBlock(NetworkGameTests.at(4), ProjectorContent.BASIC.get());
        helper.setBlock(NetworkGameTests.at(5), CpuContent.CORE_1.get());
        helper.setBlock(LIBRARY, LibraryContent.CORE.get());
        helper.setBlock(LIBRARY.east(), LibraryContent.SHELF.get());
        GameTestHelpers.getBlockEntity(helper, LIBRARY.east(), LibraryShelfBlockEntity.class)
                .insert(new ItemStack(LibraryContent.MEMORY.get(1).get()));
        helper.setBlock(CHEST, Blocks.CHEST);
        helper.startSequence().thenWaitUntil(() -> {
            CellGameTests.mounted(helper, drive, 0);
            CellGameTests.mounted(helper, drive, 1);
            helper.assertTrue(drive.network() != null, "the drive is in no network");
            helper.assertTrue(logic.network() != null, "the logic controller is in no network");
            helper.assertTrue(core(helper).formed(), "the library is not formed");
        }).thenExecute(() -> {
            NetworkState network = NetworkGameTests.state(helper, core);
            insert(helper, network, COBBLE, 12_345);
            insert(helper, network, StorageKeys.of(gem()), 3);
            insert(helper, network, WATER, 64_000);
            insert(helper, network, LAVA, 1_000);
            helper.assertValueEqual(NetworkGameTests.controllerEntity(helper, core).rename(NETWORK),
                    NetworkNames.Renamed.DONE, "renamed");
            logic.worker().setGraph(0, "Cobble alarm", alarm());
            logic.worker().setGraph(1, "Stock report", report());
            GameTestHelpers.getBlockEntity(helper, NetworkGameTests.at(4), HologramProjectorBlockEntity.class)
                    .applyPages(new ProjectorPages(List.of(DisplaySettings.DEFAULT.withText("Fixture page one"),
                            DisplaySettings.DEFAULT.withText("Fixture page two").withAccent(4)), 1));
            LibraryCoreBlockEntity library = core(helper);
            helper.assertValueEqual(library.add(recipe(STONE, 5, true)), RecipeBook.AddResult.ADDED, "first recipe");
            helper.assertValueEqual(library.add(recipe(StorageKeys.of(ItemKey.of(Items.GRAVEL)), 0, false)),
                    RecipeBook.AddResult.ADDED, "second recipe");
            library.book().setPreferences(preferences());
            ItemStack blueprint = new ItemStack(SetupContent.ITEM.get());
            SetupCopy.Result copied = SetupCopy.copy(owner, level, helper.absolutePos(NetworkGameTests.at(1)),
                    helper.absolutePos(NetworkGameTests.at(2)));
            blueprint.set(SetupContent.BLUEPRINT.get(), copied.blueprint()
                    .orElseThrow(() -> new GameTestAssertException("no blueprint: " + copied.status())));
            ItemStack card = new ItemStack(SettingsCardContent.CARD.get());
            card.set(SettingsCardContent.SETTINGS.get(), SettingsCards.copy(drive));
            ChestBlockEntity chest = GameTestHelpers.getBlockEntity(helper, CHEST, ChestBlockEntity.class);
            chest.setItem(0, blueprint);
            chest.setItem(1, card);
            ResearchState team = StorageResearch.data(level.getServer()).stateOf(OWNER);
            Research.grant(team, RESEARCH);
            Research.addPoints(team, 25);
            setGuideProgress(owner, new GuideTasks.Progress(GUIDE_DONE));
            writeFixture(helper, owner);
        }).thenSucceed();
    }

    private static LibraryCoreBlockEntity core(GameTestHelper helper) {
        return GameTestHelpers.getBlockEntity(helper, LIBRARY, LibraryCoreBlockEntity.class);
    }

    private static void insert(GameTestHelper helper, NetworkState network, StoredKey<?> key, long amount) {
        helper.assertValueEqual(NetworkGameTests.insert(network, key, amount), amount, "stored " + key);
    }

    /** A diamond with a name: a stored key with data components. */
    private static ItemKey gem() {
        ItemStack stack = new ItemStack(Items.DIAMOND);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Fixture gem"));
        return ItemKey.of(stack);
    }

    private static ServerPlayer owner(ServerLevel level) {
        return new ServerPlayer(level.getServer(), level, new GameProfile(OWNER, "fixture_owner"),
                ClientInformation.createDefault());
    }

    /** Smelting prefers the furnaces group, then the smokers group. */
    private static BookPreferences preferences() {
        return new BookPreferences(Map.of(BookPreferences.SMELTING,
                List.of(new WorkerType.Machine(new WorkerType.Target.Group("furnaces")),
                        new WorkerType.Machine(new WorkerType.Target.Group("smokers")))));
    }

    /** A cobblestone-to-{@code output} machine recipe. */
    private static Recipe recipe(StoredKey<?> output, int priority, boolean enabled) {
        return new Recipe(UUID.randomUUID(), Recipe.Mode.PROCESSING,
                List.of(new PatternInput(new PatternIngredient.Exact(COBBLE), 1, Optional.empty(), false)),
                List.of(COBBLE), List.of(new PatternOutput(output, 1, 1f)), Optional.empty(), Optional.empty(),
                new WorkerType.Machine(new WorkerType.Target.Group("furnaces")), priority, enabled,
                Recipe.Source.MANUAL, Recipe.Substitutes.NONE, Map.of());
    }

    /**
     * "More than 1000 cobblestone" into a notice, the notice extracted into sub-rule {@link #SUB_RULE}; the crossing in
     * a group, and a note.
     */
    private static LogicGraph<LogicKey> alarm() {
        LogicGraph<LogicKey> graph = new LogicControllerGameTests.Graph()
                .node(1, StorageNodes.COUNT_CROSSES,
                        s -> s.withItem("item", LogicKey.of(COBBLE)).withNumber("threshold", 1000))
                .node(2, StorageActions.NOTIFY, s -> s.withText("text", "Cobble piles up")).wire(1, "crossed", 2, "do")
                .build();
        LogicGraph<LogicKey> extracted = SubRules.extract(graph, List.of(2), SUB_RULE, "Warn").made()
                .orElseThrow(() -> new GameTestAssertException("the sub-rule was not made")).graph();
        return new LogicGraph<>(extracted.nodes(), extracted.wires(),
                List.of(new NodeGroup(1, "Watch", 3, false, List.of(1))), extracted.subRules(),
                new CanvasLayout(List.of(new CanvasLayout.Note(1, 0, -40, "Warns when cobble piles up")), List.of()));
    }

    /** A redstone change sends "Kinds: n" as a notice: a list into its statistics, a text into the notice. */
    private static LogicGraph<LogicKey> report() {
        return new LogicControllerGameTests.Graph().node(1, NodeTypes.REDSTONE_CHANGES, s -> s)
                .node(2, ListNodes.MAKE_LIST, s -> s).node(3, ListNodes.LIST_STATS, s -> s)
                .node(4, CoreNodes.TEXT_FORMAT, s -> s.withText("template", "Kinds: {a}"))
                .node(5, StorageActions.NOTIFY, s -> s).wire(2, "list", 3, "list").wire(3, "entries", 4, "a")
                .wire(4, "text", 5, "text").wire(1, "changed", 5, "do").build();
    }

    @SuppressWarnings("unchecked") // the attachment Storage registers under this id holds GuideTasks.Progress
    private static void setGuideProgress(ServerPlayer player, GuideTasks.Progress progress) {
        AttachmentType<GuideTasks.Progress> type = (AttachmentType<GuideTasks.Progress>) NeoForgeRegistries.ATTACHMENT_TYPES
                .get(MaxtechStorage.id("guide_tasks"));
        if (type == null) {
            throw new GameTestAssertException("no guide task attachment");
        }
        player.setData(type, progress);
    }

    /** Writes the base's blocks, Storage's and Lib's saved data and the owner's attachments into the fixture folder. */
    private static void writeFixture(GameTestHelper helper, ServerPlayer owner) {
        ServerLevel level = helper.getLevel();
        Path out = Path.of(System.getProperty(OUT_PROPERTY));
        try {
            delete(out);
            Files.createDirectories(out.resolve("data"));
            StructureTemplate template = new StructureTemplate();
            template.fillFromWorld(level, helper.absolutePos(BlockPos.ZERO), SIZE, false, Blocks.AIR);
            Files.writeString(out.resolve("blocks.snbt"), NbtUtils.structureToSnbt(template.save(new CompoundTag())),
                    StandardCharsets.UTF_8);
            CompoundTag player = owner.saveWithoutId(new CompoundTag());
            CompoundTag attachments = new CompoundTag();
            attachments.put(AttachmentHolder.ATTACHMENTS_NBT_KEY,
                    player.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY));
            Files.writeString(out.resolve("player.snbt"), snbt(attachments), StandardCharsets.UTF_8);
            level.getDataStorage().save();
            IOUtilities.waitUntilIOWorkerComplete();
            Path data = LegacySavedData.legacyFolder(level.dimension(),
                    level.getServer().getWorldPath(LevelResource.ROOT).normalize());
            List<String> names = new ArrayList<>();
            try (Stream<Path> files = Files.list(data)) {
                for (Path file : files.sorted().toList()) {
                    String name = file.getFileName().toString();
                    if (name.startsWith("maxtech_") && name.endsWith(".dat")) {
                        names.add(name.substring(0, name.length() - ".dat".length()));
                        CompoundTag tag = NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
                        Files.writeString(out.resolve("data").resolve(name.replace(".dat", ".snbt")), snbt(tag),
                                StandardCharsets.UTF_8);
                    }
                }
            }
            Files.writeString(out.resolve("data/files.txt"), String.join("\n", names) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ---- files

    private static String snbt(CompoundTag tag) {
        return new SnbtPrinterTagVisitor().visit(tag) + "\n";
    }

    private static String fixtureText(String name) {
        try (InputStream in = SaveFixtureGameTests.class.getResourceAsStream(FIXTURE + name)) {
            if (in == null) {
                throw new GameTestAssertException("no fixture file " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static CompoundTag fixtureTag(String name) {
        try {
            return TagParser.parseTag(fixtureText(name));
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new GameTestAssertException(name + " unreadable: " + e.getMessage());
        }
    }

    /** The fixture's saved data as {@code .dat} files in a new folder, as a world keeps them. */
    private static Path dataFolder() {
        try {
            Path folder = Files.createTempDirectory("maxtech_save_fixture");
            for (String name : fixtureText("data/files.txt").lines().filter(line -> !line.isBlank()).toList()) {
                NbtIo.writeCompressed(fixtureTag("data/" + name + ".snbt"), folder.resolve(name + ".dat"));
            }
            return folder;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void delete(Path root) {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
