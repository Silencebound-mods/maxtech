package dev.silencebound.maxtech.storage.crafting.library;

import dev.silencebound.maxtech.lib.api.multiblock.ConflictRule;
import dev.silencebound.maxtech.lib.api.multiblock.CoreMode;
import dev.silencebound.maxtech.lib.api.multiblock.FreeForm;
import dev.silencebound.maxtech.lib.api.multiblock.MemberRole;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblock;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockLogic;
import dev.silencebound.maxtech.lib.api.multiblock.MultiblockType;
import dev.silencebound.maxtech.lib.api.multiblock.Multiblocks;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.network.NetworkService;
import dev.silencebound.maxtech.storage.network.NetworkState;
import it.unimi.dsi.fastutil.longs.LongList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The Recipe Library multiblock on Lib's {@code lib.api.multiblock}: a designated {@link LibraryCoreBlock core} with
 * {@link LibraryShelfBlock shelves} joined over faces in any shape. Two cores reaching the same shelves both stop
 * working until one goes ({@link ConflictRule#NONE_WORK}). Every change marks the core's {@link LibraryState} dirty, so
 * its capacity is worked out again at the next read; nothing ticks. One library serves a network ({@link #inCharge}).
 */
public final class RecipeLibraries {
    /** The library's multiblock type, with connected textures. */
    public static final MultiblockType<LibraryState> TYPE = FreeForm
            .<LibraryState>builder(MaxtechStorage.id("recipe_library"),
                    state -> state.is(LibraryContent.CORE.get())
                            ? MemberRole.CORE
                            : state.is(LibraryContent.SHELF.get()) ? MemberRole.MEMBER : MemberRole.NONE)
            .core(CoreMode.DESIGNATED).conflict(ConflictRule.NONE_WORK).saveState(LibraryState.CODEC).logic(new Logic())
            .connectedTextures().build(LibraryState::new);

    private RecipeLibraries() {
    }

    /**
     * The library core serving {@code network}'s Recipe Book: of the library cores on it the one that joined first
     * (join order, then position, as the network orders devices); null without one. The others do nothing for the
     * network. Server thread; reads the network's own service list, no search.
     */
    public static @Nullable LibraryCoreBlockEntity inCharge(NetworkState network) {
        List<NetworkDevice> devices = network.serviceDevices(NetworkService.RECIPE_LIBRARY);
        LibraryCoreBlockEntity best = null;
        for (int i = 0; i < devices.size(); i++) {
            if (devices.get(i) instanceof LibraryCoreBlockEntity core && !core.isRemoved()
                    && (best == null || before(core, best))) {
                best = core;
            }
        }
        return best;
    }

    /**
     * The book of the library serving {@code network} ({@link #inCharge}), if it has one: null without a library core,
     * while two cores reach the same shelves (neither works) and before the book's first recipe. Server thread; no
     * search, the book is looked up by the core's id.
     */
    public static @Nullable RecipeBook servedBook(NetworkState network) {
        LibraryCoreBlockEntity core = inCharge(network);
        if (core == null || core.conflict() || !(core.getLevel() instanceof ServerLevel server)) {
            return null;
        }
        return RecipeBooks.existing(server.getServer(), core.libraryId()).orElse(null);
    }

    private static boolean before(LibraryCoreBlockEntity a, LibraryCoreBlockEntity b) {
        long seqA = seq(a);
        long seqB = seq(b);
        return seqA != seqB ? seqA < seqB : a.nodePos() < b.nodePos();
    }

    /** A device's join number; one never numbered sorts last. */
    private static long seq(LibraryCoreBlockEntity core) {
        long seq = core.deviceLink().joinSeq();
        return seq > 0 ? seq : Long.MAX_VALUE;
    }

    /**
     * The shelf at {@code pos} gained or lost memory: its library, if any, counts again at the next read. Server
     * thread.
     */
    static void shelfChanged(Level level, BlockPos pos) {
        if (!level.isClientSide()) {
            Multiblocks.find(TYPE, level, pos).ifPresent(multiblock -> multiblock.state().markDirty());
        }
    }

    /** Marks the state dirty on every change Lib reports. */
    private static final class Logic implements MultiblockLogic<LibraryState> {
        @Override
        public void formed(Multiblock<LibraryState> multiblock) {
            multiblock.state().markDirty();
        }

        @Override
        public void changed(Multiblock<LibraryState> multiblock, LongList added, LongList removed) {
            multiblock.state().markDirty();
        }

        @Override
        public void split(Multiblock<LibraryState> original, List<Multiblock<LibraryState>> parts) {
            original.state().markDirty();
            for (int i = 0; i < parts.size(); i++) {
                parts.get(i).state().markDirty();
            }
        }

        @Override
        public void unformed(Multiblock<LibraryState> multiblock) {
            multiblock.state().markDirty();
        }

        @Override
        public void limitChanged(Multiblock<LibraryState> multiblock, int oldLimit) {
            multiblock.state().markDirty();
        }
    }
}
