package dev.silencebound.maxtech.storage.crafting.share;

import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.book.RecipeChecks;
import dev.silencebound.maxtech.storage.crafting.book.RecipeSelection;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkAccess;
import java.util.List;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Copy and import at a library core (batch D decisions 9 to 11): "Copy selected" writes the player's selected manual
 * and recorded recipes of the core's book onto recipe data, replacing what it held; "Import" adds the item's recipes to
 * the book with their ids, switches and priorities, skips those the book already holds (same id) and those the editor
 * would refuse here (a table recipe this world's recipes do not craft), and stops at a full book. Both need craft
 * access to the core's network and a working library. Server thread.
 */
public final class RecipeShare {
    /** How a copy or import ended; the menu sends its {@link #id()}, read back with {@link #byId}. */
    public enum Outcome {
        /** Nothing done yet; the menu's starting value. */
        NONE, COPIED, IMPORTED,
        /** Import stopped at a full book after taking some or none. */
        FULL, NO_ITEM, NOTHING_SELECTED, TOO_MANY, EMPTY_ITEM, DENIED, NO_LIBRARY;

        private static final Outcome[] VALUES = values();

        /** A small number for the menu's data slot; not saved. */
        public int id() {
            for (int i = 0; i < VALUES.length; i++) {
                if (VALUES[i] == this) {
                    return i;
                }
            }
            return 0;
        }

        /** The outcome of {@code id}, or {@link #NONE}. */
        public static Outcome byId(int id) {
            return id >= 0 && id < VALUES.length ? VALUES[id] : NONE;
        }
    }

    /**
     * What a copy or import did.
     *
     * @param outcome
     *            how it ended
     * @param count
     *            recipes copied or imported
     * @param skipped
     *            recipes an import left out (held already or refused here)
     * @param left
     *            recipes a full book left untried
     */
    public record Result(Outcome outcome, int count, int skipped, int left) {
        static Result of(Outcome outcome) {
            return new Result(outcome, 0, 0, 0);
        }
    }

    private RecipeShare() {
    }

    /** Whether {@code player} may copy and import at {@code core}: craft access to its network. */
    public static boolean allowed(Player player, LibraryCoreBlockEntity core) {
        return NetworkAccess.level(player, core).atLeast(AccessLevel.CRAFT);
    }

    /**
     * Whether {@code core}'s book can be read and changed: its library formed, without a second core on its shelves.
     */
    private static boolean working(LibraryCoreBlockEntity core) {
        return !core.isRemoved() && core.formed() && !core.conflict();
    }

    /** The recipes of {@code core}'s book that {@code player} selected. */
    public static List<Recipe> selected(Player player, LibraryCoreBlockEntity core) {
        if (!working(core)) {
            return List.of();
        }
        return RecipeSelection.recipes(player.getUUID(), core.libraryId(), core.book());
    }

    /** Writes {@code player}'s selected recipes of {@code core}'s book onto {@code stack}, replacing what it held. */
    public static Result copy(Player player, LibraryCoreBlockEntity core, ItemStack stack) {
        if (!allowed(player, core)) {
            return Result.of(Outcome.DENIED);
        }
        if (!working(core)) {
            return Result.of(Outcome.NO_LIBRARY);
        }
        if (!(stack.getItem() instanceof RecipeDataItem)) {
            return Result.of(Outcome.NO_ITEM);
        }
        List<Recipe> recipes = selected(player, core);
        if (recipes.isEmpty()) {
            return Result.of(Outcome.NOTHING_SELECTED);
        }
        if (recipes.size() > RecipeData.MAX_RECIPES) {
            return new Result(Outcome.TOO_MANY, recipes.size(), 0, 0);
        }
        RecipeDataItem.write(stack, new RecipeData(recipes));
        return new Result(Outcome.COPIED, recipes.size(), 0, 0);
    }

    /** Adds {@code stack}'s recipes to {@code core}'s book; see the class comment. The item keeps its recipes. */
    public static Result importInto(Player player, LibraryCoreBlockEntity core, ItemStack stack) {
        if (!allowed(player, core)) {
            return Result.of(Outcome.DENIED);
        }
        if (!working(core)) {
            return Result.of(Outcome.NO_LIBRARY);
        }
        if (!(stack.getItem() instanceof RecipeDataItem)) {
            return Result.of(Outcome.NO_ITEM);
        }
        RecipeData data = RecipeDataItem.data(stack);
        if (data.isEmpty()) {
            return Result.of(Outcome.EMPTY_ITEM);
        }
        Level level = core.getLevel();
        if (level == null) {
            return Result.of(Outcome.NO_LIBRARY);
        }
        int added = 0;
        int skipped = 0;
        for (Recipe recipe : data.recipes()) {
            if (core.book().get(recipe.id()).isPresent() || RecipeChecks.problem(level, recipe) != null) {
                skipped++;
                continue;
            }
            switch (core.add(recipe)) {
                case ADDED -> added++;
                case DUPLICATE -> skipped++;
                case FULL -> {
                    return new Result(Outcome.FULL, added, skipped, data.size() - added - skipped);
                }
            }
        }
        return new Result(Outcome.IMPORTED, added, skipped, 0);
    }

    /** How many of {@code data}'s recipes {@code book} holds already (same id). */
    public static int held(RecipeData data, RecipeBook book) {
        int held = 0;
        for (Recipe recipe : data.recipes()) {
            if (book.get(recipe.id()).isPresent()) {
                held++;
            }
        }
        return held;
    }
}
