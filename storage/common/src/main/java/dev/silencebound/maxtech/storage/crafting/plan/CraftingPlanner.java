package dev.silencebound.maxtech.storage.crafting.plan;

import dev.silencebound.maxtech.lib.api.resource.FluidKey;
import dev.silencebound.maxtech.lib.api.resource.ItemKey;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.api.resource.ResourceTypes;
import dev.silencebound.maxtech.lib.concurrent.BackgroundJob;
import dev.silencebound.maxtech.lib.concurrent.WorkerPool;
import dev.silencebound.maxtech.lib.shim.misc.ItemStackTemplate;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.PatternIngredient;
import dev.silencebound.maxtech.storage.api.crafting.PatternInput;
import dev.silencebound.maxtech.storage.api.crafting.PatternOutput;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.crafting.pattern.NetworkPatterns;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternReturns;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternTable;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeIndex;
import dev.silencebound.maxtech.storage.network.NetworkState;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import dev.silencebound.maxtech.storage.shim.Remainders;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import org.jspecify.annotations.Nullable;

/**
 * Plans a crafting request against a storage network off the server thread (M7 C27): the server thread copies the
 * network's totals (key and amount arrays from its contents snapshot) and pattern snapshot, a {@link WorkerPool} thread
 * resolves tag inputs to the keys that match (stored keys and craftable outputs) and runs the {@link Planner}, and back
 * on the server thread the result is checked against the live totals before it is handed over. If the stock it counted
 * on is gone, it plans again, at most {@link #RETRIES} times, then hands over the last result marked stale; the job's
 * start then extracts only what the network holds. Copying the totals is linear in the number of distinct keys; that
 * runs once per request, not per tick.
 *
 * <p>
 * Routes come from the network's Recipe Book ({@code NetworkRecipes}, recipe book PR 4) and its pattern providers, by
 * priority, book recipes first at equal priority; see {@link BookRoutes}. Providers go in a later step.
 *
 * <p>
 * The planner works on the network index's interned {@link StoredKey}s (ADR-0017). Every stored kind is planned: a
 * pattern with energy or an unknown resource never is (neither is ever in a pattern), and a request for one gets a
 * failed result ({@link PlanTree.Failure#ERROR}), so no job is ever made for it.
 */
public final class CraftingPlanner {
    /** Re-plans when the stock moved while planning, before the result is handed over as it is. */
    static final int RETRIES = 2;
    /** Requests one order list plans at most; the list code's bound. */
    public static final int MAX_ROOTS = 256;

    /** One request of a plan: {@code amount} of {@code key}. */
    public record Root(StoredKey<?> key, long amount) {
    }

    /**
     * A finished plan: the first request's {@link #key()} and {@link #amount()}, the planned tree on the network's kind
     * keys ({@link #plan()}), the {@link #patterns()} the steps' pattern ids index, whether it was planned against
     * stock that moved before it could be handed over ({@link #stale()}), and an order list's further requests (M7C
     * item 6), planned after the first in this order and empty for a single request ({@link #more()}). Immutable once
     * built.
     */
    public static final class Result {
        private final StoredKey<?> key;
        private final long amount;
        private final PlanTree<StoredKey<?>> plan;
        private final List<CraftingPattern> patterns;
        private final boolean stale;
        private final List<Root> more;
        private final List<Recipe> recipes;
        private final int firstRecipe;

        /**
         * @param recipes
         *            the Recipe Book recipes behind the last patterns: pattern id {@code firstRecipe + i} runs
         *            {@code recipes.get(i)}
         */
        public Result(StoredKey<?> key, long amount, PlanTree<StoredKey<?>> plan, List<CraftingPattern> patterns,
                boolean stale, List<Root> more, List<Recipe> recipes, int firstRecipe) {
            this.key = key;
            this.amount = amount;
            this.plan = plan;
            this.patterns = patterns;
            this.stale = stale;
            this.more = List.copyOf(more);
            this.recipes = List.copyOf(recipes);
            this.firstRecipe = firstRecipe;
        }

        /** A result without book recipes. */
        public Result(StoredKey<?> key, long amount, PlanTree<StoredKey<?>> plan, List<CraftingPattern> patterns,
                boolean stale, List<Root> more) {
            this(key, amount, plan, patterns, stale, more, List.of(), patterns.size());
        }

        /** A single request's result. */
        public Result(StoredKey<?> key, long amount, PlanTree<StoredKey<?>> plan, List<CraftingPattern> patterns,
                boolean stale) {
            this(key, amount, plan, patterns, stale, List.of());
        }

        /**
         * The Recipe Book recipe pattern id {@code pattern} runs, the route the plan took; empty for a provider's
         * pattern, a generator and a step that crafts nothing.
         */
        public Optional<Recipe> recipe(int pattern) {
            int index = pattern - firstRecipe;
            return pattern >= 0 && index >= 0 && index < recipes.size()
                    ? Optional.of(recipes.get(index))
                    : Optional.empty();
        }

        public StoredKey<?> key() {
            return key;
        }

        public long amount() {
            return amount;
        }

        public PlanTree<StoredKey<?>> plan() {
            return plan;
        }

        public List<CraftingPattern> patterns() {
            return patterns;
        }

        public boolean stale() {
            return stale;
        }

        public List<Root> more() {
            return more;
        }

        /** This result marked as planned against stock that has moved since. */
        public Result asStale() {
            return new Result(key, amount, plan, patterns, true, more, recipes, firstRecipe);
        }

        /** Every request of the plan, the first one first; the tree has one root per request, in this order. */
        public List<Root> roots() {
            List<Root> all = new ArrayList<>(1 + more.size());
            all.add(new Root(key, amount));
            all.addAll(more);
            return all;
        }
    }

    /** A result for a plan that could not be computed at all ({@link PlanTree.Failure#ERROR}). */
    public static Result failed(StoredKey<?> key, long amount) {
        return new Result(key, amount, PlanTree.failed(PlanTree.Failure.ERROR, 0), List.of(), false);
    }

    /**
     * What happens to a result the pool did not commit: a computation that threw hands the requester a failed result; a
     * result whose stock moved is planned again through {@code retry} while {@code attempt} is below {@link #RETRIES}
     * and the pool takes it, else it is handed over marked {@linkplain Result#stale() stale}, so the job start extracts
     * only what the network really holds. The requester always gets exactly one answer. Server thread; public for the
     * GameTests.
     */
    public static void discard(@Nullable Result result, StoredKey<?> key, long amount, int attempt,
            BooleanSupplier retry, Consumer<Result> done) {
        if (result == null) {
            done.accept(failed(key, amount));
        } else if (attempt >= RETRIES || !retry.getAsBoolean()) {
            done.accept(result.asStale());
        }
    }

    private CraftingPlanner() {
    }

    /**
     * What one craft of a crafting-table input of {@code amount} times {@code key} leaves behind (a bucket from a water
     * bucket), or null for none.
     */
    static Planner.@Nullable Remainder<StoredKey<?>> remainder(StoredKey<?> key, long amount) {
        if (!(key.key() instanceof ItemKey item)) {
            return null;
        }
        ItemStackTemplate remainder = Remainders.of(item.toStack(1));
        if (remainder == null) {
            return null;
        }
        return new Planner.Remainder<>(
                new StoredKey<>(ResourceTypes.ITEM, ItemKey.of(remainder.item().value(), remainder.components())),
                remainder.count() * amount);
    }

    /**
     * Queues a plan for {@code amount} of {@code key} on {@code network}; {@code done} gets the result on the server
     * thread. Returns false when the worker pool is full, and then nothing runs. Server thread only.
     */
    public static boolean submit(NetworkState network, StoredKey<?> key, long amount, Consumer<Result> done) {
        return WorkerPool.server().submit(new Job(network, key, amount, List.of(), List.of(), false, done, 0));
    }

    /**
     * As {@link #submit}, but the plan crafts the whole {@code amount} instead of first taking what the network already
     * holds of {@code key}. Every request path uses this: a player's request for N crafts N, like AE2 (owner decision
     * 2026-10-05), and stock keepers and crafting cards ask for exactly what is missing. Server thread only.
     */
    public static boolean submitCrafted(NetworkState network, StoredKey<?> key, long amount, Consumer<Result> done) {
        return WorkerPool.server().submit(new Job(network, key, amount, List.of(), List.of(), true, done, 0));
    }

    /**
     * Plans an order list (M7C item 6): every root crafted in full, as {@link #submitCrafted} does for one, in one tree
     * against one stock, so the roots share what is stored. {@code roots} holds one to {@link #MAX_ROOTS} requests.
     * Returns false when the worker pool is full or the list is empty or too long, and then nothing runs. Server thread
     * only.
     */
    public static boolean submitOrder(NetworkState network, List<Root> roots, Consumer<Result> done) {
        return submitOrder(network, roots, List.of(), done);
    }

    /**
     * {@link #submitOrder(NetworkState, List, Consumer)}, planned as if storage held {@code reserved} less: what a
     * resumed order already delivered stays for its requester instead of feeding the order's other requests.
     */
    public static boolean submitOrder(NetworkState network, List<Root> roots, List<Root> reserved,
            Consumer<Result> done) {
        if (roots.isEmpty() || roots.size() > MAX_ROOTS) {
            return false;
        }
        return WorkerPool.server().submit(new Job(network, roots.getFirst().key(), roots.getFirst().amount(),
                roots.subList(1, roots.size()), reserved, true, done, 0));
    }

    /** {@link #submitOrder} synchronously on the calling thread; for tests. */
    public static Result planOrderNow(NetworkState network, List<Root> roots) {
        return new Job(network, roots.getFirst().key(), roots.getFirst().amount(), roots.subList(1, roots.size()),
                List.of(), true, result -> {
                }, 0).compute();
    }

    /** Plans synchronously on the calling thread; for tests and the perf GameTest. */
    public static Result planNow(NetworkState network, StoredKey<?> key, long amount) {
        return new Job(network, key, amount, List.of(), List.of(), false, result -> {
        }, 0).compute();
    }

    private static final class Job implements BackgroundJob<Result> {
        private final NetworkState network;
        private final StoredKey<?> key;
        private final long amount;
        private final List<Root> more;
        /** Taken off the stock before planning. */
        private final List<Root> reserved;
        private final boolean craftRoot;
        private final Consumer<Result> done;
        private final int attempt;
        /** The requests' keys as the network's stored keys: {@link #key} first, then {@link #more}'s. */
        private final StoredKey<?>[] rootKeys;
        /** {@link #reserved}'s keys as the network's stored keys. */
        private final StoredKey<?>[] reservedKeys;
        private final StoredKey<?>[] keys;
        private final long[] amounts;
        private final List<CraftingPattern> patterns;
        private final IntList priorities;
        /** Keys generator providers make (M7C item 11), with their highest priority; read-only. */
        private final Object2IntMap<StoredKey<?>> generators;
        /** The Recipe Book's recipes the network can run, as of the request. */
        private final RecipeIndex recipes;
        private final int nodeCap;
        private final long timeLimitNanos;
        private final int chanceCap;

        Job(NetworkState network, StoredKey<?> key, long amount, List<Root> more, List<Root> reserved,
                boolean craftRoot, Consumer<Result> done, int attempt) {
            this.network = network;
            this.key = key;
            this.amount = amount;
            this.more = List.copyOf(more);
            this.reserved = List.copyOf(reserved);
            this.craftRoot = craftRoot;
            this.done = done;
            this.attempt = attempt;
            rootKeys = new StoredKey<?>[1 + this.more.size()];
            rootKeys[0] = network.interned(key);
            for (int i = 0; i < this.more.size(); i++) {
                rootKeys[i + 1] = network.interned(this.more.get(i).key());
            }
            reservedKeys = new StoredKey<?>[this.reserved.size()];
            for (int i = 0; i < reservedKeys.length; i++) {
                reservedKeys[i] = network.interned(this.reserved.get(i).key());
            }
            Int2LongMap totals = network.contents().snapshot().totals();
            keys = new StoredKey<?>[totals.size()];
            amounts = new long[totals.size()];
            int n = 0;
            for (Int2LongMap.Entry entry : totals.int2LongEntrySet()) {
                // The index's interned keys: the stock allocates no key.
                StoredKey<?> stored = network.storedKey(entry.getIntKey());
                if (stored != null && StorageKeys.storable(stored)) {
                    keys[n] = stored;
                    amounts[n] = entry.getLongValue();
                    n++;
                }
            }
            NetworkPatterns.Snapshot snapshot = network.patterns().snapshot();
            this.patterns = snapshot.patterns();
            this.priorities = snapshot.priorities();
            this.generators = network.patterns().generatorPriorities();
            this.recipes = network.recipes().snapshot();
            this.nodeCap = StorageServerConfig.CRAFTING_PLANNER_NODE_CAP.getAsInt();
            this.timeLimitNanos = StorageServerConfig.CRAFTING_PLANNER_TIME_LIMIT_MS.getAsInt() * 1_000_000L;
            this.chanceCap = StorageServerConfig.CRAFTING_CHANCE_REPEAT_CAP.getAsInt();
        }

        @Override
        public Result compute() {
            for (StoredKey<?> root : rootKeys) {
                if (!StorageKeys.storable(root)) {
                    return failed(key, amount);
                }
            }
            long start = System.nanoTime();
            Object2LongOpenHashMap<StoredKey<?>> stock = new Object2LongOpenHashMap<>(keys.length);
            for (int i = 0; i < keys.length && keys[i] != null; i++) {
                stock.put(keys[i], amounts[i]);
            }
            for (int i = 0; i < reservedKeys.length; i++) {
                StoredKey<?> held = reservedKeys[i];
                stock.put(held, Math.max(0, stock.getLong(held) - reserved.get(i).amount()));
            }
            Object2ObjectOpenHashMap<StoredKey<?>, List<Planner.Pattern<StoredKey<?>>>> byOutput = new Object2ObjectOpenHashMap<>();
            for (int i = 0; i < patterns.size(); i++) {
                Planner.Pattern<StoredKey<?>> pattern = convert(i, patterns.get(i), stock);
                if (pattern != null) {
                    byOutput.computeIfAbsent(pattern.output(), k -> new ArrayList<>()).add(pattern);
                }
            }
            // A generator provider is an infinite source without inputs. It joins its output's list first, so the
            // stable priority sort below keeps it ahead of real patterns with the same priority (owner decision
            // 2026-10-10: generators have a priority; on a tie the generator goes first, it never runs short).
            for (Object2IntMap.Entry<StoredKey<?>> generated : generators.object2IntEntrySet()) {
                List<Planner.Pattern<StoredKey<?>>> options = new ArrayList<>(
                        byOutput.getOrDefault(generated.getKey(), List.of()));
                options.addFirst(
                        new Planner.Pattern<>(PlanTree.GENERATOR, generated.getKey(), 1, 1f, List.of(), List.of()));
                byOutput.put(generated.getKey(), options);
            }
            // Highest priority first, each pattern once (M7C item 2); the planner falls back down the list. The
            // generator entry's id is not a pattern index: its priority comes from the generators by its output.
            for (var entries = byOutput.object2ObjectEntrySet().fastIterator(); entries.hasNext();) {
                var entry = entries.next();
                if (entry.getValue().size() > 1) {
                    entry.setValue(PatternOrder.order(entry.getValue(), this::priority, this::samePattern));
                }
            }
            // The Recipe Book's recipes join each key's routes when the planner first asks for the key.
            BookRoutes book = recipes.isEmpty()
                    ? null
                    : new BookRoutes(recipes, stock, byOutput, this::priority, patterns.size());
            Planner<StoredKey<?>> planner = new Planner<>(stock,
                    book != null ? book : k -> byOutput.getOrDefault(k, List.of()),
                    new Planner.Limits(nodeCap, start + timeLimitNanos, chanceCap, System::nanoTime));
            PlanTree<StoredKey<?>> tree;
            if (more.isEmpty()) {
                tree = planner.plan(rootKeys[0], amount, craftRoot);
            } else {
                long[] amounts = new long[1 + more.size()];
                amounts[0] = amount;
                for (int i = 0; i < more.size(); i++) {
                    amounts[i + 1] = more.get(i).amount();
                }
                tree = planner.plan(List.of(rootKeys), amounts, craftRoot);
            }
            if (book == null || book.recipes().isEmpty()) {
                return new Result(key, amount, tree, patterns, false, more);
            }
            List<CraftingPattern> all = new ArrayList<>(patterns.size() + book.patterns().size());
            all.addAll(patterns);
            all.addAll(book.patterns());
            return new Result(key, amount, tree, all, false, more, book.recipes(), patterns.size());
        }

        /** The priority of a planner entry: a real pattern's own, or for the generator entry its generators'. */
        private int priority(Planner.Pattern<StoredKey<?>> pattern) {
            return pattern.id() == PlanTree.GENERATOR
                    ? generators.getInt(pattern.output())
                    : priorities.getInt(pattern.id());
        }

        /** Whether two entries for one output are the same pattern; the generator entry is only itself. */
        private boolean samePattern(Planner.Pattern<StoredKey<?>> a, Planner.Pattern<StoredKey<?>> b) {
            if (a.id() < 0 || b.id() < 0) {
                return a.id() == b.id();
            }
            return patterns.get(a.id()).equals(patterns.get(b.id()));
        }

        /**
         * The planner's view of pattern {@code id}; null when a tag input matches nothing at all, or when the pattern
         * makes or takes a key the network does not store (energy, an unknown resource).
         */
        private static Planner.@Nullable Pattern<StoredKey<?>> convert(int id, CraftingPattern pattern,
                Object2LongMap<StoredKey<?>> stock) {
            PatternOutput main = pattern.mainOutput();
            if (!StorageKeys.storable(main.key())) {
                return null;
            }
            List<Planner.Input<StoredKey<?>>> inputs = new ArrayList<>(pattern.inputs().size());
            // Most patterns leave no remainder: the list is made for the first one.
            @Nullable
            List<Planner.Remainder<StoredKey<?>>> remainders = null;
            for (int i = 0; i < pattern.inputs().size(); i++) {
                PatternInput input = pattern.inputs().get(i);
                if (input.ingredient() instanceof PatternIngredient.Exact exact && !StorageKeys.storable(exact.key())) {
                    return null;
                }
                List<StoredKey<?>> candidates = candidates(input.ingredient(), stock);
                if (candidates.isEmpty()) {
                    return null;
                }
                // Marked returned, or a catalyst the recipe lists as an output too (M7C item 3).
                boolean returned = PatternReturns.returned(pattern, i);
                inputs.add(new Planner.Input<>(candidates, input.amount(), returned));
                if (!returned && PatternTable.hasRemainders(pattern)) {
                    Planner.Remainder<StoredKey<?>> remainder = remainder(candidates.getFirst(), input.amount());
                    if (remainder != null) {
                        if (remainders == null) {
                            remainders = new ArrayList<>(1);
                        }
                        remainders.add(remainder);
                    }
                }
            }
            return new Planner.Pattern<>(id, main.key(), main.amount(), main.chance(), inputs,
                    remainders == null ? List.of() : remainders);
        }

        /**
         * The keys {@code ingredient} accepts: the exact key, or for a tag every stored key that matches, else the
         * tag's first entry, so a shortfall names something. Tag checks read the registries' bound tags, which do not
         * change outside a reload.
         */
        private static List<StoredKey<?>> candidates(PatternIngredient ingredient, Object2LongMap<StoredKey<?>> stock) {
            if (ingredient instanceof PatternIngredient.Exact exact) {
                return List.of(exact.key());
            }
            List<StoredKey<?>> matches = new ArrayList<>();
            for (StoredKey<?> stored : stock.keySet()) {
                if (ingredient.matches(stored)) {
                    matches.add(stored);
                }
            }
            Optional<StoredKey<?>> first = firstOfTag(ingredient);
            if (first.isPresent() && !matches.contains(first.get())) {
                matches.add(first.get());
            }
            return matches;
        }

        private static Optional<StoredKey<?>> firstOfTag(PatternIngredient ingredient) {
            if (ingredient instanceof PatternIngredient.ItemTag tag) {
                Optional<HolderSet.Named<Item>> set = BuiltInRegistries.ITEM.getTag(tag.tag());
                if (set.isPresent()) {
                    for (Holder<Item> holder : set.get()) {
                        return Optional.of(new StoredKey<>(ResourceTypes.ITEM, ItemKey.of(holder.value())));
                    }
                }
            } else if (ingredient instanceof PatternIngredient.FluidTag tag) {
                Optional<HolderSet.Named<Fluid>> set = BuiltInRegistries.FLUID.getTag(tag.tag());
                if (set.isPresent()) {
                    for (Holder<Fluid> holder : set.get()) {
                        return Optional.of(new StoredKey<>(ResourceTypes.FLUID, FluidKey.of(holder.value())));
                    }
                }
            }
            return Optional.empty();
        }

        /** Whether everything the plan takes from stock is still there. */
        @Override
        public boolean revalidate(Result result) {
            for (Object2LongMap.Entry<StoredKey<?>> entry : result.plan().used().object2LongEntrySet()) {
                if (network.amount(entry.getKey()) < entry.getLongValue()) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public void commit(Result result) {
            done.accept(result);
        }

        @Override
        public void discarded(@Nullable Result result, @Nullable Throwable error) {
            discard(result, key, amount, attempt, () -> WorkerPool.server()
                    .submit(new Job(network, key, amount, more, reserved, craftRoot, done, attempt + 1)), done);
        }
    }
}
