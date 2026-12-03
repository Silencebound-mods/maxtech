package dev.silencebound.maxtech.lib.api.logic;

import java.util.function.Function;
import java.util.function.ToLongFunction;
import org.jetbrains.annotations.ApiStatus;

/**
 * One thing a node type watches ({@link LogicNodeType.Builder#watch}): a {@link LogicWatchKind} and where the watch's
 * item, label, name and number come from in a node's settings. The engine makes one watch per distinct kind, item,
 * label, name and number in a rule (nodes watching the same thing share it), and the host subscribes to it. The node
 * reads it by its index among its type's watches, in the order declared ({@link NodeContext#watched}).
 * <p>
 * The item comes from the item input or item, fluid or tag setting named {@link #item()}: the wired item, else the
 * setting. When that input takes its item while the rule runs (a For each's item, a rule call's item parameter or
 * another node's item output), the watch has no subscription: the host reads it for that item when the node asks. The
 * label comes from the label input or setting named {@link #label()}. {@link #name} and {@link #number} make the
 * watch's name and number from the node's settings when the rule is compiled.
 * <p>
 * Immutable and safe on any thread; the functions run on whatever thread compiles the rule and must be pure.
 */
@ApiStatus.Experimental
public final class LogicWatch {
    private final LogicWatchKind kind;
    private final String item;
    private final String label;
    private final Function<NodeSettingsView, String> name;
    private final ToLongFunction<NodeSettingsView> number;

    private LogicWatch(LogicWatchKind kind, String item, String label, Function<NodeSettingsView, String> name,
            ToLongFunction<NodeSettingsView> number) {
        this.kind = kind;
        this.item = item;
        this.label = label;
        this.name = name;
        this.number = number;
    }

    /** A watch of {@code kind} with no item, label, name or number. */
    public static LogicWatch of(LogicWatchKind kind) {
        return new LogicWatch(kind, "", "", LogicWatch::noName, LogicWatch::noNumber);
    }

    private static String noName(NodeSettingsView settings) {
        return "";
    }

    private static long noNumber(NodeSettingsView settings) {
        return 0;
    }

    /** This watch with its item from the item input or setting called {@code input}. */
    public LogicWatch item(String input) {
        return new LogicWatch(kind, input, label, name, number);
    }

    /** This watch with its label from the label input or setting called {@code input}. */
    public LogicWatch label(String input) {
        return new LogicWatch(kind, item, input, name, number);
    }

    /** This watch with its name made from the node's settings (a sensor value's id, say). */
    public LogicWatch name(Function<NodeSettingsView, String> fromSettings) {
        return new LogicWatch(kind, item, label, fromSettings, number);
    }

    /** This watch with its number made from the node's settings (a radius, a direction). */
    public LogicWatch number(ToLongFunction<NodeSettingsView> fromSettings) {
        return new LogicWatch(kind, item, label, name, fromSettings);
    }

    /** What is watched. */
    public LogicWatchKind kind() {
        return kind;
    }

    /** The item input or setting the watch's item comes from; empty for a watch without an item. */
    public String item() {
        return item;
    }

    /** The label input or setting the watch's label comes from; empty for a watch without a label. */
    public String label() {
        return label;
    }

    /** The watch's name for a node with {@code settings}; empty when the watch has none. */
    public String name(NodeSettingsView settings) {
        return name.apply(settings);
    }

    /** The watch's number for a node with {@code settings}; 0 when the watch has none. */
    public long number(NodeSettingsView settings) {
        return number.applyAsLong(settings);
    }

    @Override
    public String toString() {
        return kind.id();
    }
}
