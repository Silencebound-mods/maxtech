package dev.silencebound.maxtech.storage.crafting.book;

import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import dev.silencebound.maxtech.storage.crafting.share.RecipeData;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The recipes each player selected in the Recipe Book screen to copy onto recipe data at the library core (batch D,
 * commit 2). One selection per player, for one library: selecting in another library's book starts a new one. Only
 * manual and recorded recipes of the book are taken in; a copy reads the selection again against the core's book, so a
 * recipe deleted since is left out. Kept in memory until the server stops. Server thread.
 */
public final class RecipeSelection {
    private record Held(UUID library, ObjectOpenHashSet<UUID> ids) {
    }

    private static final Map<UUID, Held> BY_PLAYER = new HashMap<>();
    /** Counts every change, so a menu showing a count knows when to count again; compare for equality only. */
    private static long version;

    private RecipeSelection() {
    }

    static void init() {
        Platform.get().lifecycle().onServerStopped(server -> BY_PLAYER.clear());
    }

    /** Changes with every selection change of any player. */
    public static long version() {
        return version;
    }

    /** Whether {@code id} is a recipe of {@code book} that may be selected. */
    static boolean selectable(RecipeBook book, UUID id) {
        Recipe recipe = book.get(id).orElse(null);
        return recipe != null && RecipeData.copied(recipe.source());
    }

    /**
     * Selects or unselects {@code id} for {@code player} in the book {@code library}; false (nothing changed) when the
     * book holds no manual or recorded recipe of that id.
     */
    public static boolean set(UUID player, UUID library, RecipeBook book, UUID id, boolean selected) {
        if (!selectable(book, id)) {
            return false;
        }
        ObjectOpenHashSet<UUID> ids = ids(player, library);
        boolean changed = selected ? ids.add(id) : ids.remove(id);
        if (changed) {
            version++;
        }
        return changed;
    }

    private static ObjectOpenHashSet<UUID> ids(UUID player, UUID library) {
        Held held = BY_PLAYER.get(player);
        if (held == null || !held.library().equals(library)) {
            held = new Held(library, new ObjectOpenHashSet<>());
            BY_PLAYER.put(player, held);
            version++;
        }
        return held.ids();
    }

    /** Whether {@code player} selected {@code id} in the book {@code library}. */
    public static boolean selected(UUID player, UUID library, UUID id) {
        Held held = BY_PLAYER.get(player);
        return held != null && held.library().equals(library) && held.ids().contains(id);
    }

    /**
     * The recipes of {@code book} (the library {@code library}'s) that {@code player} selected, in the book's order;
     * manual and recorded ones only. Empty for another library's selection.
     */
    public static List<Recipe> recipes(UUID player, UUID library, @Nullable RecipeBook book) {
        Held held = BY_PLAYER.get(player);
        if (held == null || book == null || !held.library().equals(library) || held.ids().isEmpty()) {
            return List.of();
        }
        List<Recipe> found = new ArrayList<>(Math.min(held.ids().size(), book.size()));
        for (Recipe recipe : book.recipes()) {
            if (held.ids().contains(recipe.id()) && RecipeData.copied(recipe.source())) {
                found.add(recipe);
            }
        }
        return found;
    }

    /** Forgets every selection; for tests. */
    public static void clear() {
        BY_PLAYER.clear();
        version++;
    }
}
