package dev.silencebound.maxtech.lib.logic;

import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * What the engine's compiler, cards and editor know of a node type that runs through a behaviour beyond what Lib's
 * logic api describes: whether its label may name another network, whether it takes an item while the rule runs, and
 * its extra sentences. The host mod that registers the type gives them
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
 */
public record NodeHints(boolean reachesNetworks, boolean takesRuntimeItem,
        Function<NodeSettings<?>, Optional<String>> sentence, Function<NodeSettings<?>, Optional<String>> eachSentence,
        Function<NodeSettings<?>, Optional<String>> missingSentence,
        BiPredicate<String, NodeSettings<?>> settingShown) {
    /** No hints: a plain behaviour type. */
    public static final NodeHints NONE = new NodeHints(false, false, settings -> Optional.empty(),
            settings -> Optional.empty(), settings -> Optional.empty(), (name, settings) -> true);

    /** These hints with {@link #reachesNetworks} set. */
    public NodeHints reachingNetworks() {
        return new NodeHints(true, takesRuntimeItem, sentence, eachSentence, missingSentence, settingShown);
    }

    /** These hints with {@link #takesRuntimeItem} set. */
    public NodeHints takingRuntimeItem() {
        return new NodeHints(reachesNetworks, true, sentence, eachSentence, missingSentence, settingShown);
    }

    /** These hints with {@code hook} for {@link #sentence}. */
    public NodeHints withSentence(Function<NodeSettings<?>, Optional<String>> hook) {
        return new NodeHints(reachesNetworks, takesRuntimeItem, hook, eachSentence, missingSentence, settingShown);
    }

    /** These hints with {@code hook} for {@link #eachSentence}. */
    public NodeHints withEachSentence(Function<NodeSettings<?>, Optional<String>> hook) {
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, hook, missingSentence, settingShown);
    }

    /** These hints with {@code hook} for {@link #missingSentence}. */
    public NodeHints withMissingSentence(Function<NodeSettings<?>, Optional<String>> hook) {
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, eachSentence, hook, settingShown);
    }

    /** These hints with {@code rule} for {@link #settingShown}. */
    public NodeHints withSettingShown(BiPredicate<String, NodeSettings<?>> rule) {
        return new NodeHints(reachesNetworks, takesRuntimeItem, sentence, eachSentence, missingSentence, rule);
    }
}
