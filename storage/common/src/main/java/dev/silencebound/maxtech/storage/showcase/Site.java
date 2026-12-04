package dev.silencebound.maxtech.storage.showcase;

// PLATFORM-LEAK: transfer types to stock networks and machines; allowed in common (ADR-0002).
import static java.nio.charset.StandardCharsets.UTF_8;
import dev.silencebound.maxtech.lib.api.conduit.ConduitType;
import dev.silencebound.maxtech.lib.api.research.Research;
import dev.silencebound.maxtech.lib.api.research.ResearchState;
import dev.silencebound.maxtech.lib.api.research.ResearchTree;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.security.OwnerRecord;
import dev.silencebound.maxtech.lib.conduit.ConduitBlock;
import dev.silencebound.maxtech.lib.conduit.ConduitBlockEntity;
import dev.silencebound.maxtech.lib.facade.Facades;
import dev.silencebound.maxtech.lib.shim.transfer.ResourceHandlerUtil;
import dev.silencebound.maxtech.lib.shim.transfer.item.ItemResource;
import dev.silencebound.maxtech.lib.shim.transfer.transaction.Transaction;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.WorkerType;
import dev.silencebound.maxtech.storage.cable.StorageCableBlock;
import dev.silencebound.maxtech.storage.cell.CellCasing;
import dev.silencebound.maxtech.storage.cell.CellContent;
import dev.silencebound.maxtech.storage.cell.CellData;
import dev.silencebound.maxtech.storage.cell.StorageCellItem;
import dev.silencebound.maxtech.storage.condition.ConditionContent;
import dev.silencebound.maxtech.storage.condition.ConditionSettings;
import dev.silencebound.maxtech.storage.condition.ConditionSwitchBlockEntity;
import dev.silencebound.maxtech.storage.condition.ConditionType;
import dev.silencebound.maxtech.storage.controller.ControllerBlockEntity;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.crafter.CrafterContent;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeIndex;
import dev.silencebound.maxtech.storage.crafting.detect.WorkerRecipeTypes;
import dev.silencebound.maxtech.storage.crafting.job.CraftLimits;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfBlockEntity;
import dev.silencebound.maxtech.storage.drive.DriveBlockEntity;
import dev.silencebound.maxtech.storage.drive.DriveContent;
import dev.silencebound.maxtech.storage.iface.InterfaceContent;
import dev.silencebound.maxtech.storage.machine.StorageMachineBlockEntity;
import dev.silencebound.maxtech.storage.network.DeviceLabel;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.part.CableParts;
import dev.silencebound.maxtech.storage.part.PartType;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import dev.silencebound.maxtech.storage.research.StorageResearch;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/**
 * Places a showcase build's blocks by offsets from its corner ({@code origin}; y 0 is the first layer above the floor)
 * and sets them up through the same block-entity methods the GameTests use, so a build works without a player touching
 * it: cables, drives with cells, chests, machines with full buffers, CPUs, a Recipe Library with its recipes, and stock
 * queued until the network has formed ({@link Later}). What did not set up goes into {@code warnings}. The showcase
 * stations use it through {@link Kit}, which takes zone positions; the dev scenes use it directly. Server thread only.
 */
public final class Site {
    public final ServerLevel level;
    public final BlockPos origin;
    public final OwnerRecord owner;
    public final List<String> warnings;

    public Site(ServerLevel level, BlockPos origin, OwnerRecord owner, List<String> warnings) {
        this.level = level;
        this.origin = origin;
        this.owner = owner;
        this.warnings = warnings;
    }

    public BlockPos pos(int x, int y, int z) {
        return origin.offset(x, y, z);
    }

    public void set(int x, int y, int z, BlockState state) {
        level.setBlock(pos(x, y, z), state, Block.UPDATE_ALL);
    }

    /** Places {@code block} facing {@code facing} where it has a facing property; returns the world position. */
    public BlockPos place(int x, int y, int z, Block block, @Nullable Direction facing) {
        BlockState state = block.defaultBlockState();
        if (facing != null) {
            if (state.hasProperty(BlockStateProperties.FACING)) {
                state = state.setValue(BlockStateProperties.FACING, facing);
            } else if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) && facing.getAxis().isHorizontal()) {
                state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
            }
        }
        BlockPos pos = pos(x, y, z);
        level.setBlockAndUpdate(pos, state);
        return pos;
    }

    public <T> @Nullable T entity(BlockPos pos, Class<T> type) {
        BlockEntity entity = level.getBlockEntity(pos);
        if (type.isInstance(entity)) {
            return type.cast(entity);
        }
        warnings.add("no " + type.getSimpleName() + " at " + pos.toShortString());
        return null;
    }

    /** A tier-1 CPU core at ({@code x}, 0, {@code z}) with its storage north of it and a lane east of it. */
    public void cpu(int x, int z) {
        cpu(x, 0, z);
    }

    /** {@link #cpu(int, int)} at height {@code y}. */
    public void cpu(int x, int y, int z) {
        place(x, y, z, CpuContent.CORE_1.get(), null);
        place(x, y, z - 1, CpuContent.STORAGE.get(), null);
        place(x + 1, y, z, CpuContent.LANE.get(), null);
    }

    /**
     * Background crafts of four at a time: the card asks for crafting.cardMaxRequest (64) ingots at once, and a job
     * hands its ingots over only when it ends, so at ten seconds an ingot the chest would stay empty for over ten
     * minutes. Automated jobs of 4 fill it within a minute; the stock keeper's sticks come in jobs of 4 too.
     */
    public void limitJobs(BlockPos controller) {
        ControllerBlockEntity core = entity(controller, ControllerBlockEntity.class);
        if (core != null) {
            core.setCraftLimits(new CraftLimits(4, CraftLimits.FOLLOW_CONFIG));
        }
    }

    public void owned(BlockPos controller) {
        ControllerBlockEntity entity = entity(controller, ControllerBlockEntity.class);
        if (entity != null) {
            entity.setOwner(owner);
        }
    }

    public void cable(int x, int y, int z, ConduitType type, @Nullable DyeColor colour) {
        if (!ConduitBlock.placeConduit(level, pos(x, y, z), type, colour)) {
            warnings.add("cable not placed at " + pos(x, y, z).toShortString());
        }
    }

    public void facade(int x, int y, int z, BlockState facade) {
        BlockPos pos = pos(x, y, z);
        ConduitBlockEntity cable = entity(pos, ConduitBlockEntity.class);
        if (cable != null && !Facades.set(level, pos, cable, facade)) {
            warnings.add("facade refused at " + pos.toShortString());
        }
    }

    public void part(int x, int y, int z, Direction side, PartType type, ItemStack stack) {
        CableParts parts = StorageCableBlock.parts(level, pos(x, y, z));
        if (parts == null || !parts.place(side, type, null, stack)) {
            warnings.add("part not placed at " + pos(x, y, z).toShortString());
        }
    }

    @Nullable
    public DriveBlockEntity drive(int x, int z, ItemStack... cells) {
        return drive(x, 0, z, Direction.NORTH, cells);
    }

    @Nullable
    public DriveBlockEntity drive(int x, int y, int z, Direction facing, ItemStack... cells) {
        DriveBlockEntity drive = entity(place(x, y, z, DriveContent.DRIVE.get(), facing), DriveBlockEntity.class);
        if (drive == null) {
            return null;
        }
        for (ItemStack cell : cells) {
            if (!drive.insertCell(cell)) {
                warnings.add("drive refused " + cell.getHoverName().getString());
            }
        }
        return drive;
    }

    /** A lever or button on the floor or ceiling, facing north; the block it hangs on must be there first. */
    public void attached(int x, int y, int z, Block block, AttachFace face) {
        BlockState state = block.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, face)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        set(x, y, z, state);
    }

    /** A condition switch in "driven by logic" mode with {@code label}, and a redstone lamp on top. */
    public void logicSwitch(int x, int y, int z, String label, DyeColor colour) {
        ConditionSwitchBlockEntity entity = entity(place(x, y, z, ConditionContent.SWITCH.get(), null),
                ConditionSwitchBlockEntity.class);
        if (entity != null) {
            entity.worker().setSettings(ConditionSettings.DEFAULT.withType(ConditionType.LOGIC));
            entity.setLabel(DeviceLabel.of(label, colour));
        }
        set(x, y + 1, z, Blocks.REDSTONE_LAMP.defaultBlockState());
    }

    /**
     * A Crafter at ({@code x}, {@code z}) and the Recipe Library at ({@code libraryX}, {@code z}) whose book gets the
     * sticks recipe ({@link #library}). Both must touch the station's cable.
     */
    public void bookCrafter(int x, int z, int libraryX) {
        place(x, 0, z, CrafterContent.CRAFTER.get(), Direction.NORTH);
        library(libraryX, z, () -> List.of(STICKS));
    }

    /**
     * A Recipe Library core at ({@code x}, {@code z}) with a shelf north of it holding recipe memory; once the library
     * works, its book gets {@code recipes}, asked for only then so detected recipes can be read. The core must touch
     * the station's cable.
     */
    public void library(int x, int z, Supplier<List<Recipe>> recipes) {
        library(x, 0, z, Direction.NORTH, recipes);
    }

    /** {@link #library(int, int, Supplier)} at height {@code y}, with the shelf on side {@code shelfSide}. */
    public void library(int x, int y, int z, Direction shelfSide, Supplier<List<Recipe>> recipes) {
        BlockPos core = place(x, y, z, LibraryContent.CORE.get(), null);
        LibraryShelfBlockEntity shelf = entity(place(x + shelfSide.getStepX(), y + shelfSide.getStepY(),
                z + shelfSide.getStepZ(), LibraryContent.SHELF.get(), null), LibraryShelfBlockEntity.class);
        if (shelf != null) {
            shelf.insert(new ItemStack(LibraryContent.MEMORY_1.get()));
        }
        Later.task(level, core, () -> {
            if (!(level.getBlockEntity(core) instanceof LibraryCoreBlockEntity library)) {
                // Cleared or rebuilt meanwhile.
                return true;
            }
            if (!library.formed() || !library.inCharge() || library.capacity() == 0) {
                return false;
            }
            for (Recipe recipe : recipes.get()) {
                library.add(recipe);
            }
            return true;
        });
    }

    /** An interface block, which works the machines beside it for the network's Recipe Book. */
    public void worker(int x, int y, int z) {
        place(x, y, z, InterfaceContent.INTERFACE.get(), null);
    }

    /**
     * The detected recipe of {@code machine} that makes {@code output} from {@code input} (any input when null), as the
     * Recipe Book enables it for that block; empty, with a warning, when the game has none.
     */
    public List<Recipe> detected(Block machine, StoredKey<?> output, @Nullable StoredKey<?> input) {
        ResourceLocation block = BuiltInRegistries.BLOCK.getKey(machine);
        WorkerRecipeIndex index = WorkerRecipeIndex.of(level.getServer());
        for (ResourceLocation type : WorkerRecipeTypes.types(block)) {
            for (DetectedRecipe recipe : index.type(type).recipes()) {
                if (recipe.outputs().getFirst().key().equals(output)
                        && (input == null || recipe.picked().contains(input))) {
                    Optional<Recipe> found = recipe.toRecipe(recipe.worker(block));
                    if (found.isPresent()) {
                        return List.of(found.get());
                    }
                }
            }
        }
        warnings.add("no detected " + block + " recipe makes " + output);
        return List.of();
    }

    /** The furnace's detected raw iron to iron ingot recipe. */
    public List<Recipe> smelting() {
        return detected(Blocks.FURNACE, StorageKeys.of(ItemKey.of(Items.IRON_INGOT)),
                StorageKeys.of(ItemKey.of(Items.RAW_IRON)));
    }

    public void chest(int x, int y, int z, ItemStack... stacks) {
        set(x, y, z, Blocks.CHEST.defaultBlockState());
        if (level.getBlockEntity(pos(x, y, z)) instanceof Container chest) {
            for (int i = 0; i < stacks.length && i < chest.getContainerSize(); i++) {
                chest.setItem(i, stacks[i]);
            }
        }
    }

    public BlockPos machine(int x, int y, int z, Block block, ItemStack... inputs) {
        return machine(x, y, z, Direction.NORTH, block, inputs);
    }

    public BlockPos machine(int x, int y, int z, Direction facing, Block block, ItemStack... inputs) {
        BlockPos pos = place(x, y, z, block, facing);
        StorageMachineBlockEntity machine = entity(pos, StorageMachineBlockEntity.class);
        if (machine != null) {
            fillMachine(machine, warnings, inputs);
        }
        return pos;
    }

    /** Fills the box between the two corners, both included, with {@code state}. */
    public void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    set(x, y, z, state);
                }
            }
        }
    }

    /** Queues {@code amount} of {@code key} for the network at {@code node}, stored once it has formed. */
    public void stock(BlockPos node, StoredKey<?> key, long amount) {
        Later.stock(level, node, key, amount);
    }

    /**
     * Fills {@code machine}'s energy buffer and inserts {@code inputs}, noting in {@code warnings} what it did not
     * take.
     */
    public static void fillMachine(StorageMachineBlockEntity machine, List<String> warnings, ItemStack... inputs) {
        // The handler caps each insert; a generator accepts none and leaves at once.
        for (int i = 0; i < 1_000; i++) {
            try (Transaction transaction = Transaction.openRoot()) {
                int moved = machine.energyHandler().insert(Integer.MAX_VALUE, transaction);
                transaction.commit();
                if (moved == 0) {
                    break;
                }
            }
        }
        for (ItemStack input : inputs) {
            try (Transaction transaction = Transaction.openRoot()) {
                int moved = ResourceHandlerUtil.insertStacking(machine.items(), ItemResource.of(input),
                        input.getCount(), transaction);
                transaction.commit();
                if (moved < input.getCount()) {
                    warnings.add(machine.getBlockState().getBlock().getName().getString() + " took " + moved + " of "
                            + input);
                }
            }
        }
    }

    /** Completes every research node for the player's team; a node waits until its prerequisites are done. */
    public static void completeResearch(ServerPlayer player) {
        var server = player.serverLevel().getServer();
        ResearchState team = StorageResearch.team(player);
        StorageResearch.bulk(team, () -> {
            boolean progress = true;
            while (progress) {
                progress = false;
                for (ResearchTree.Entry entry : StorageResearch.tree(server).entries()) {
                    if (Research.isComplete(team, entry)) {
                        continue;
                    }
                    if (team.tokens() <= 0) {
                        Research.addToken(team);
                    }
                    if (Research.useToken(team, entry.id()) == Research.Result.DONE) {
                        progress = true;
                    }
                }
            }
        });
    }

    public static ItemStack bound(Item item, GlobalPos link) {
        ItemStack stack = new ItemStack(item);
        stack.set(ModDataComponents.WIRELESS_LINK.get(), link);
        return stack;
    }

    /** Two oak planks to four sticks for any Crafter, as the crafting stations' Recipe Book holds it. */
    public static final Recipe STICKS = new Recipe(UUID.nameUUIDFromBytes("showcase sticks".getBytes(UTF_8)),
            Recipe.Mode.CRAFTING,
            List.of(new PatternInput(new PatternIngredient.Exact(StorageKeys.of(ItemKey.of(Items.OAK_PLANKS))), 2,
                    Optional.empty(), false)),
            List.of(StorageKeys.of(ItemKey.of(Items.OAK_PLANKS))),
            List.of(new PatternOutput(StorageKeys.of(ItemKey.of(Items.STICK)), 4, 1f)),
            Optional.of(ResourceLocation.withDefaultNamespace("crafting")),
            Optional.of(ResourceLocation.withDefaultNamespace("stick")), WorkerType.crafter(), 0, true,
            Recipe.Source.MANUAL, Recipe.Substitutes.NONE, Map.of());

    /** A cell of {@code casing} for {@code type} with as many memory modules of the casing's own tier as fit. */
    public static ItemStack cell(CellCasing casing, ResourceLocation type) {
        StorageCellItem item = CellContent.cellItem(casing);
        Item module = switch (casing) {
            case SMALL, PORTABLE -> CellContent.MEMORY_MODULE_1.get();
            case MEDIUM -> CellContent.MEMORY_MODULE_2.get();
            case LARGE -> CellContent.MEMORY_MODULE_3.get();
            case BULK -> CellContent.MEMORY_MODULE_4.get();
        };
        ItemStack stack = new ItemStack(item);
        stack.set(ModDataComponents.CELL.get(), CellData.of(type, Collections.nCopies(casing.memorySlots(), module)));
        return stack;
    }
}
