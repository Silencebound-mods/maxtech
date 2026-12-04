package dev.silencebound.maxtech.storage.crafting.library;

import dev.silencebound.maxtech.lib.api.info.BlockInfoRequest;
import dev.silencebound.maxtech.lib.api.info.BlockInfoSink;
import dev.silencebound.maxtech.lib.api.info.InfoFormat;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockCore;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.lib.api.save.SaveViews;
import dev.silencebound.maxtech.lib.shim.misc.ComponentInputs;
import dev.silencebound.maxtech.lib.shim.saving.PortSaving;
import dev.silencebound.maxtech.lib.shim.saving.TagValueOutput;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.hooks.CraftingHooks;
import dev.silencebound.maxtech.storage.network.ChannelFree;
import dev.silencebound.maxtech.storage.network.NetworkService;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.ServiceDevice;
import dev.silencebound.maxtech.storage.network.StorageDeviceBlockEntity;
import dev.silencebound.maxtech.storage.registry.ModDataComponents;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A Recipe Library core (recipe book PR 3): a storage device holding no channel that gives its network the Recipe Book
 * ({@link NetworkService#RECIPE_LIBRARY}) and holds the library multiblock ({@link RecipeLibraries#TYPE}) through Lib.
 * The book lives in {@link RecipeBooks} under the core's library id, which travels in the core's item, so breaking the
 * core keeps every recipe. Its capacity is the recipe memory on the formed library's shelves; adds over it are refused,
 * while a book left over its capacity by a broken shelf keeps every recipe and takes no new one until it fits again. A
 * second core on a network the library of another core already serves does nothing for it. Never ticks.
 */
public final class LibraryCoreBlockEntity extends StorageDeviceBlockEntity implements ServiceDevice, ChannelFree {
    private static final String LIBRARY = "library";

    private final MultiblockCore<LibraryState> core = Multiblocks.newCore(RecipeLibraries.TYPE);
    private @Nullable UUID libraryId;

    public LibraryCoreBlockEntity(BlockPos pos, BlockState state) {
        super(LibraryContent.CORE_BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    public Role role() {
        return Role.OTHER;
    }

    @Override
    public NetworkService service() {
        return NetworkService.RECIPE_LIBRARY;
    }

    /** The id of this library's book; given on the server the first time it is asked for. */
    public UUID libraryId() {
        UUID id = libraryId;
        if (id == null) {
            id = UUID.randomUUID();
            libraryId = id;
            setChanged();
        }
        return id;
    }

    /** The library multiblock while this core's chunk is loaded on the server; empty otherwise. */
    public Optional<Multiblock<LibraryState>> multiblock() {
        return core.multiblock();
    }

    /** Whether the library works: its multiblock formed, with no other core reaching its shelves. */
    public boolean formed() {
        Multiblock<LibraryState> multiblock = core.multiblock().orElse(null);
        return multiblock != null && multiblock.formed();
    }

    /** Whether another library core reaches this one's shelves, so neither works. */
    public boolean conflict() {
        Multiblock<LibraryState> multiblock = core.multiblock().orElse(null);
        return multiblock != null && multiblock.conflict();
    }

    /** The library's state, counted again first if something changed; null while it has no working multiblock. */
    private @Nullable LibraryState state() {
        Multiblock<LibraryState> multiblock = core.multiblock().orElse(null);
        if (multiblock == null || !multiblock.formed() || !(level instanceof ServerLevel server)) {
            return null;
        }
        LibraryState state = multiblock.state();
        if (state.dirty()) {
            refresh(server, multiblock, state);
        }
        return state;
    }

    /**
     * Reads the memory of every active shelf whose chunk is loaded; shelves in unloaded chunks keep what they held when
     * last read. Runs after an event marked the state dirty only.
     */
    private static void refresh(ServerLevel server, Multiblock<LibraryState> multiblock, LibraryState state) {
        Long2IntOpenHashMap read = new Long2IntOpenHashMap();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        long corePos = multiblock.core();
        LongIterator members = multiblock.members().iterator();
        while (members.hasNext()) {
            long pos = members.nextLong();
            if (pos == corePos) {
                continue;
            }
            cursor.set(pos);
            if (!server.isLoaded(cursor)) {
                if (state.shelves.containsKey(pos)) {
                    read.put(pos, state.shelves.get(pos));
                }
            } else if (server.getBlockEntity(cursor) instanceof LibraryShelfBlockEntity shelf) {
                read.put(pos, shelf.packedMemory());
            }
        }
        state.refreshed(read);
    }

    /** Recipes the book may hold: the recipe memory on the shelves; 0 while the library does not work. */
    public int capacity() {
        LibraryState state = state();
        return state == null ? 0 : state.capacity();
    }

    /** Shelves counted, as of the last read; 0 while the library does not work. */
    public int shelves() {
        LibraryState state = state();
        return state == null ? 0 : state.shelfCount();
    }

    /** Recipe memory on the shelves, as of the last read; 0 while the library does not work. */
    public int memories() {
        LibraryState state = state();
        return state == null ? 0 : state.memories();
    }

    /** Recipe memory of {@code tier} (1 to {@link RecipeMemoryItem#TIERS}) on the shelves, as of the last read. */
    public int memories(int tier) {
        LibraryState state = state();
        return state == null ? 0 : state.count(tier);
    }

    /** This library's book. Server only. */
    public RecipeBook book() {
        return RecipeBooks.book(serverLevel().getServer(), libraryId());
    }

    private ServerLevel serverLevel() {
        if (!(level instanceof ServerLevel server)) {
            throw new IllegalStateException("The Recipe Book is on the server only");
        }
        return server;
    }

    /** Whether the book holds more recipes than the library's capacity, so it takes no new ones. Server only. */
    public boolean overCapacity() {
        return book().size() > capacity();
    }

    /**
     * Whether this core serves its network's book: it is on a network and the first library core there. False off a
     * network, and for a second core.
     */
    public boolean inCharge() {
        NetworkState network = network();
        return network != null && RecipeLibraries.inCharge(network) == this;
    }

    /** Whether this core is on a network another library core serves. */
    public boolean standby() {
        NetworkState network = network();
        return network != null && RecipeLibraries.inCharge(network) != this;
    }

    /**
     * Adds {@code recipe} to the book unless the id is taken, the book holds its capacity or more, or a script refuses
     * it ({@link CraftingHooks}). Server only.
     */
    public RecipeBook.AddResult add(Recipe recipe) {
        RecipeBook book = book();
        RecipeBook.AddResult check = book.check(recipe, capacity());
        if (check != RecipeBook.AddResult.ADDED) {
            return check;
        }
        if (!CraftingHooks.bookChanging(serverLevel(), libraryId(), CraftingHooks.BookChange.ADDED, recipe,
                network())) {
            return RecipeBook.AddResult.REFUSED;
        }
        return book.add(recipe, capacity());
    }

    /**
     * Replaces the book's recipe of {@code recipe}'s id; false when there is none, it does not fit, or a script refuses
     * the change. Server only.
     */
    public boolean update(Recipe recipe) {
        RecipeBook book = book();
        Recipe held = book.get(recipe.id()).orElse(null);
        if (held == null || !RecipeBook.fits(recipe)) {
            return false;
        }
        CraftingHooks.BookChange change = held.enabled() == recipe.enabled()
                ? CraftingHooks.BookChange.EDITED
                : recipe.enabled() ? CraftingHooks.BookChange.ENABLED : CraftingHooks.BookChange.DISABLED;
        return CraftingHooks.bookChanging(serverLevel(), libraryId(), change, recipe, network()) && book.update(recipe);
    }

    /** Removes the recipe {@code id} from the book; false when there is none or a script refuses. Server only. */
    public boolean remove(UUID id) {
        RecipeBook book = book();
        Recipe held = book.get(id).orElse(null);
        return held != null && CraftingHooks.bookChanging(serverLevel(), libraryId(), CraftingHooks.BookChange.REMOVED,
                held, network()) && book.remove(id);
    }

    /**
     * Whether taking memory worth {@code recipes} off the shelf at {@code shelf} would leave the book over its
     * capacity: refused then. A shelf that adds nothing to a working library (or none) is never refused.
     */
    boolean refusesTaking(long shelf, int recipes) {
        LibraryState state = state();
        if (state == null || recipes <= 0 || !state.shelves.containsKey(shelf)) {
            return false;
        }
        return book().size() > state.capacity() - recipes;
    }

    /** The line on what the library does, for the glance and a click on the core. */
    public Component statusLine() {
        if (standby()) {
            return Component.translatable(LibraryContent.INFO_STANDBY);
        }
        if (conflict()) {
            return Component.translatable(LibraryContent.INFO_CONFLICT);
        }
        int size = book().size();
        int capacity = capacity();
        if (size > capacity) {
            return Component.translatable(LibraryContent.INFO_OVER, InfoFormat.number(size),
                    InfoFormat.number(capacity));
        }
        return Component.translatable(LibraryContent.INFO_BOOK, InfoFormat.number(size), InfoFormat.number(capacity));
    }

    @Override
    public void addGlance(BlockInfoRequest request, BlockInfoSink sink) {
        if (level instanceof ServerLevel) {
            sink.line(statusLine());
        }
    }

    @Override
    public void addDetails(BlockInfoRequest request, BlockInfoSink sink) {
        if (level instanceof ServerLevel && !standby() && !conflict()) {
            sink.line(Component.translatable(LibraryContent.INFO_SHELVES, InfoFormat.number(shelves()),
                    InfoFormat.number(memories())));
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null) {
            core.onLoad(level, worldPosition);
            if (!level.isClientSide()) {
                libraryId();
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        core.onChunkUnloaded();
        super.onChunkUnloaded();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        ValueOutput output = TagValueOutput.wrap(PortSaving.reporter(this), registries, tag);
        super.saveAdditional(tag, registries);
        UUID id = libraryId;
        if (id != null) {
            output.store(LIBRARY, UUIDUtil.CODEC, id);
        }
        core.save(SaveViews.output(output));
    }

    @Override
    protected void loadSaved(ValueInput input) {
        super.loadSaved(input);
        input.read(LIBRARY, UUIDUtil.CODEC).ifPresent(id -> libraryId = id);
        core.load(SaveViews.input(input));
    }

    /** The library id travels in the core's item, so the book comes back with the core. */
    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        UUID id = libraryId;
        if (id != null) {
            components.set(ModDataComponents.RECIPE_LIBRARY.get(), id);
        }
    }

    @Override
    protected void applyImplicitComponents(BlockEntity.DataComponentInput portInput) {
        DataComponentHolder components = ComponentInputs.holder(portInput::get);
        super.applyImplicitComponents(portInput);
        UUID id = components.get(ModDataComponents.RECIPE_LIBRARY.get());
        if (id != null) {
            libraryId = id;
            setChanged();
        }
    }
}
