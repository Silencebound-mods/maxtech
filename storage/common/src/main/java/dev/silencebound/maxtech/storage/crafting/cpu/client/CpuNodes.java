package dev.silencebound.maxtech.storage.crafting.cpu.client;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.lib.sync.ClientSyncedList;
import dev.silencebound.maxtech.storage.crafting.client.KeyDisplay;
import dev.silencebound.maxtech.storage.crafting.client.PlanTreeWidget;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuContent;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuNodeState;
import dev.silencebound.maxtech.storage.crafting.cpu.CpuStatus;
import dev.silencebound.maxtech.storage.crafting.job.JobState;
import dev.silencebound.maxtech.storage.crafting.request.CraftingClientData;
import dev.silencebound.maxtech.storage.crafting.request.PlanView;
import dev.silencebound.maxtech.storage.crafting.request.RequestPayloads;
import dev.silencebound.maxtech.storage.machine.client.AccentFrame;
import dev.silencebound.maxtech.storage.palette.StatusPalette;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The per-step state of the job a CPU's progress view shows, worked out on the client from the job's tree, its progress
 * list, the stuck providers, the missing items and the CPU's {@link CpuStatus}: done/total, in flight and the state
 * chip with the reason a step waits. Rebuilt when the job's payloads or the status change; the progress itself is read
 * live. Client only.
 */
final class CpuNodes {
    private final CraftingClientData data;
    private @Nullable CpuStatus status;
    private @Nullable PlanView view;
    /** Per node: the reason it is held up, or null. */
    private @Nullable Component[] reasons = new Component[0];
    /** Per node: the provider holding it up, or null. */
    private @Nullable Component[] where = new Component[0];
    /** Per node: the last node of its subtree (pre-order). */
    private int[] ends = new int[0];
    /** The steps waiting now (their names and reasons), for the status line; see {@link #refreshWaiting}. */
    private final List<Component> waitNames = new ArrayList<>();
    private final List<Component> waitReasons = new ArrayList<>();

    CpuNodes(CraftingClientData data) {
        this.data = data;
    }

    /** Takes the job's current payloads and the CPU's status. */
    void rebuild(@Nullable CpuStatus next) {
        status = next;
        PlanView shown = data.jobView();
        view = shown;
        int size = shown == null ? 0 : shown.nodes().size();
        reasons = new Component[size];
        where = new Component[size];
        ends = new int[size];
        if (shown == null) {
            return;
        }
        ObjectOpenHashSet<StoredKey<?>> missing = new ObjectOpenHashSet<>();
        for (PlanView.Missing line : data.jobMissing()) {
            missing.add(line.key());
        }
        for (int i = 0; i < size; i++) {
            ends[i] = i;
        }
        for (int i = size - 1; i > 0; i--) {
            int parent = shown.nodes().get(i).parent();
            if (parent >= 0 && parent < size) {
                ends[parent] = Math.max(ends[parent], ends[i]);
            }
        }
        for (RequestPayloads.Stuck stuck : data.jobStuck()) {
            for (int i = 0; i < size; i++) {
                if (reasons[i] == null && shown.nodes().get(i).crafts() > 0 && shown.nodeKey(i).equals(stuck.key())) {
                    reasons[i] = Component.translatable(stuck.reason().translationKey());
                    where[i] = stuck.reason().placed()
                            ? Component.translatable(CpuContent.VIEW_PROVIDER_AT, stuck.pos().getX(),
                                    stuck.pos().getY(), stuck.pos().getZ())
                            : null;
                }
            }
        }
        for (int i = 0; i < size; i++) {
            PlanView.Node node = shown.nodes().get(i);
            boolean lacking = node.missing() > 0 || missing.contains(shown.nodeKey(i));
            if (lacking && node.crafts() <= 0) {
                reasons[i] = Component.translatable(CpuContent.VIEW_MISSING_INPUT);
                int parent = node.parent();
                if (parent >= 0 && parent < size && reasons[parent] == null) {
                    reasons[parent] = Component.translatable(CpuContent.VIEW_MISSING_INPUT);
                }
            }
        }
    }

    /** Works out which steps wait now and why; call after {@link #rebuild} and when progress changes. */
    void refreshWaiting() {
        waitNames.clear();
        waitReasons.clear();
        PlanView shown = view;
        if (shown == null) {
            return;
        }
        for (int i = 0; i < ends.length; i++) {
            if (total(i) > 0 && state(i) == CpuNodeState.WAITING) {
                Component reason = reason(i);
                waitNames.add(KeyDisplay.name(shown.nodeKey(i)));
                waitReasons.add(reason == null ? Component.empty() : reason);
            }
        }
    }

    int waiting() {
        return waitNames.size();
    }

    Component waitingName(int index) {
        return waitNames.get(index);
    }

    Component waitingReason(int index) {
        return waitReasons.get(index);
    }

    @Nullable
    PlanView view() {
        return view;
    }

    int size() {
        return ends.length;
    }

    /** Crafts node {@code node} still has to run: 0 once done, -1 before progress arrived. */
    long remaining(int node) {
        ClientSyncedList<StoredKey<?>> progress = data.progress();
        if (progress.size() == 0 && data.jobState() != JobState.DONE) {
            return -1;
        }
        return progress.entry(node) == null ? 0 : progress.count(node);
    }

    long total(int node) {
        PlanView shown = view;
        return shown == null || node >= shown.nodes().size() ? 0 : Math.max(0, shown.nodes().get(node).crafts());
    }

    long done(int node) {
        long left = remaining(node);
        return left < 0 ? 0 : Math.max(0, total(node) - left);
    }

    long inFlight(int node) {
        CpuStatus current = status;
        return current == null ? 0 : current.inFlight(node);
    }

    /** Why node {@code node} waits, or null; power comes first while the CPU has none. */
    @Nullable
    Component reason(int node) {
        CpuStatus current = status;
        if (current != null && current.stalled() && total(node) > 0 && remaining(node) != 0) {
            return Component.translatable(CpuContent.VIEW_NO_POWER);
        }
        return node < reasons.length ? reasons[node] : null;
    }

    CpuNodeState state(int node) {
        return CpuNodeState.of(total(node), remaining(node), inFlight(node), reason(node) != null);
    }

    /** The state a folded node shows: the worst of it and everything below it. */
    CpuNodeState folded(int node) {
        CpuNodeState worst = state(node);
        int end = node < ends.length ? ends[node] : node;
        for (int i = node + 1; i <= end; i++) {
            worst = worst.worse(state(i));
        }
        return worst;
    }

    static int colour(CpuNodeState state) {
        return switch (state) {
            case STORED, DONE -> StatusPalette.good();
            case RUNNING -> AccentFrame.barTop();
            case QUEUED -> AccentFrame.label();
            case WAITING -> StatusPalette.warn();
        };
    }

    /** The chip's text: the state, or "Waiting: reason". */
    Component chip(int node, CpuNodeState state) {
        Component reason = state == CpuNodeState.WAITING ? reason(node) : null;
        return reason == null
                ? Component.translatable(state.translationKey())
                : Component.translatable(CpuContent.VIEW_WAITING_FOR, reason);
    }

    /** done/total of a step; the amount taken for a leaf. */
    String count(int node) {
        PlanView shown = view;
        if (total(node) <= 0 && shown != null) {
            StoredKey<?> key = shown.nodeKey(node);
            return KeyDisplay.amount(key, shown.nodes().get(node).needed());
        }
        return Component.translatable(CpuContent.VIEW_COUNT, done(node), total(node)).getString();
    }

    /** The tooltip lines under a node's name. */
    List<Component> lines(int node, boolean folded) {
        CpuNodeState state = state(node);
        List<Component> lines = new ArrayList<>(4);
        lines.add(chip(node, state).copy().withColor(colour(state)));
        Component at = node < where.length ? where[node] : null;
        if (state == CpuNodeState.WAITING && at != null) {
            lines.add(at);
        }
        if (total(node) > 0) {
            lines.add(Component.translatable(CpuContent.VIEW_COUNT, done(node), total(node)));
        } else {
            lines.add(Component.translatable(CpuContent.VIEW_FROM_STORAGE));
        }
        long flying = inFlight(node);
        if (flying > 0) {
            lines.add(Component.translatable(CpuContent.VIEW_IN_FLIGHT, flying));
        }
        CpuStatus.Workers group = workers(node);
        if (group != null) {
            lines.add(workersLine(group));
            for (CpuStatus.Stuck stuck : group.stuck()) {
                lines.add(Component
                        .translatable(CpuContent.VIEW_WORKER_STUCK, stuck.pos().getX(), stuck.pos().getY(),
                                stuck.pos().getZ(), Component.translatable(stuck.reason().translationKey()))
                        .withColor(StatusPalette.warn()));
            }
        }
        if (folded) {
            lines.add(Component.translatable(CpuContent.VIEW_FOLDED).withColor(AccentFrame.label()));
        }
        return lines;
    }

    /** The worker group of node {@code node}'s Recipe Book step, or null for a step without one. */
    CpuStatus.@Nullable Workers workers(int node) {
        CpuStatus current = status;
        return current == null ? null : current.workers(node);
    }

    /** "2 of 5 busy", or "No worker" while none runs the step's recipe. */
    static Component workersLine(CpuStatus.Workers group) {
        return group.total() == 0
                ? Component.translatable(CpuContent.VIEW_NO_WORKERS)
                : Component.translatable(CpuContent.VIEW_WORKERS, group.busy(), group.total());
    }

    /** The tree's status hook. */
    PlanTreeWidget.@Nullable NodeStatus treeStatus(int node, boolean folded) {
        if (node >= size()) {
            return null;
        }
        CpuNodeState shown = folded ? folded(node) : state(node);
        long total = total(node);
        float fraction = total <= 0 ? 1f : (float) done(node) / total;
        return new PlanTreeWidget.NodeStatus(count(node), colour(shown), fraction, lines(node, folded));
    }
}
