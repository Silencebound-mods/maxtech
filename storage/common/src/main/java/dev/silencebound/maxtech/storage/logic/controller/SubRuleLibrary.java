package dev.silencebound.maxtech.storage.logic.controller;

import dev.silencebound.maxtech.lib.logic.LogicGraph;
import dev.silencebound.maxtech.lib.logic.SubRule;
import dev.silencebound.maxtech.lib.logic.SubRules;
import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.network.NetworkState;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.world.entity.player.Player;

/**
 * A network's sub-rules (canvas batch 2, owner 2026-12-03: "per network, exportable"). Each rule keeps a copy of the
 * sub-rules it uses ({@link LogicGraph#subRules}), so it runs, travels in the dropped controller and in exports, and
 * loads without its network. The network's sub-rules are the ones its Logic Controllers' rules use: a save that changed
 * a sub-rule carries it to every rule on the network that uses it ({@link #spread}); a rule saved from an older editor
 * takes the network's version of the sub-rules it did not change; a rule coming from outside keeps its own sub-rules
 * under fresh ids when they clash ({@link SubRules#adopt}). A sub-rule no rule uses any more is gone. Server thread
 * only; walks the network's devices, so run it on a save or an import, never per tick.
 */
final class SubRuleLibrary {
    private SubRuleLibrary() {
    }

    /** The controllers sharing sub-rules with {@code controller}: itself first, then the others on its network. */
    static List<LogicControllerBlockEntity> controllers(LogicControllerBlockEntity controller) {
        List<LogicControllerBlockEntity> out = new ArrayList<>();
        out.add(controller);
        NetworkState network = controller.network();
        if (network != null) {
            for (NetworkDevice device : network.devices()) {
                if (device instanceof LogicControllerBlockEntity other && other != controller && !other.isRemoved()) {
                    out.add(other);
                }
            }
        }
        return out;
    }

    /**
     * The sub-rules the rules of {@code controller}'s network use, by id, leaving out rule {@code skip} of
     * {@code controller} (-1: none); where two rules hold different versions of one id, the first found wins (this
     * controller's rules first).
     */
    static Map<Long, SubRule<LogicKey>> of(LogicControllerBlockEntity controller, int skip) {
        Map<Long, SubRule<LogicKey>> library = new LinkedHashMap<>();
        for (LogicControllerBlockEntity each : controllers(controller)) {
            LogicWorker worker = each.worker();
            for (int g = 0; g < worker.size(); g++) {
                if (each != controller || g != skip) {
                    SubRules.collect(worker.graph(g), library);
                }
            }
        }
        return library;
    }

    /**
     * Carries {@code changed} sub-rules (by id) to every rule on {@code controller}'s network that uses them, except
     * rule {@code skip} of {@code controller}. Rules on other controllers change only where {@code player} may edit
     * them (logic access); copies with values follow their template. Returns how many rules changed.
     */
    static int spread(LogicControllerBlockEntity controller, int skip, Map<Long, SubRule<LogicKey>> changed,
            Player player) {
        if (changed.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (LogicControllerBlockEntity each : controllers(controller)) {
            if (each != controller && !LogicControllerBlock.canEdit(player, each)) {
                continue;
            }
            LogicWorker worker = each.worker();
            for (int g = 0; g < worker.size(); g++) {
                if ((each == controller && g == skip) || worker.instance(g).isPresent()) {
                    continue;
                }
                LogicGraph<LogicKey> before = worker.graph(g);
                LogicGraph<LogicKey> after = SubRules.withVersions(before, changed);
                if (!after.equals(before)) {
                    worker.setGraph(g, worker.name(g), after);
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Rule {@code index} of {@code controller} as the editor gets it: with the network's other sub-rules added (up to
     * {@link SubRule#HARD_MAX} in all), so the palette can offer them. The editor saves only the ones the rule uses.
     */
    static LogicGraph<LogicKey> offered(LogicControllerBlockEntity controller, int index, LogicGraph<LogicKey> graph) {
        Map<Long, SubRule<LogicKey>> library = of(controller, index);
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
     */
    static LogicGraph<LogicKey> adopt(LogicControllerBlockEntity controller, LogicGraph<LogicKey> graph) {
        if (graph.subRules().isEmpty()) {
            return graph;
        }
        return SubRules.adopt(graph, of(controller, -1), () -> ThreadLocalRandom.current().nextLong());
    }
}
