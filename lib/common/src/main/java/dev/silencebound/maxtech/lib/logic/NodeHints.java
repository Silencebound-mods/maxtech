package dev.silencebound.maxtech.lib.logic;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * What the engine's compiler, cards and editor know of a node type that runs through a behaviour beyond what Lib's
 * logic api describes: whether its label may name another network, whether it takes an item while the rule runs, its
 * extra sentences, checks and card phrases. The host mod that registers the type gives them
 * ({@link NodeTypes#registerHosted(dev.silencebound.maxtech.lib.api.logic.LogicNodeType, NodeHints)}); every other
 * mod's types have {@link #NONE}. Immutable; the functions are pure and run on whatever thread shows or compiles the
 * rule.
 *
 * @param reachesNetworks
 *            whether the type's label may name another network ({@link NetworkRef}, {@code @name})
 * @param takesRuntimeItem
 *            whether the item input may take an item while the rule runs from another node's item output (a failed
 *            job's missing item): the node reads that item only while it runs, with no subscription or memory of it
 * @param sentence
 *            the node's sentence key for its settings in place of the type's own; empty for the type's
 * @param eachSentence
 *            the sentence key of a node whose item comes from a For each ("its count"); empty for none
 * @param missingSentence
 *            the sentence key of a node whose item is a failed job's missing item; empty for none
 * @param settingShown
 *            whether the editor shows setting {@code name} for these settings
 * @param labels
 *            the label settings (and inputs) the node acts on, the node's own label first and a second one (a move's
 *            destination) after it; empty for the type's usual label
 * @param inputCheck
 *            what the compiler checks of the node's settings beyond required ones (a move needs a side)
 * @param networkCheck
 *            what the compiler checks of the networks its labels name beyond whether it may name one
 * @param savesMemory
 *            whether the node's memory is saved with the rule; an action that sets its devices once more after a load
 *            keeps none
 * @param fitsBranch
 *            whether the node may sit in a For each branch: it keeps no memory between runs, so running it once per
 *            item means the same as once for one item
 * @param switching
 *            for an action with an on/off input, the card phrases of its while form; empty for none
 * @param checkPhrases
 *            per yes/no output, how a rule card says it as a check
 * @param readCost
 *            the most checks a run of the node adds by reading through the host's services, for budget checks before
 *            running
 * @param switchesDevices
 *            whether its label must name devices that can be switched off (the editor warns otherwise)
 */
public record NodeHints(boolean reachesNetworks, boolean takesRuntimeItem,
        Function<NodeSettings<?>, Optional<String>> sentence, Function<NodeSettings<?>, Optional<String>> eachSentence,
        Function<NodeSettings<?>, Optional<String>> missingSentence, BiPredicate<String, NodeSettings<?>> settingShown,
        List<String> labels, Check inputCheck, Check networkCheck, boolean savesMemory, boolean fitsBranch,
        Optional<Switching> switching, Map<String, Phrase> checkPhrases, int readCost, boolean switchesDevices) {
    /** No hints: a plain behaviour type. */
    public static final NodeHints NONE = new NodeHints(false, false, settings -> Optional.empty(),
            settings -> Optional.empty(), settings -> Optional.empty(), (name, settings) -> true, List.of(),
            (node, errors) -> {
            }, (node, errors) -> {
            }, true, false, Optional.empty(), Map.of(), 0, false);

    public NodeHints {
        labels = List.copyOf(labels);
        checkPhrases = Map.copyOf(checkPhrases);
    }

    /** A check the compiler runs on one node; it adds what it finds to {@code errors}. */
    @FunctionalInterface
    public interface Check {
        void check(Checked node, List<GraphError> errors);
    }

    /** A node as a {@link Check} sees it while the graph compiles. */
    public interface Checked {
        /** The node's id. */
        int id();

        NodeSettings<?> settings();

        /** Whether a wire goes into input {@code name}. */
        boolean wired(String name);

        /** Label input or setting {@code name} as the node uses it: its wire's label, else the setting; trimmed. */
        String label(String name);
    }

    /**
     * How a rule card says an action with an on/off input ("switch X on while Y"): the lang keys of its forms, filled
     * with the placeholders of {@code names} (settings or inputs), and for {@code whileKey} the "on" input after them.
     *
     * @param whileKey
     *            "switch {label} on while {on}, otherwise off"
     * @param liftedKey
     *            the same while a shared check says when: "switch {label} on, otherwise off"
     * @param stepKey
     *            while a sequence step lasts, without the on/off: "switch {label} on"
     */
    public record Switching(String whileKey, String liftedKey, String stepKey, List<String> names) {
        public Switching {
            names = List.copyOf(names);
        }
    }

    /**
     * How a rule card says a yes/no output as a check: {@code key} filled with the placeholders of {@code names}, and
     * {@code negatedKey} (empty: "not ..." around it) when the check is the other way round.
     */
    public record Phrase(String key, String negatedKey, List<String> names) {
        public Phrase {
            names = List.copyOf(names);
        }
    }

    /** These hints with {@link #reachesNetworks} set. */
    public NodeHints reachingNetworks() {
        return new NodeHints(true, takesRuntimeItem, sentence, eachSentence, missingSentence, settingShown, labels,
                inputCheck, networkCheck, savesMemory, fitsBranch, switching, checkPhrases, readCost, switchesDevices);
    }

    /** These hints with {@link #takesRuntimeItem} set. */
    public NodeHints takingRuntimeItem() {
        return new NodeHints(reachesNetworks, true, sentence, eachSentence, missingSentence, settingShown, labels,
                inputCheck, networkCheck, savesMemory, fitsBranch, switching, checkPhrases, readCost, switchesDevices);
    }

    /** These hints with {@code hook} for {@link #sentence}. */
    public NodeHints withSentence(Function<NodeSettings<?>, Optional<String>> hook) {
        return new NodeHints(reachesNetworks, takesRuntimeItem, hook, eachSentence, missingSentence, settingShown,
                labels, inputCheck, networkCheck, savesMemory, fitsBranch, switching, checkPhrases, readCost,
                switchesDevices);
    }

    /** These hints with {@code hook} for {@link #eachSentence}. */
    public NodeHints withEachSentence(Function<NodeSettings<?>, Optional<String>> hook) {
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, hook, missingSentence, settingShown, labels,
                inputCheck, networkCheck, savesMemory, fitsBranch, switching, checkPhrases, readCost, switchesDevices);
    }

    /** These hints with {@code hook} for {@link #missingSentence}. */
    public NodeHints withMissingSentence(Function<NodeSettings<?>, Optional<String>> hook) {
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, eachSentence, hook, settingShown, labels,
                inputCheck, networkCheck, savesMemory, fitsBranch, switching, checkPhrases, readCost, switchesDevices);
    }

    /** These hints with {@code rule} for {@link #settingShown}. */
    public NodeHints withSettingShown(BiPredicate<String, NodeSettings<?>> rule) {
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, eachSentence, missingSentence, rule, labels,
                inputCheck, networkCheck, savesMemory, fitsBranch, switching, checkPhrases, readCost, switchesDevices);
    }

    /** These hints with {@code names} for {@link #labels}. */
    public NodeHints withLabels(String... names) {
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, eachSentence, missingSentence, settingShown,
                List.of(names), inputCheck, networkCheck, savesMemory, fitsBranch, switching, checkPhrases, readCost,
                switchesDevices);
    }

    /** These hints with {@code check} for {@link #inputCheck}. */
    public NodeHints withInputCheck(Check check) {
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, eachSentence, missingSentence, settingShown,
                labels, check, networkCheck, savesMemory, fitsBranch, switching, checkPhrases, readCost,
                switchesDevices);
    }

    /** These hints with {@code check} for {@link #networkCheck}. */
    public NodeHints withNetworkCheck(Check check) {
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, eachSentence, missingSentence, settingShown,
                labels, inputCheck, check, savesMemory, fitsBranch, switching, checkPhrases, readCost, switchesDevices);
    }

    /** These hints with {@link #savesMemory} cleared. */
    public NodeHints keepingNoMemory() {
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, eachSentence, missingSentence, settingShown,
                labels, inputCheck, networkCheck, false, fitsBranch, switching, checkPhrases, readCost,
                switchesDevices);
    }

    /** These hints with {@link #fitsBranch} set. */
    public NodeHints fittingBranches() {
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, eachSentence, missingSentence, settingShown,
                labels, inputCheck, networkCheck, savesMemory, true, switching, checkPhrases, readCost,
                switchesDevices);
    }

    /** These hints with {@code phrases} for {@link #switching}. */
    public NodeHints withSwitching(Switching phrases) {
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, eachSentence, missingSentence, settingShown,
                labels, inputCheck, networkCheck, savesMemory, fitsBranch, Optional.of(phrases), checkPhrases, readCost,
                switchesDevices);
    }

    /** These hints with {@code phrase} for output {@code output} in {@link #checkPhrases}. */
    public NodeHints withCheckPhrase(String output, Phrase phrase) {
        Map<String, Phrase> phrases = new HashMap<>(checkPhrases);
        phrases.put(output, phrase);
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, eachSentence, missingSentence, settingShown,
                labels, inputCheck, networkCheck, savesMemory, fitsBranch, switching, phrases, readCost,
                switchesDevices);
    }

    /** These hints with {@code checks} for {@link #readCost}. */
    public NodeHints readingFor(int checks) {
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, eachSentence, missingSentence, settingShown,
                labels, inputCheck, networkCheck, savesMemory, fitsBranch, switching, checkPhrases, checks,
                switchesDevices);
    }

    /** These hints with {@link #switchesDevices} set. */
    public NodeHints switchingDevices() {
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, eachSentence, missingSentence, settingShown,
                labels, inputCheck, networkCheck, savesMemory, fitsBranch, switching, checkPhrases, readCost, true);
    }
}
