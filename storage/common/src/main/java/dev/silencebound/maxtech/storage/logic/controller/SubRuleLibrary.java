package dev.silencebound.maxtech.storage.logic.controller;

import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.SubRule;
import dev.silencebound.maxtech.lib.logic.SubRules;
import dev.silencebound.maxtech.storage.config.StorageServerConfig;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.network.NetworkState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * A network's sub-rules (canvas batch 2, owner 2026-12-03: "per network, exportable"). Each rule keeps a copy of the
 * sub-rules it uses ({@link LogicGraph#subRules}), so it runs, travels in the dropped controller and in exports, and
 * loads without its network. The network's sub-rules are the ones its Logic Controllers' rules use, but a player only
 * ever sees and changes those on controllers they may edit ({@link LogicControllerBlock#canEdit}): a save sets the rule
 * against that part of the network ({@link #of}, {@link SubRules#reconcile}) and carries changed sub-rules to the rules
 * there that use them ({@link #spread}); rules on other players' controllers are neither read for the save nor changed
 * by it. Where two versions of one id meet, the higher {@link SubRule#rev} wins, on a tie the one on the controller
 * with the lowest position, so the outcome never depends on the order of the network's devices. A rule coming from
 * outside keeps its own sub-rules under fresh ids when they clash ({@link SubRules#adopt}). A sub-rule no rule uses any
 * more is gone. Server thread only; walks the network's devices, so run it on a save or an import, never per tick.
 */
final class SubRuleLibrary {
    private SubRuleLibrary() {
    }

    /**
     * The logic controllers on {@code controller}'s network (itself when it has none) that {@code player} may edit, all
     * of them for a null player, ordered by position.
     */
    static List<LogicControllerBlockEntity> controllers(LogicControllerBlockEntity controller,
            @Nullable Player player) {
        List<LogicControllerBlockEntity> out = new ArrayList<>();
        out.add(controller);
        NetworkState network = controller.network();
        if (network != null) {
            for (NetworkDevice device : network.devices()) {
                if (device instanceof LogicControllerBlockEntity other && other != controller && !other.isRemoved()
                        && (player == null || LogicControllerBlock.canEdit(player, other))) {
                    out.add(other);
                }
            }
        }
        out.sort(Comparator.comparingLong(each -> each.getBlockPos().asLong()));
        return out;
    }

    /**
     * The sub-rules the rules on {@code controller}'s network that {@code player} may edit use, by id
     * ({@link SubRules#collect}: the newest version of each).
     */
    static Map<Long, SubRule<LogicKey>> of(LogicControllerBlockEntity controller, Player player) {
        return collect(controllers(controller, player));
    }

    private static Map<Long, SubRule<LogicKey>> collect(List<LogicControllerBlockEntity> controllers) {
        Map<Long, SubRule<LogicKey>> library = new LinkedHashMap<>();
        for (LogicControllerBlockEntity each : controllers) {
            LogicWorker worker = each.worker();
            for (int g = 0; g < worker.size(); g++) {
                SubRules.collect(worker.graph(g), library);
            }
        }
        return library;
    }

    /**
     * Carries the sub-rules of {@code saved} (the rule just saved as rule {@code skip} of {@code controller}) to every
     * other rule on {@code controller}'s network that holds an older version of one ({@link SubRule#rev}), along with
     * the sub-rules they run that a rule lacks. Changes only rules on controllers {@code player} may edit that no other
     * player has open in the editor, and no copy with values; skips a rule the change would leave broken
     * ({@link SubRules#carry}). Counts as skipped the rules it could not change, and the rules on controllers the
     * player may not edit that hold another version of a sub-rule this save changed ({@code changed}).
     */
    static EditorPayloads.Spread spread(LogicControllerBlockEntity controller, int skip, LogicGraph<LogicKey> saved,
            Set<Long> changed, Player player) {
        if (saved.subRules().isEmpty()) {
            return EditorPayloads.Spread.NONE;
        }
        Map<Long, SubRule<LogicKey>> sources = new HashMap<>();
        for (SubRule<LogicKey> rule : saved.subRules()) {
            sources.put(rule.id(), rule);
        }
        int maxNodes = StorageServerConfig.LOGIC_MAX_NODES.getAsInt();
        int updated = 0;
        int skipped = 0;
        int paused = 0;
        for (LogicControllerBlockEntity each : controllers(controller, null)) {
            boolean access = each == controller || LogicControllerBlock.canEdit(player, each);
            LogicWorker worker = each.worker();
            for (int g = 0; g < worker.size(); g++) {
                if (each == controller && g == skip) {
                    continue;
                }
                LogicGraph<LogicKey> before = worker.graph(g);
                if (!access) {
                    // Read for the count only; nothing of it reaches the player.
                    skipped += differs(before, sources, changed) ? 1 : 0;
                    continue;
                }
                Map<Long, SubRule<LogicKey>> newer = newer(before, sources);
                if (newer.isEmpty()) {
                    continue;
                }
                LogicEditing.Session holder = each.editors().holder(g);
                boolean locked = holder != null && !holder.player.getUUID().equals(player.getUUID());
                Optional<LogicGraph<LogicKey>> after = locked || worker.instance(g).isPresent()
                        ? Optional.empty()
                        : SubRules.carry(before, newer, sources, maxNodes);
                if (after.isEmpty()) {
                    skipped++;
                    continue;
                }
                updated++;
                if (worker.setGraph(g, worker.name(g), after.get()).map(result -> !result.errors().isEmpty())
                        .orElse(false)) {
                    paused++;
                }
            }
        }
        return new EditorPayloads.Spread(updated, skipped, paused);
    }

    /** The versions in {@code sources} of the sub-rules {@code graph} holds an older version of, by id. */
    private static Map<Long, SubRule<LogicKey>> newer(LogicGraph<LogicKey> graph,
            Map<Long, SubRule<LogicKey>> sources) {
        Map<Long, SubRule<LogicKey>> out = Map.of();
        for (SubRule<LogicKey> rule : graph.subRules()) {
            SubRule<LogicKey> update = sources.get(rule.id());
            if (update != null && update.rev() > rule.rev() && !update.sameContent(rule)) {
                if (out.isEmpty()) {
                    out = new HashMap<>();
                }
                out.put(rule.id(), update);
            }
        }
        return out;
    }

    /** Whether {@code graph} holds another version of one of the sub-rules {@code changed} names. */
    private static boolean differs(LogicGraph<LogicKey> graph, Map<Long, SubRule<LogicKey>> sources,
            Set<Long> changed) {
        for (SubRule<LogicKey> rule : graph.subRules()) {
            SubRule<LogicKey> update = sources.get(rule.id());
            if (update != null && changed.contains(rule.id()) && !update.sameContent(rule)) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@code graph}, a rule of {@code controller}, as {@code player}'s editor gets it: with the other sub-rules of the
     * network's controllers the player may edit added (up to {@link SubRule#HARD_MAX} in all), so the palette can offer
     * them. The editor saves only the ones the rule uses.
     */
    static LogicGraph<LogicKey> offered(LogicControllerBlockEntity controller, LogicGraph<LogicKey> graph,
            Player player) {
        Map<Long, SubRule<LogicKey>> library = of(controller, player);
        if (library.isEmpty()) {
            return graph;
        }
        List<SubRule<LogicKey>> rules = new ArrayList<>(graph.subRules());
        for (SubRule<LogicKey> rule : library.values()) {
            if (rules.size() >= SubRule.HARD_MAX) {
                break;
            }
            if (graph.subRule(rule.id()).isEmpty()) {
                rules.add(rule);
            }
        }
        return graph.withSubRules(rules);
    }

    /**
     * {@code graph} from outside the network, with its sub-rules set against the network's ({@link SubRules#adopt}).
     * Looks at every controller on the network, so an import never shares an id with a different version anywhere;
     * {@link SubRules#adopt} only renames, so nothing of another player's controller reaches the importer.
     */
    static LogicGraph<LogicKey> adopt(LogicControllerBlockEntity controller, LogicGraph<LogicKey> graph) {
        if (graph.subRules().isEmpty()) {
            return graph;
        }
        return SubRules.adopt(graph, collect(controllers(controller, null)),
                () -> ThreadLocalRandom.current().nextLong());
    }
}
