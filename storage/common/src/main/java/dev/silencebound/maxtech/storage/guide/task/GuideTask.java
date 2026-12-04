package dev.silencebound.maxtech.storage.guide.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * One guide task as a data file in {@code data/<namespace>/maxtech_storage/guide_tasks/<path>.json} defines it: a
 * title, a line on what to do, a sort order and a goal. Storage's starter tasks are such files too, so a pack can
 * replace or switch them off ({@code neoforge:conditions}) like any data file. The codec refuses titles over
 * {@link #MAX_TITLE} and texts over {@link #MAX_TEXT} characters and goals that are not exactly one kind. Immutable;
 * any thread.
 *
 * @param title
 *            the task's name, usually a translatable component
 * @param text
 *            what to do; may be empty
 * @param order
 *            where the task stands in the list, lowest first; ties go by file id
 * @param goal
 *            what marks the task done
 */
public record GuideTask(Component title, Component text, int order, Goal goal) {
    /** Longest title, in characters as shown. */
    public static final int MAX_TITLE = 64;
    /** Longest text, in characters as shown. */
    public static final int MAX_TEXT = 256;
    /** Most items an item goal may ask for. */
    public static final int MAX_COUNT = 4096;

    /**
     * What a player must reach: carry {@code count} of an item or of any item in a tag, or have an advancement. Exactly
     * one of {@code item}, {@code tag} and {@code advancement} is set.
     */
    public record Goal(Optional<Item> item, Optional<TagKey<Item>> tag, Optional<ResourceLocation> advancement,
            int count) {
        public static final Codec<Goal> CODEC = RecordCodecBuilder.<Goal>create(i -> i
                .group(BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("item").forGetter(Goal::item),
                        TagKey.codec(Registries.ITEM).optionalFieldOf("tag").forGetter(Goal::tag),
                        ResourceLocation.CODEC.optionalFieldOf("advancement").forGetter(Goal::advancement),
                        Codec.intRange(1, MAX_COUNT).optionalFieldOf("count", 1).forGetter(Goal::count))
                .apply(i, Goal::new)).validate(Goal::check);

        /** An item goal. */
        public static Goal item(Item item, int count) {
            return new Goal(Optional.of(item), Optional.empty(), Optional.empty(), count);
        }

        /** An advancement goal. */
        public static Goal advancement(ResourceLocation id) {
            return new Goal(Optional.empty(), Optional.empty(), Optional.of(id), 1);
        }

        private static DataResult<Goal> check(Goal goal) {
            int kinds = (goal.item.isPresent() ? 1 : 0) + (goal.tag.isPresent() ? 1 : 0)
                    + (goal.advancement.isPresent() ? 1 : 0);
            return kinds == 1
                    ? DataResult.success(goal)
                    : DataResult.error(() -> "A guide task goal needs exactly one of item, tag or advancement");
        }
    }

    public static final Codec<GuideTask> CODEC = RecordCodecBuilder
            .<GuideTask>create(
                    i -> i.group(ComponentSerialization.CODEC.fieldOf("title").forGetter(GuideTask::title),
                            ComponentSerialization.CODEC.optionalFieldOf("text", Component.empty()).forGetter(
                                    GuideTask::text),
                            Codec.INT.optionalFieldOf("order", 0).forGetter(GuideTask::order),
                            Goal.CODEC.fieldOf("goal").forGetter(GuideTask::goal)).apply(i, GuideTask::new))
            .validate(GuideTask::check);

    private static DataResult<GuideTask> check(GuideTask task) {
        if (task.title.getString().isEmpty() || task.title.getString().length() > MAX_TITLE) {
            return DataResult.error(() -> "A guide task title needs 1 to " + MAX_TITLE + " characters");
        }
        if (task.text.getString().length() > MAX_TEXT) {
            return DataResult.error(() -> "A guide task text has at most " + MAX_TEXT + " characters");
        }
        return DataResult.success(task);
    }
}
