package dev.silencebound.maxtech.lib.logic.editor;

import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.editor.NodeArrange.Box;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * The canvas edits that must be one undo step each, apart from drawing: placing the result of an align or tidy, and
 * moving nodes (or a whole group) by a drag. The host's {@code change} runs an action as one undo step; {@code moved}
 * records the state before a drag's first move. Client thread only.
 */
public final class CanvasEdits {
    private CanvasEdits() {
    }

    /**
     * Puts the nodes of {@code placed} where the boxes say, as one step of {@code change} (the host's {@code change});
     * false when nothing moved.
     */
    public static <K> boolean place(Predicate<Predicate<EditorGraph<K>>> change, List<Box> placed) {
        int[] ids = new int[placed.size()];
        int[] xs = new int[ids.length];
        int[] ys = new int[ids.length];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = placed.get(i).id();
            xs[i] = placed.get(i).x();
            ys[i] = placed.get(i).y();
        }
        return change.test(g -> g.moveAll(ids, xs, ys));
    }

    /**
     * Moves the nodes {@code ids} (a node drag's selection or a group's members) by ({@code dx}, {@code dy}). The first
     * move of a drag passes the state {@code before} the drag, which goes to {@code moved} so the drag is one undo
     * step; later moves pass null. False when nothing moved.
     */
    public static <K> boolean drag(EditorGraph<K> graph, Collection<Integer> ids, int dx, int dy,
            @Nullable LogicGraph<K> before, Consumer<LogicGraph<K>> moved) {
        if (!graph.translate(ids, dx, dy)) {
            return false;
        }
        if (before != null) {
            moved.accept(before);
        }
        return true;
    }
}
