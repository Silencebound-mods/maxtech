package dev.silencebound.maxtech.storage.crafting.job;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.api.crafting.CraftingPattern;
import dev.silencebound.maxtech.storage.api.crafting.Recipe;
import dev.silencebound.maxtech.storage.crafting.recipe.RecipeCodecs;
import dev.silencebound.maxtech.storage.crafting.pattern.PatternCodecs;
import dev.silencebound.maxtech.storage.crafting.plan.CraftingPlanner;
import dev.silencebound.maxtech.storage.crafting.plan.PlanTree;
import dev.silencebound.maxtech.storage.network.StorageKeys;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.UUIDUtil;

/**
 * A crafting job as it is saved: the request, who made it, the planned tree and the patterns its steps name, and its
 * state. The steps keep the planner's pre-order with parent links and sub-tree sizes ({@link PlanTree}), so a v2 split
 * of sub-trees across CPUs hands out step ranges without a format change. Immutable; a state change makes a new job.
 * The executor's progress (what each step has made so far) is area A's and lives beside this, keyed by {@link #id()}.
 * Keys are {@link StoredKey}s (ADR-0017) and read through {@link StorageKeys#CODEC}, so jobs saved with stack keys load
 * unchanged; a key of a kind no loaded mod registers loads as an unknown resource and saves back as it was.
 *
 * @param requester
 *            the player who asked for it, empty for stock keeping
 * @param key
 *            what was asked for; an order list's first request
 * @param amount
 *            how much of {@code key}
 * @param created
 *            game time of the request
 * @param more
 *            an order list's further requests (M7C item 6), one more root of {@link #steps()} each, in order; empty for
 *            a single request
 */
public record CraftingJob(UUID id, Optional<UUID> requester, StoredKey<?> key, long amount, List<Step> steps,
        List<CraftingPattern> patterns, JobState state, long created, List<CraftingPlanner.Root> more,
        List<BookRecipe> recipes) {
    private static final Codec<CraftingPlanner.Root> ROOT_CODEC = RecordCodecBuilder.create(instance -> instance
            .group(StorageKeys.CODEC.fieldOf("key").forGetter(CraftingPlanner.Root::key),
                    Codec.LONG.fieldOf("amount").forGetter(CraftingPlanner.Root::amount))
            .apply(instance, CraftingPlanner.Root::new));

    /**
     * The Recipe Book recipe pattern {@code pattern} runs (recipe book PR 5): its steps go to the recipe's workers, not
     * to pattern providers. Saved with the job, so a job keeps the recipe it was planned with when the book changes.
     */
    public record BookRecipe(int pattern, Recipe recipe) {
        public static final Codec<BookRecipe> CODEC = RecordCodecBuilder.create(instance -> instance
                .group(Codec.INT.fieldOf("pattern").forGetter(BookRecipe::pattern),
                        RecipeCodecs.RECIPE.fieldOf("recipe").forGetter(BookRecipe::recipe))
                .apply(instance, BookRecipe::new));
    }

    /** One saved step; the fields of {@link PlanTree.Step}. */
    public record Step(int parent, int size, StoredKey<?> key, long needed, long stored, long toCraft, long missing,
            long crafts, int pattern) {
        public static final Codec<Step> CODEC = RecordCodecBuilder
                .create(instance -> instance
                        .group(Codec.INT.fieldOf("parent").forGetter(Step::parent),
                                Codec.INT.fieldOf("size").forGetter(Step::size),
                                StorageKeys.CODEC.fieldOf("key").forGetter(Step::key),
                                Codec.LONG.fieldOf("needed").forGetter(Step::needed),
                                Codec.LONG.optionalFieldOf("stored", 0L).forGetter(Step::stored),
                                Codec.LONG.optionalFieldOf("to_craft", 0L).forGetter(Step::toCraft),
                                Codec.LONG.optionalFieldOf("missing", 0L).forGetter(Step::missing),
                                Codec.LONG.optionalFieldOf("crafts", 0L).forGetter(Step::crafts),
                                Codec.INT.optionalFieldOf("pattern", -1).forGetter(Step::pattern))
                        .apply(instance, Step::new));
    }

    public static final Codec<CraftingJob> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(UUIDUtil.CODEC.fieldOf("id").forGetter(CraftingJob::id),
                    UUIDUtil.CODEC.optionalFieldOf("requester").forGetter(CraftingJob::requester),
                    StorageKeys.CODEC.fieldOf("key").forGetter(CraftingJob::key),
                    Codec.LONG.fieldOf("amount").forGetter(CraftingJob::amount),
                    Step.CODEC.listOf().fieldOf("steps").forGetter(CraftingJob::steps),
                    PatternCodecs.PATTERN.listOf().fieldOf("patterns").forGetter(CraftingJob::patterns),
                    JobState.CODEC.fieldOf("state").forGetter(CraftingJob::state),
                    Codec.LONG.fieldOf("created").forGetter(CraftingJob::created),
                    ROOT_CODEC.listOf().optionalFieldOf("more", List.of()).forGetter(CraftingJob::more),
                    BookRecipe.CODEC.listOf().optionalFieldOf("recipes", List.of()).forGetter(CraftingJob::recipes))
            .apply(instance, CraftingJob::new));

    public CraftingJob {
        steps = List.copyOf(steps);
        patterns = List.copyOf(patterns);
        more = List.copyOf(more);
        recipes = List.copyOf(recipes);
    }

    /** A job without Recipe Book recipes. */
    public CraftingJob(UUID id, Optional<UUID> requester, StoredKey<?> key, long amount, List<Step> steps,
            List<CraftingPattern> patterns, JobState state, long created, List<CraftingPlanner.Root> more) {
        this(id, requester, key, amount, steps, patterns, state, created, more, List.of());
    }

    /** A job for a single request. */
    public CraftingJob(UUID id, Optional<UUID> requester, StoredKey<?> key, long amount, List<Step> steps,
            List<CraftingPattern> patterns, JobState state, long created) {
        this(id, requester, key, amount, steps, patterns, state, created, List.of());
    }

    /** Every request of the job, the first one first: one root of the steps each, in this order. */
    public List<CraftingPlanner.Root> roots() {
        List<CraftingPlanner.Root> all = new ArrayList<>(1 + more.size());
        all.add(new CraftingPlanner.Root(key, amount));
        all.addAll(more);
        return all;
    }

    /**
     * A planned job from a plan. Only the patterns the steps use are kept, renumbered, so a job does not carry the
     * network's whole pattern list.
     */
    public static CraftingJob planned(CraftingPlanner.Result plan, Optional<UUID> requester, long created) {
        List<CraftingPattern> used = new ArrayList<>();
        int[] remap = new int[plan.patterns().size()];
        Arrays.fill(remap, -1);
        List<Step> steps = new ArrayList<>(plan.plan().steps().size());
        List<BookRecipe> recipes = new ArrayList<>();
        for (PlanTree.Step<StoredKey<?>> step : plan.plan().steps()) {
            int pattern = step.pattern();
            if (pattern >= 0) {
                if (remap[pattern] < 0) {
                    remap[pattern] = used.size();
                    used.add(plan.patterns().get(pattern));
                    Optional<Recipe> recipe = plan.recipe(pattern);
                    if (recipe.isPresent()) {
                        recipes.add(new BookRecipe(remap[pattern], recipe.get()));
                    }
                }
                pattern = remap[pattern];
            }
            steps.add(new Step(step.parent(), step.size(), step.key(), step.needed(), step.stored(), step.toCraft(),
                    step.missing(), step.crafts(), pattern));
        }
        return new CraftingJob(UUID.randomUUID(), requester, plan.key(), plan.amount(), steps, used, JobState.PLANNED,
                created, plan.more(), recipes);
    }

    /** This job in {@code next} state. */
    public CraftingJob withState(JobState next) {
        return new CraftingJob(id, requester, key, amount, steps, patterns, next, created, more, recipes);
    }

    /** The Recipe Book recipe pattern {@code pattern} runs, or null for a provider's pattern. Allocation-free. */
    public @Nullable Recipe recipeOf(int pattern) {
        for (int i = 0; i < recipes.size(); i++) {
            if (recipes.get(i).pattern() == pattern) {
                return recipes.get(i).recipe();
            }
        }
        return null;
    }

    /** The pattern step {@code index} runs, or empty for a step that only takes from stock. */
    public Optional<CraftingPattern> pattern(int index) {
        int pattern = steps.get(index).pattern();
        return pattern >= 0 ? Optional.of(patterns.get(pattern)) : Optional.empty();
    }

    /** The steps of the sub-tree rooted at {@code index}, itself first; a range of {@link #steps()}. */
    public List<Step> subTree(int index) {
        return steps.subList(index, index + steps.get(index).size());
    }
}
