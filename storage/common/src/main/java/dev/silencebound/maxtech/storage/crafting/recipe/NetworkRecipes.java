package dev.silencebound.maxtech.storage.crafting.recipe;

import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.api.crafting.Worker;
import dev.silencebound.maxtech.storage.crafting.library.RecipeBook;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * The recipes one storage network plans with (recipe book design, "Planner changes"; replaces {@code NetworkPatterns}
 * once providers go): its Recipe Book, the workers registered on it, and the {@link RecipeIndex} built from both.
 * Nothing is copied per plan: the index is built again only after the book, the workers or the links changed (the
 * book's {@link RecipeBook#version() version}, a worker registration, another library taking over), and the planner
 * takes it as it is. Like the network it belongs to it is rebuilt with the network and never saved; the book is saved
 * by its library.
 *
 * <p>
 * A network that sees another through a subnet view (M7 C30) also plans with that network's book and counts its
 * workers, one level deep, as {@code NetworkPatterns} does for patterns.
 *
 * <p>
 * Server thread only; the planner gets the immutable {@link #snapshot()}.
 */
public final class NetworkRecipes {
    private final Supplier<@Nullable RecipeBook> book;
    private final ObjectArrayList<Worker> workers = new ObjectArrayList<>(0);
    private long workerGeneration;
    private Supplier<List<NetworkRecipes>> links = List::of;

    private RecipeIndex index = RecipeIndex.EMPTY;
    /** What {@link #index} was built from: the book and its version, the worker generation, and the same per link. */
    private @Nullable RecipeBook indexedBook;
    private long indexedVersion;
    private long indexedWorkers;
    private List<NetworkRecipes> indexedLinks = List.of();
    private Object[] indexedLinkBooks = new Object[0];
    private long[] indexedLinkStamps = new long[0];

    /**
     * @param book
     *            the book of the library serving the network, null without one; asked on every {@link #snapshot()}, so
     *            it must be cheap
     */
    public NetworkRecipes(Supplier<@Nullable RecipeBook> book) {
        this.book = book;
    }

    /**
     * Where the recipe registries of linked networks come from (M7 C30): the owning network's subnet views. Called once
     * by the network.
     */
    public void link(Supplier<List<NetworkRecipes>> source) {
        links = source;
    }

    /** Adds {@code worker}; nothing happens for one registered already. Its recipes plan from the next snapshot. */
    public void register(Worker worker) {
        if (!workers.contains(worker)) {
            workers.add(worker);
            workerGeneration++;
        }
    }

    /** Drops {@code worker}; nothing happens for one never registered. */
    public void unregister(Worker worker) {
        if (workers.remove(worker)) {
            workerGeneration++;
        }
    }

    /** This network's own workers, in registration order; read-only. */
    public List<Worker> workers() {
        return Collections.unmodifiableList(workers);
    }

    /**
     * The recipes the planner may use as of now, linked networks' included; the same object while nothing changed.
     * Compares the book, its version and the links; builds the index again only when one of them moved.
     */
    public RecipeIndex snapshot() {
        RecipeBook own = book.get();
        List<NetworkRecipes> linked = links.get();
        if (own != indexedBook || (own != null && own.version() != indexedVersion) || workerGeneration != indexedWorkers
                || !sameLinks(linked)) {
            rebuild(own, linked);
        }
        return index;
    }

    private void rebuild(@Nullable RecipeBook own, List<NetworkRecipes> linked) {
        List<Collection<Recipe>> books = new ObjectArrayList<>(1 + linked.size());
        List<Worker> all = new ObjectArrayList<>(workers);
        if (own != null) {
            books.add(own.recipes());
        }
        Object[] linkBooks = new Object[linked.size()];
        long[] stamps = new long[linked.size() * 2];
        for (int i = 0; i < linked.size(); i++) {
            NetworkRecipes other = linked.get(i);
            RecipeBook theirs = other.book.get();
            linkBooks[i] = theirs;
            stamps[2 * i] = theirs == null ? 0 : theirs.version();
            stamps[2 * i + 1] = other.workerGeneration;
            if (theirs != null) {
                books.add(theirs.recipes());
            }
            all.addAll(other.workers);
        }
        index = books.isEmpty() ? RecipeIndex.EMPTY : RecipeIndex.build(books, all);
        indexedBook = own;
        indexedVersion = own == null ? 0 : own.version();
        indexedWorkers = workerGeneration;
        indexedLinks = List.copyOf(linked);
        indexedLinkBooks = linkBooks;
        indexedLinkStamps = stamps;
    }

    // Registries and books are compared by identity: each belongs to one network or library.
    @SuppressWarnings("ReferenceEquality")
    private boolean sameLinks(List<NetworkRecipes> linked) {
        if (linked.size() != indexedLinks.size()) {
            return false;
        }
        for (int i = 0; i < linked.size(); i++) {
            NetworkRecipes other = linked.get(i);
            if (other != indexedLinks.get(i)) {
                return false;
            }
            RecipeBook theirs = other.book.get();
            if (theirs != indexedLinkBooks[i] || (theirs != null && theirs.version() != indexedLinkStamps[2 * i])
                    || other.workerGeneration != indexedLinkStamps[2 * i + 1]) {
                return false;
            }
        }
        return true;
    }
}
