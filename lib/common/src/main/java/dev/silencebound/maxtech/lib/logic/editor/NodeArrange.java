package dev.silencebound.maxtech.lib.logic.editor;

import dev.silencebound.maxtech.lib.logic.Wire;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * The canvas's arranging tools on plain rectangles: align to the left or top edge, distribute with equal gaps, and tidy
 * into left-to-right layers by wire direction. Every method returns the rectangles at their new places, in the order
 * given, and snaps to the node grid ({@link NodeLayout#SNAP}); the same input always gives the same output (ties break
 * by position, then id). Pure, any thread.
 */
public final class NodeArrange {
    /** The room between two layers of a tidy layout. */
    public static final int COLUMN_GAP = 40;
    /** The room between two nodes of one layer. */
    public static final int ROW_GAP = 12;
    /** The least room between nodes when distributing a selection that overlaps. */
    public static final int MIN_GAP = 4;

    private NodeArrange() {
    }

    /**
     * A node's rectangle.
     *
     * @param id
     *            the node's id
     * @param x
     *            left edge
     * @param y
     *            top edge
     * @param width
     *            width
     * @param height
     *            height
     */
    public record Box(int id, int x, int y, int width, int height) {
        Box at(int newX, int newY) {
            return new Box(id, newX, newY, width, height);
        }
    }

    /** All of {@code boxes} with their left edge at the leftmost one's. */
    public static List<Box> alignLeft(List<Box> boxes) {
        int left = Integer.MAX_VALUE;
        for (Box box : boxes) {
            left = Math.min(left, box.x());
        }
        List<Box> result = new ArrayList<>(boxes.size());
        for (Box box : boxes) {
            result.add(box.at(left, box.y()));
        }
        return result;
    }

    /** All of {@code boxes} with their top edge at the topmost one's. */
    public static List<Box> alignTop(List<Box> boxes) {
        int top = Integer.MAX_VALUE;
        for (Box box : boxes) {
            top = Math.min(top, box.y());
        }
        List<Box> result = new ArrayList<>(boxes.size());
        for (Box box : boxes) {
            result.add(box.at(box.x(), top));
        }
        return result;
    }

    /**
     * {@code boxes} spread from the leftmost to the rightmost edge with equal gaps between them; the outer two stay
     * (unless they overlap, then they get {@link #MIN_GAP}). Fewer than three change nothing.
     */
    public static List<Box> distributeHorizontally(List<Box> boxes) {
        return distribute(boxes, true);
    }

    /** Like {@link #distributeHorizontally} from the topmost to the bottom edge. */
    public static List<Box> distributeVertically(List<Box> boxes) {
        return distribute(boxes, false);
    }

    private static List<Box> distribute(List<Box> boxes, boolean horizontal) {
        if (boxes.size() < 3) {
            return new ArrayList<>(boxes);
        }
        List<Box> order = new ArrayList<>(boxes);
        order.sort(Comparator.comparingInt((Box box) -> horizontal ? box.x() : box.y()).thenComparingInt(Box::id));
        int start = horizontal ? order.get(0).x() : order.get(0).y();
        int end = Integer.MIN_VALUE;
        int sizes = 0;
        for (Box box : order) {
            end = Math.max(end, horizontal ? box.x() + box.width() : box.y() + box.height());
            sizes += horizontal ? box.width() : box.height();
        }
        int gap = Math.max(MIN_GAP, (end - start - sizes) / (order.size() - 1));
        int at = start;
        List<Box> placed = new ArrayList<>(order.size());
        for (Box box : order) {
            placed.add(horizontal ? box.at(NodeLayout.snap(at), box.y()) : box.at(box.x(), NodeLayout.snap(at)));
            at += (horizontal ? box.width() : box.height()) + gap;
        }
        List<Box> result = new ArrayList<>(boxes.size());
        for (Box box : boxes) {
            for (Box moved : placed) {
                if (moved.id() == box.id()) {
                    result.add(moved);
                    break;
                }
            }
        }
        return result;
    }

    /**
     * {@code boxes} in left-to-right layers: a node sits one layer after the latest node that feeds it (a wire back
     * into an earlier layer is ignored), each layer stacked top down in the order that keeps wires short (by the
     * average place of the nodes feeding it, else by the old position), the whole starting at the old top left corner.
     * Only wires between the given nodes count.
     */
    public static List<Box> tidy(List<Box> boxes, List<Wire> wires) {
        int n = boxes.size();
        if (n == 0) {
            return new ArrayList<>();
        }
        Integer[] rank = new Integer[n];
        for (int i = 0; i < n; i++) {
            rank[i] = i;
        }
        Arrays.sort(rank, Comparator.comparingInt((Integer i) -> boxes.get(i).y())
                .thenComparingInt(i -> boxes.get(i).x()).thenComparingInt(i -> boxes.get(i).id()));
        int[] byRank = new int[n];
        int[] rankOf = new int[n];
        for (int r = 0; r < n; r++) {
            byRank[r] = rank[r];
            rankOf[rank[r]] = r;
        }
        List<int[]> edges = edges(boxes, wires, rankOf);
        int[] layer = layers(n, edges, byRank);
        int layers = 0;
        for (int value : layer) {
            layers = Math.max(layers, value + 1);
        }
        // Order inside each layer: first by the old position, then by the average place of the feeding nodes.
        double[] place = new double[n];
        List<List<Integer>> columns = new ArrayList<>();
        for (int c = 0; c < layers; c++) {
            List<Integer> column = new ArrayList<>();
            for (int r = 0; r < n; r++) {
                if (layer[byRank[r]] == c) {
                    column.add(byRank[r]);
                }
            }
            if (c > 0) {
                double[] key = new double[n];
                for (int node : column) {
                    double sum = 0;
                    int count = 0;
                    for (int[] edge : edges) {
                        if (edge[1] == node && layer[edge[0]] < c) {
                            sum += place[edge[0]];
                            count++;
                        }
                    }
                    key[node] = count == 0 ? rankOf[node] : sum / count;
                }
                column.sort(
                        Comparator.comparingDouble((Integer node) -> key[node]).thenComparingInt(node -> rankOf[node]));
            }
            for (int i = 0; i < column.size(); i++) {
                place[column.get(i)] = i;
            }
            columns.add(column);
        }
        int left = Integer.MAX_VALUE;
        int top = Integer.MAX_VALUE;
        for (Box box : boxes) {
            left = Math.min(left, box.x());
            top = Math.min(top, box.y());
        }
        Box[] result = new Box[n];
        int x = left;
        for (List<Integer> column : columns) {
            int width = 0;
            int y = top;
            for (int node : column) {
                Box box = boxes.get(node);
                result[node] = box.at(NodeLayout.snap(x), NodeLayout.snap(y));
                y += box.height() + ROW_GAP;
                width = Math.max(width, box.width());
            }
            x += width + COLUMN_GAP;
        }
        return new ArrayList<>(Arrays.asList(result));
    }

    /** The wires between the boxes as (from index, to index) pairs, once each, without wires into the same node. */
    private static List<int[]> edges(List<Box> boxes, List<Wire> wires, int[] rankOf) {
        List<int[]> edges = new ArrayList<>();
        for (Wire wire : wires) {
            int from = indexOf(boxes, wire.from());
            int to = indexOf(boxes, wire.to());
            if (from < 0 || to < 0 || from == to) {
                continue;
            }
            boolean known = false;
            for (int[] edge : edges) {
                known |= edge[0] == from && edge[1] == to;
            }
            if (!known) {
                edges.add(new int[]{from, to});
            }
        }
        edges.sort(Comparator.comparingInt((int[] edge) -> rankOf[edge[0]]).thenComparingInt(edge -> rankOf[edge[1]]));
        return edges;
    }

    private static int indexOf(List<Box> boxes, int id) {
        for (int i = 0; i < boxes.size(); i++) {
            if (boxes.get(i).id() == id) {
                return i;
            }
        }
        return -1;
    }

    /**
     * The layer of each node: the longest chain of wires that reaches it. A cycle is cut where it is entered first in
     * {@code byRank} order (the nodes by position), so the result never depends on the order wires or nodes were made.
     */
    private static int[] layers(int n, List<int[]> edges, int[] byRank) {
        int[] layer = new int[n];
        boolean[] done = new boolean[n];
        boolean[] cut = new boolean[edges.size()];
        for (int finished = 0; finished < n; finished++) {
            int next = -1;
            for (int r = 0; r < n && next < 0; r++) {
                if (!done[byRank[r]] && ready(byRank[r], edges, done, cut)) {
                    next = byRank[r];
                }
            }
            if (next < 0) {
                // Every node left waits on another: cut the wires from nodes still waiting into the first one.
                for (int r = 0; r < n && next < 0; r++) {
                    if (!done[byRank[r]]) {
                        next = byRank[r];
                    }
                }
                for (int e = 0; e < edges.size(); e++) {
                    if (edges.get(e)[1] == next && !done[edges.get(e)[0]]) {
                        cut[e] = true;
                    }
                }
            }
            for (int e = 0; e < edges.size(); e++) {
                int[] edge = edges.get(e);
                if (edge[1] == next && !cut[e]) {
                    layer[next] = Math.max(layer[next], layer[edge[0]] + 1);
                }
            }
            done[next] = true;
        }
        return layer;
    }

    private static boolean ready(int node, List<int[]> edges, boolean[] done, boolean[] cut) {
        for (int e = 0; e < edges.size(); e++) {
            int[] edge = edges.get(e);
            if (edge[1] == node && !cut[e] && !done[edge[0]]) {
                return false;
            }
        }
        return true;
    }
}
