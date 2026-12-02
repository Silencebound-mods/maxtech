package dev.silencebound.maxtech.storage.neoforge.gametest;

import dev.silencebound.maxtech.lib.shim.gametest.GameTestHelpers;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.library.LibraryContent;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.LibraryShelfBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.library.RecipeLibraries;
import dev.silencebound.maxtech.storage.iface.InterfaceBlockEntity;
import dev.silencebound.maxtech.storage.network.NetworkState;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * Stands in for the pattern provider of the tests written before the Recipe Book: an interface block where the provider
 * stood, working the machine it faced, and its patterns as book recipes for that machine block. Once the interface is
 * on a network the recipes go into the book of the network's library; a network without one gets a library built above
 * the interface (a core and a shelf with recipe memory). Tests wait for the recipes with
 * {@code network.recipes().isCraftable(key)} as they waited for the patterns.
 */
@EventBusSubscriber(modid = MaxtechStorage.MOD_ID)
final class BookFeeds {
    /** An interface whose patterns still have to reach the book. */
    private record Feed(InterfaceBlockEntity iface, Direction facing, List<CraftingPattern> patterns) {
    }

    private static final List<Feed> PENDING = new ArrayList<>();

    private BookFeeds() {
    }

    /**
     * Places an interface at {@code pos} and has {@code patterns} put into its network's book as recipes for the block
     * on its {@code facing} side (read once the interface is on a network, so the machine may be placed after).
     */
    static InterfaceBlockEntity provider(GameTestHelper helper, BlockPos pos, Direction facing,
            List<CraftingPattern> patterns) {
        InterfaceBlockEntity iface = BookCrafting.iface(helper, pos);
        PENDING.add(new Feed(iface, facing, List.copyOf(patterns)));
        return iface;
    }

    /** The book recipe {@code pattern} becomes for the block on {@code facing} of {@code iface}. */
    static Recipe recipe(InterfaceBlockEntity iface, Direction facing, CraftingPattern pattern) {
        ServerLevel level = (ServerLevel) Objects.requireNonNull(iface.getLevel());
        Block machine = level.getBlockState(iface.getBlockPos().relative(facing)).getBlock();
        return BookCrafting.machineRecipe(pattern, machine);
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        for (Iterator<Feed> it = PENDING.iterator(); it.hasNext();) {
            Feed feed = it.next();
            if (feed.iface().isRemoved()) {
                it.remove();
            } else if (feed(feed)) {
                it.remove();
            }
        }
    }

    /** One try at putting {@code feed}'s recipes into the book; true once they are in. */
    private static boolean feed(Feed feed) {
        NetworkState network = feed.iface().network();
        if (network == null || !(feed.iface().getLevel() instanceof ServerLevel level)) {
            return false;
        }
        LibraryCoreBlockEntity core = RecipeLibraries.inCharge(network);
        if (core == null) {
            library(level, feed.iface().getBlockPos());
            return false;
        }
        if (!core.formed() || core.conflict()) {
            return false;
        }
        if (core.capacity() == 0) {
            return false;
        }
        for (CraftingPattern pattern : feed.patterns()) {
            if (core.add(recipe(feed.iface(), feed.facing(), pattern)) == RecipeBook.AddResult.FULL) {
                return false;
            }
        }
        return true;
    }

    /**
     * Builds a library beside {@code pos}: a core on the first side where it and a shelf one further out are free, the
     * shelf holding recipe memory; returns the core's position, or null when no side is free.
     */
    static @Nullable BlockPos library(ServerLevel level, BlockPos pos) {
        for (Direction side : new Direction[]{Direction.UP, Direction.DOWN, Direction.NORTH, Direction.SOUTH,
                Direction.WEST, Direction.EAST}) {
            BlockPos at = pos.relative(side);
            BlockPos shelfAt = at.relative(side);
            if (level.getBlockState(at).isAir() && level.getBlockState(shelfAt).isAir()) {
                level.setBlockAndUpdate(at, LibraryContent.CORE.get().defaultBlockState());
                level.setBlockAndUpdate(shelfAt, LibraryContent.SHELF.get().defaultBlockState());
                if (level.getBlockEntity(shelfAt) instanceof LibraryShelfBlockEntity shelf) {
                    shelf.insert(new ItemStack(LibraryContent.MEMORY_4.get()));
                }
                return at;
            }
        }
        return null;
    }

    /** {@link GameTestHelpers} is the tests' way to the block entity; kept for callers placing by hand. */
    static InterfaceBlockEntity at(GameTestHelper helper, BlockPos pos) {
        return GameTestHelpers.getBlockEntity(helper, pos, InterfaceBlockEntity.class);
    }
}
