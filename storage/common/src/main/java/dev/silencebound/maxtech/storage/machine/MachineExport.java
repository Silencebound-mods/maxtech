package dev.silencebound.maxtech.storage.machine;

import dev.silencebound.maxtech.lib.api.recipe.ItemInput;
import dev.silencebound.maxtech.lib.api.security.OwnerSecurity;
import dev.silencebound.maxtech.lib.conduit.ConduitBlockEntity;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.detect.DetectReason;
import dev.silencebound.maxtech.storage.crafting.detect.DetectedRecipe;
import dev.silencebound.maxtech.storage.crafting.detect.GameRecipeReaders;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.library.RecipeLibraries;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.part.CablePart;
import dev.silencebound.maxtech.storage.part.CableParts;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/**
 * The export button of Storage's processing machines (M7 C20): adds the machine's recipe, the one it has selected by
 * its slots or the last it ran, to the Recipe Book of every network the machine touches, as the enabled detected recipe
 * auto-detect lists for this machine ({@link GameRecipeReaders#machine}): the same book id, so exporting a recipe that
 * is enabled already changes nothing. Catalysts (an input the recipe does not consume, the lithograph's mask) come back
 * and chance outputs keep their chance.
 *
 * <p>
 * Access: the player needs the craft access level on every network the machine touches (an interface or port block, or
 * a part on a cable, on any side); a machine on no network needs the owner's permission, as for any Storage device, and
 * has no book to export into. Server thread.
 */
public final class MachineExport {
    /** What an export did. */
    public enum Result {
        /** The recipe went into at least one book. */
        EXPORTED,
        /** Every book the machine reaches holds the recipe already. */
        ALREADY, NO_RECIPE,
        /** No network the machine touches has a working Recipe Library. */
        NO_LIBRARY,
        /** Every book that lacks the recipe is full. */
        FULL, DENIED,
        /** The recipe makes more outputs than a book recipe holds. */
        TOO_MANY_OUTPUTS
    }

    private MachineExport() {
    }

    /** Adds {@code machine}'s recipe to the books of the networks it touches; see the class comment. */
    public static Result export(ServerPlayer player, ProcessingMachineBlockEntity machine) {
        if (!allowed(player, machine)) {
            return Result.DENIED;
        }
        RecipeHolder<StorageMachineRecipe> holder = machine.exportRecipe();
        Recipe recipe = holder == null || !(machine.getLevel() instanceof ServerLevel level)
                ? null
                : recipe(holder, level, BuiltInRegistries.BLOCK.getKey(machine.getBlockState().getBlock()));
        if (recipe == null) {
            return holder != null && machine.getLevel() instanceof ServerLevel level && tooManyOutputs(holder, level)
                    ? Result.TOO_MANY_OUTPUTS
                    : Result.NO_RECIPE;
        }
        boolean library = false;
        boolean full = false;
        boolean added = false;
        for (NetworkState network : networks(machine)) {
            LibraryCoreBlockEntity core = RecipeLibraries.inCharge(network);
            if (core == null || core.conflict() || !core.formed()) {
                continue;
            }
            library = true;
            RecipeBook.AddResult result = core.add(recipe);
            added |= result == RecipeBook.AddResult.ADDED;
            full |= result == RecipeBook.AddResult.FULL;
        }
        if (added) {
            return Result.EXPORTED;
        }
        return !library ? Result.NO_LIBRARY : full ? Result.FULL : Result.ALREADY;
    }

    /**
     * The book recipe of {@code holder}'s recipe run by the machine block {@code block}; null when an input matches no
     * item or it has nothing a recipe can hold.
     */
    public static @Nullable Recipe recipe(RecipeHolder<StorageMachineRecipe> holder, ServerLevel level,
            ResourceLocation block) {
        for (ItemInput input : holder.value().inputs()) {
            if (input.ingredient().hasNoItems()) {
                // An ingredient that matches no item (an empty tag) cannot be planned.
                return null;
            }
        }
        DetectedRecipe detected = GameRecipeReaders.machine(holder, level);
        if (detected == null) {
            return null;
        }
        Optional<Recipe> recipe = detected.toRecipe(detected.worker(block));
        return recipe.orElse(null);
    }

    private static boolean tooManyOutputs(RecipeHolder<StorageMachineRecipe> holder, ServerLevel level) {
        DetectedRecipe detected = GameRecipeReaders.machine(holder, level);
        return detected != null && detected.blocked() == DetectReason.TOO_MANY_OUTPUTS;
    }

    /** Whether {@code player} may export from {@code machine}; see the class comment. Server thread. */
    public static boolean allowed(Player player, StorageMachineBlockEntity machine) {
        List<NetworkState> networks = networks(machine);
        if (networks.isEmpty()) {
            return OwnerSecurity.canAccess(player, machine.ownerRecord());
        }
        for (NetworkState network : networks) {
            if (!network.accessLevel(player).atLeast(AccessLevel.CRAFT)) {
                return false;
            }
        }
        return true;
    }

    /** The networks of the devices touching {@code machine}: network devices on its sides and parts facing it. */
    static List<NetworkState> networks(StorageMachineBlockEntity machine) {
        List<NetworkState> found = new ArrayList<>(2);
        Level level = machine.getLevel();
        if (level == null) {
            return found;
        }
        BlockPos pos = machine.getBlockPos();
        for (Direction side : Direction.values()) {
            BlockPos at = pos.relative(side);
            if (!level.isLoaded(at)) {
                continue;
            }
            BlockEntity entity = level.getBlockEntity(at);
            if (entity instanceof NetworkDevice device) {
                add(found, device);
            } else if (entity instanceof ConduitBlockEntity conduit
                    && conduit.conduit().state() instanceof CableParts parts) {
                CablePart part = parts.part(side.getOpposite());
                if (part != null) {
                    add(found, part);
                }
            }
        }
        return found;
    }

    @SuppressWarnings("ReferenceEquality") // networks are compared by identity
    private static void add(List<NetworkState> found, NetworkDevice device) {
        NetworkState network = device.deviceLink().network();
        if (network != null) {
            for (NetworkState known : found) {
                if (known == network) {
                    return;
                }
            }
            found.add(network);
        }
    }
}
