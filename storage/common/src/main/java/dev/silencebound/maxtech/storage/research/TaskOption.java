package dev.silencebound.maxtech.storage.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.api.research.CounterOption;
import dev.silencebound.maxtech.lib.api.research.ResearchOptionType;
import dev.silencebound.maxtech.storage.machine.MachineKind;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * Reach a number with one of Storage's mechanics (PRD 7.2), a research option of type {@code task}:
 * {@code {"type": "task", "task": "store_items", "count": 4096}}. {@code count} is the target before the preset scales
 * it; a {@link TaskType#STORE_KINDS} task may give {@code fraction} of the pack's item count instead, capped at
 * {@code max}. {@link TaskType#STORE_ITEMS} may count only one {@code item} or {@code tag}; such a task is not offered
 * where the item or the tag's items do not exist. {@link TaskType#MACHINE_RUNS} may count one {@code machine}.
 * Immutable.
 */
public record TaskOption(TaskType task, long count, double fraction, long max, Optional<ResourceLocation> item,
        Optional<TagKey<Item>> tag, Optional<String> machine) implements CounterOption {
    static final MapCodec<TaskOption> CODEC = RecordCodecBuilder.<TaskOption>mapCodec(instance -> instance
            .group(TaskType.CODEC.fieldOf("task").forGetter(TaskOption::task),
                    Codec.LONG.optionalFieldOf("count", 0L).forGetter(TaskOption::count),
                    Codec.DOUBLE.optionalFieldOf("fraction", 0.0).forGetter(TaskOption::fraction),
                    Codec.LONG.optionalFieldOf("max", 0L).forGetter(TaskOption::max),
                    ResourceLocation.CODEC.optionalFieldOf("item").forGetter(TaskOption::item),
                    TagKey.codec(Registries.ITEM).optionalFieldOf("tag").forGetter(TaskOption::tag),
                    Codec.STRING.optionalFieldOf("machine").forGetter(TaskOption::machine))
            .apply(instance, TaskOption::new)).validate(TaskOption::check);
    /** The option type, {@code task}. */
    public static final ResearchOptionType<TaskOption> TYPE = new ResearchOptionType<>("task", CODEC);

    /** A task counting {@code count} with no filter. */
    public static TaskOption of(TaskType task, long count) {
        return new TaskOption(task, count, 0, 0, Optional.empty(), Optional.empty(), Optional.empty());
    }

    /** A {@link TaskType#STORE_KINDS} task for {@code fraction} of the pack's items, at most {@code max}. */
    public static TaskOption kinds(double fraction, long max) {
        return new TaskOption(TaskType.STORE_KINDS, 0, fraction, max, Optional.empty(), Optional.empty(),
                Optional.empty());
    }

    /** A {@link TaskType#STORE_ITEMS} task counting only the items in {@code tag}. */
    public static TaskOption items(TagKey<Item> tag, long count) {
        return new TaskOption(TaskType.STORE_ITEMS, count, 0, 0, Optional.empty(), Optional.of(tag), Optional.empty());
    }

    /** A {@link TaskType#MACHINE_RUNS} task counting only runs of {@code machine}. */
    public static TaskOption runs(MachineKind machine, long count) {
        return new TaskOption(TaskType.MACHINE_RUNS, count, 0, 0, Optional.empty(), Optional.empty(),
                Optional.of(machine.id()));
    }

    private static DataResult<TaskOption> check(TaskOption task) {
        boolean byFraction = task.fraction > 0;
        if (byFraction && task.task != TaskType.STORE_KINDS) {
            return DataResult.error(() -> "Only store_kinds tasks take a fraction");
        }
        if (byFraction ? task.fraction > 1 : task.count <= 0) {
            return DataResult.error(() -> "A task needs a count above 0 or a fraction up to 1");
        }
        if ((task.item.isPresent() || task.tag.isPresent()) && task.task != TaskType.STORE_ITEMS) {
            return DataResult.error(() -> "Only store_items tasks take an item or a tag");
        }
        if (task.item.isPresent() && task.tag.isPresent()) {
            return DataResult.error(() -> "A task takes an item or a tag, not both");
        }
        if (task.machine.isPresent()) {
            if (task.task != TaskType.MACHINE_RUNS) {
                return DataResult.error(() -> "Only machine_runs tasks take a machine");
            }
            String machine = task.machine.get();
            if (!MachineKind.byId(machine).id().equals(machine) || !MachineKind.byId(machine).processes()) {
                return DataResult.error(() -> "Unknown machine " + machine);
            }
        }
        return DataResult.success(task);
    }

    @Override
    public ResearchOptionType<?> type() {
        return TYPE;
    }

    /**
     * What the team counter for this task is called; tasks with the same type and filter share one counter. Saved with
     * the team, so it must stay stable.
     */
    @Override
    public String counter() {
        String name = task.getSerializedName();
        if (item.isPresent()) {
            return name + "/item/" + item.get();
        }
        if (tag.isPresent()) {
            return name + "/tag/" + tag.get().location();
        }
        return machine.map(m -> name + "/machine/" + m).orElse(name);
    }

    /** The number asked for at {@code scale} and the pack's item count. */
    @Override
    public long target(double scale) {
        return switch (task) {
            case STORE_KINDS -> fraction > 0
                    ? ResearchScaling.count(ResearchScaling.kinds(fraction, max, BuiltInRegistries.ITEM.size()), scale)
                    : ResearchScaling.count(count, scale);
            case CELL_FILL -> ResearchScaling.percent(count, scale);
            default -> ResearchScaling.count(count, scale);
        };
    }

    /** Whether the team keeps the highest value reached instead of a sum ({@link TaskType#highest}). */
    @Override
    public boolean highest() {
        return task.highest();
    }

    /**
     * Whether the task can be offered in this pack: a task naming an item that is not registered, or a tag that holds
     * no item, is skipped (PRD 7.2).
     */
    @Override
    public boolean offered() {
        if (item.isPresent()) {
            return BuiltInRegistries.ITEM.containsKey(item.get());
        }
        if (tag.isPresent()) {
            return BuiltInRegistries.ITEM.getTag(tag.get()).map(set -> set.size() > 0).orElse(false);
        }
        return true;
    }

    /** Whether this is a {@link TaskType#STORE_ITEMS} task counting only one item or tag. */
    public boolean filteredStore() {
        return task == TaskType.STORE_ITEMS && (item.isPresent() || tag.isPresent());
    }
}
