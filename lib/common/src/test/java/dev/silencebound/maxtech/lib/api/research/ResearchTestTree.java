package dev.silencebound.maxtech.lib.api.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.resources.ResourceLocation;

/**
 * A small tree for the research tests:
 *
 * <pre>
 * start (no options)
 *  +- a: task stored >= 10 or 5 points; unlocks test:alpha
 *  |   +- b: task stored >= 20; unlocks test:beta
 *  |   +- action: puzzle "x"; also requires the disabled entry off
 *  |       +- locked: task runs >= 1
 *  +- runs: task runs >= 3 (highest); unlocks test:open
 * off: disabled; unlocks test:open
 * </pre>
 */
final class ResearchTestTree {
    private static final AtomicInteger TREES = new AtomicInteger();

    static final ResourceLocation START = id("start");
    static final ResourceLocation A = id("a");
    static final ResourceLocation B = id("b");
    static final ResourceLocation ACTION = id("action");
    static final ResourceLocation RUNS = id("runs");
    static final ResourceLocation LOCKED = id("locked");
    static final ResourceLocation OFF = id("off");
    static final ResourceLocation ALPHA = id("alpha");
    static final ResourceLocation BETA = id("beta");
    static final ResourceLocation OPEN = id("open");

    /** A counter option for tests. */
    record Task(String counter, long count, boolean highest) implements CounterOption {
        static final MapCodec<Task> CODEC = RecordCodecBuilder.mapCodec(instance -> instance
                .group(Codec.STRING.fieldOf("counter").forGetter(Task::counter),
                        Codec.LONG.fieldOf("count").forGetter(Task::count),
                        Codec.BOOL.optionalFieldOf("highest", false).forGetter(Task::highest))
                .apply(instance, Task::new));
        static final ResearchOptionType<Task> TYPE = new ResearchOptionType<>("task", CODEC);

        @Override
        public long target(double scale) {
            return Research.scaled(count, scale);
        }

        @Override
        public ResearchOptionType<?> type() {
            return TYPE;
        }
    }

    /** A player-action option for tests. */
    record Puzzle(String puzzle) implements ResearchOption {
        static final MapCodec<Puzzle> CODEC = RecordCodecBuilder.mapCodec(instance -> instance
                .group(Codec.STRING.fieldOf("puzzle").forGetter(Puzzle::puzzle)).apply(instance, Puzzle::new));
        static final ResearchOptionType<Puzzle> TYPE = new ResearchOptionType<>("puzzle", CODEC);

        @Override
        public ResearchOptionType<?> type() {
            return TYPE;
        }
    }

    final TreeSpec spec;
    final ResearchTree index;
    final ResearchData data;
    ResearchMode mode = ResearchMode.STANDARD;

    ResearchTestTree() {
        this(TreeSpec.builder(ResourceLocation.fromNamespaceAndPath("test", "tree_" + TREES.incrementAndGet())));
    }

    ResearchTestTree(TreeSpec.Builder builder) {
        this.spec = ResearchTrees.register(
                builder.option(Task.TYPE).option(Puzzle.TYPE).mode(() -> mode).pointsPerToken(() -> 10L).build());
        this.index = ResearchTree.build(spec, entries());
        this.data = new ResearchData(spec, List.of());
        ResearchTrees.attach(spec, data, index);
    }

    /** The test tree with {@code counters} declared on its spec. */
    static ResearchTestTree declaring(String... counters) {
        TreeSpec.Builder builder = TreeSpec
                .builder(ResourceLocation.fromNamespaceAndPath("test", "tree_" + TREES.incrementAndGet()));
        for (String counter : counters) {
            builder.counter(counter);
        }
        return new ResearchTestTree(builder);
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("test", path);
    }

    static Map<ResourceLocation, ResearchEntry> entries() {
        Map<ResourceLocation, ResearchEntry> entries = new LinkedHashMap<>();
        entries.put(START, entry(List.of(), List.of(), List.of(), true));
        entries.put(A, entry(List.of(START), List.of(new Task("stored", 10, false), new PointsOption(5)),
                List.of(ALPHA), true));
        entries.put(B, entry(List.of(A), List.of(new Task("stored", 20, false)), List.of(BETA), true));
        entries.put(ACTION, entry(List.of(A, OFF), List.of(new Puzzle("x")), List.of(), true));
        entries.put(RUNS, entry(List.of(START), List.of(new Task("runs", 3, true)), List.of(OPEN), true));
        entries.put(LOCKED, entry(List.of(ACTION), List.of(new Task("runs", 1, true)), List.of(), true));
        entries.put(OFF, entry(List.of(), List.of(new PointsOption(1)), List.of(OPEN), false));
        return entries;
    }

    static ResearchEntry entry(List<ResourceLocation> requires, List<ResearchOption> options,
            List<ResourceLocation> unlocks, boolean enabled) {
        return new ResearchEntry("", "main", 0, 0, Optional.empty(), requires, options, unlocks, enabled);
    }

    ResearchTree.Entry entry(ResourceLocation id) {
        return index.entry(id).orElseThrow();
    }

    boolean complete(ResearchState team, ResourceLocation id) {
        return Research.isComplete(team, entry(id));
    }
}
