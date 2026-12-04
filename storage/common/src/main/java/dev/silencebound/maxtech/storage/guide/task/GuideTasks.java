package dev.silencebound.maxtech.storage.guide.task;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.silencebound.maxtech.lib.guide.GuideTaskBoard;
import dev.silencebound.maxtech.lib.platform.Platform;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.registry.ModContent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The guide tasks (owner decision 2026-12-03): Storage's starter tasks and any a datapack adds, each player's progress,
 * and the list the guide's {@code <GuideTasks />} tag shows. The tasks load from data files ({@link GuideTaskListener})
 * on server start and {@code /reload}; at most {@link #MAX_TASKS}, lowest order first. Progress is the ids of the tasks
 * a player has done, kept in their player data (the loader's {@link Store}) and never lost when a task file goes away
 * (it just is not shown). A task is checked only on events that can finish one: joining, a reload, crafting or picking
 * up an item, closing a container and earning an advancement; never per tick. A newly done task is told in chat and the
 * player's list is sent again. Server thread, apart from the client's payload handler.
 */
public final class GuideTasks {
    /** Most tasks loaded; more are left out, the highest order first, with a warning. */
    public static final int MAX_TASKS = 64;
    /** Most done ids kept per player. */
    public static final int MAX_DONE = 1024;
    public static final String DONE_KEY = "message." + MaxtechStorage.MOD_ID + ".guide_task.done";
    private static final Logger LOGGER = LogUtils.getLogger();

    static {
        ModContent.CONTENT.translation(DONE_KEY, "Guide task done: %s");
    }

    /** A loaded task with its file id. */
    public record Loaded(ResourceLocation id, GuideTask task) {
    }

    /** The ids of the tasks a player has done, in the order they were done. */
    public record Progress(List<ResourceLocation> done) {
        public static final Progress EMPTY = new Progress(List.of());
        public static final Codec<Progress> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.listOf(0, MAX_DONE).optionalFieldOf("done", List.of()).forGetter(Progress::done))
                .apply(i, Progress::new));

        public Progress {
            done = List.copyOf(done);
        }

        public boolean has(ResourceLocation id) {
            return done.contains(id);
        }

        /** This progress with {@code ids} added; past {@link #MAX_DONE} the oldest go. */
        Progress with(List<ResourceLocation> ids) {
            Set<ResourceLocation> all = new LinkedHashSet<>(done);
            all.addAll(ids);
            List<ResourceLocation> list = new ArrayList<>(all);
            return new Progress(list.size() > MAX_DONE ? list.subList(list.size() - MAX_DONE, list.size()) : list);
        }
    }

    /** Where players' progress lives; the loader puts it in player data. */
    public interface Store {
        Progress get(ServerPlayer player);

        void set(ServerPlayer player, Progress progress);
    }

    /** Server to client: the tasks as the guide shows them. */
    public record Shown(List<GuideTaskBoard.Line> lines) implements CustomPacketPayload {
        public static final Type<Shown> TYPE = new Type<>(MaxtechStorage.id("guide_tasks"));
        private static final StreamCodec<RegistryFriendlyByteBuf, GuideTaskBoard.Line> LINE = StreamCodec.composite(
                ComponentSerialization.STREAM_CODEC, GuideTaskBoard.Line::title, ComponentSerialization.STREAM_CODEC,
                GuideTaskBoard.Line::text, ByteBufCodecs.BOOL, GuideTaskBoard.Line::done, GuideTaskBoard.Line::new);
        public static final StreamCodec<RegistryFriendlyByteBuf, Shown> STREAM_CODEC = StreamCodec
                .composite(LINE.apply(ByteBufCodecs.list(MAX_TASKS)), Shown::lines, Shown::new);

        @Override
        public Type<Shown> type() {
            return TYPE;
        }
    }

    private static List<Loaded> tasks = List.of();
    private static @Nullable Store store;

    private GuideTasks() {
    }

    /** Registers the payload; during mod construction. */
    public static void register() {
        Platform.get().network().registerToClient(MaxtechStorage.MOD_ID, Shown.TYPE, Shown.STREAM_CODEC,
                (payload, player) -> GuideTaskBoard.set(MaxtechStorage.MOD_ID, payload.lines()));
    }

    /** Sets where progress is kept; by the loader during construction. */
    public static void install(Store installed) {
        store = installed;
    }

    /** The loaded tasks in list order. */
    public static List<Loaded> tasks() {
        return tasks;
    }

    /** Replaces the loaded tasks with {@code loaded}: sorted by order, then id, at most {@link #MAX_TASKS}. */
    public static void apply(Map<ResourceLocation, GuideTask> loaded) {
        List<Loaded> sorted = new ArrayList<>(loaded.size());
        for (Map.Entry<ResourceLocation, GuideTask> entry : loaded.entrySet()) {
            sorted.add(new Loaded(entry.getKey(), entry.getValue()));
        }
        sorted.sort(Comparator.comparingInt((Loaded task) -> task.task().order()).thenComparing(Loaded::id));
        if (sorted.size() > MAX_TASKS) {
            LOGGER.warn("{} guide tasks loaded, keeping the first {}", sorted.size(), MAX_TASKS);
            sorted = new ArrayList<>(sorted.subList(0, MAX_TASKS));
        }
        tasks = List.copyOf(sorted);
    }

    /** {@code player}'s progress; empty before the loader installed a store. */
    public static Progress progress(ServerPlayer player) {
        Store current = store;
        return current == null ? Progress.EMPTY : current.get(player);
    }

    /** Whether {@code player} meets {@code goal} now. */
    public static boolean met(ServerPlayer player, GuideTask.Goal goal) {
        if (goal.advancement().isPresent()) {
            AdvancementHolder holder = player.server.getAdvancements().get(goal.advancement().get());
            return holder != null && player.getAdvancements().getOrStartProgress(holder).isDone();
        }
        Inventory inventory = player.getInventory();
        int found = 0;
        for (int i = 0; i < inventory.getContainerSize() && found < goal.count(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (goal.item().isPresent()
                    ? stack.is(goal.item().get())
                    : goal.tag().isPresent() && stack.is(goal.tag().get())) {
                found += stack.getCount();
            }
        }
        return found >= goal.count();
    }

    /**
     * Marks the tasks {@code player} has now reached as done, saves the progress, tells the player and sends the list
     * again; returns how many were new. Does nothing once every task is done.
     */
    public static int check(ServerPlayer player) {
        Store current = store;
        if (current == null || tasks.isEmpty()) {
            return 0;
        }
        Progress progress = current.get(player);
        List<ResourceLocation> fresh = null;
        for (Loaded loaded : tasks) {
            if (!progress.has(loaded.id()) && met(player, loaded.task().goal())) {
                if (fresh == null) {
                    fresh = new ArrayList<>();
                }
                fresh.add(loaded.id());
                tell(player, Component.translatable(DONE_KEY, loaded.task().title()));
            }
        }
        if (fresh == null) {
            return 0;
        }
        current.set(player, progress.with(fresh));
        sync(player);
        return fresh.size();
    }

    /** Sends {@code player} their task list. */
    public static void sync(ServerPlayer player) {
        Progress progress = progress(player);
        List<GuideTaskBoard.Line> lines = new ArrayList<>(tasks.size());
        for (Loaded loaded : tasks) {
            lines.add(new GuideTaskBoard.Line(loaded.task().title(), loaded.task().text(), progress.has(loaded.id())));
        }
        // A GameTest player has no connection, a mock one no channel.
        if (player.connection != null && player.connection.hasChannel(Shown.TYPE)) {
            Platform.get().network().sendToPlayer(player, new Shown(lines));
        }
    }

    private static void tell(ServerPlayer player, Component message) {
        if (player.connection != null) {
            player.sendSystemMessage(message);
        }
    }
}
