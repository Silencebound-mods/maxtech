package dev.silencebound.maxtech.storage.crafting.share;

import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.book.RecipeChecks;
import dev.silencebound.maxtech.storage.crafting.book.RecipeSelection;
import dev.silencebound.maxtech.storage.crafting.library.LibraryCoreBlockEntity;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternNames;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import dev.silencebound.maxtech.storage.network.NetworkAccess;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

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
        FULL, NO_ITEM, NOTHING_SELECTED, TOO_MANY, EMPTY_ITEM, DENIED, NO_LIBRARY,
        /** The item's entry is not in this world's saved data: dropped as the oldest, or from another world. */
        NO_DATA;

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

    /**
     * Writes {@code player}'s selected recipes of {@code core}'s book into {@code stack}'s entry, replacing what it
     * held (a blank item gets a new entry), and the summary onto the item.
     */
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
        MinecraftServer server = server(core);
        if (server == null) {
            return Result.of(Outcome.NO_LIBRARY);
        }
        UUID id = RecipeDataItem.ref(stack).map(RecipeDataRef::id).orElseGet(UUID::randomUUID);
        RecipeDataStore.get(server).write(id, new RecipeData(recipes));
        RecipeDataItem.write(stack, new RecipeDataRef(id, recipes.size(), preview(recipes)));
        return new Result(Outcome.COPIED, recipes.size(), 0, 0);
    }

    /**
     * Adds the recipes of {@code stack}'s entry to {@code core}'s book; see the class comment. The entry stays as it
     * is; {@link Outcome#NO_DATA} when this world does not hold it.
     */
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
        Optional<RecipeDataRef> ref = RecipeDataItem.ref(stack);
        Level level = core.getLevel();
        MinecraftServer server = server(core);
        if (ref.isEmpty()) {
            return Result.of(Outcome.EMPTY_ITEM);
        }
        if (level == null || server == null) {
            return Result.of(Outcome.NO_LIBRARY);
        }
        Optional<RecipeData> entry = RecipeDataStore.get(server).use(ref.get().id());
        if (entry.isEmpty()) {
            return Result.of(Outcome.NO_DATA);
        }
        RecipeData data = entry.get();
        if (data.isEmpty()) {
            return Result.of(Outcome.EMPTY_ITEM);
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
                case DUPLICATE, TOO_LARGE, REFUSED -> skipped++;
                case FULL -> {
                    return new Result(Outcome.FULL, added, skipped, data.size() - added - skipped);
                }
            }
        }
        return new Result(Outcome.IMPORTED, added, skipped, 0);
    }

    /**
     * The recipes {@code stack} stands for in {@code core}'s world, without counting its entry as used; empty for a
     * blank item, and for one whose entry is missing ({@link #noData}).
     */
    public static Optional<RecipeData> entry(LibraryCoreBlockEntity core, ItemStack stack) {
        Optional<RecipeDataRef> ref = RecipeDataItem.ref(stack);
        MinecraftServer server = server(core);
        if (ref.isEmpty() || server == null) {
            return Optional.empty();
        }
        return RecipeDataStore.get(server).peek(ref.get().id());
    }

    private static @Nullable MinecraftServer server(LibraryCoreBlockEntity core) {
        Level level = core.getLevel();
        return level == null ? null : level.getServer();
    }

    /** Whether {@code stack} carries an entry id that {@code core}'s world does not hold. */
    public static boolean noData(LibraryCoreBlockEntity core, ItemStack stack) {
        return RecipeDataItem.ref(stack).isPresent() && entry(core, stack).isEmpty();
    }

    /** The main output names of the first few of {@code recipes}, for the item's tooltip. */
    private static List<Component> preview(List<Recipe> recipes) {
        List<Component> names = new ArrayList<>(RecipeDataRef.PREVIEW);
        for (Recipe recipe : recipes) {
            if (names.size() == RecipeDataRef.PREVIEW) {
                break;
            }
            if (!recipe.outputs().isEmpty()) {
                names.add(PatternNames.name(recipe.outputs().getFirst().key()));
            }
        }
        return names;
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
