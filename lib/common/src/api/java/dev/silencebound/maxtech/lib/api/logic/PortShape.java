package dev.silencebound.maxtech.lib.api.logic;

import java.util.List;
import java.util.function.IntUnaryOperator;
import org.jetbrains.annotations.ApiStatus;

/**
 * Which of its declared ports a node shows with given settings: all of them for most types, the first few for a node
 * whose size is a setting (a step sequence), or one output a choice picks (a constant of a chosen kind). A port's
 * position among the declared ones never depends on the settings, so saved wires stay valid. Implementations are
 * immutable, safe on any thread and return sublists of the declared ports; they are not called per run.
 */
@ApiStatus.Experimental
public interface PortShape {
    /** Every declared port, whatever the settings. */
    PortShape ALL = new PortShape() {
    };

    /** The inputs a node of {@code type} with {@code settings} shows; all declared ones by default. */
    default List<LogicPort> inputs(LogicNodeType type, NodeSettingsView settings) {
        return type.inputs();
    }

    /** The outputs a node of {@code type} with {@code settings} shows; all declared ones by default. */
    default List<LogicPort> outputs(LogicNodeType type, NodeSettingsView settings) {
        return type.outputs();
    }

    /**
     * The first {@code inputs.applyAsInt(n)} inputs and first {@code outputs.applyAsInt(n)} outputs, where {@code n} is
     * number setting {@code setting} (each count capped at the declared ports).
     */
    static PortShape leading(String setting, IntUnaryOperator inputs, IntUnaryOperator outputs) {
        return new PortShape() {
            @Override
            public List<LogicPort> inputs(LogicNodeType type, NodeSettingsView settings) {
                return first(type.inputs(), inputs.applyAsInt((int) settings.number(setting)));
            }

            @Override
            public List<LogicPort> outputs(LogicNodeType type, NodeSettingsView settings) {
                return first(type.outputs(), outputs.applyAsInt((int) settings.number(setting)));
            }
        };
    }

    /**
     * Every input, and the one output at the index of choice setting {@code setting}'s value among its choices (the
     * setting's default index when unset or unknown). The type declares one output per choice, in choice order.
     */
    static PortShape chosenOutput(String setting) {
        return new PortShape() {
            @Override
            public List<LogicPort> outputs(LogicNodeType type, NodeSettingsView settings) {
                int index = type.setting(setting).map(spec -> {
                    int at = spec.choices().indexOf(settings.text(setting));
                    return at < 0 ? (int) spec.defaultValue() : at;
                }).orElse(0);
                return type.outputs().subList(Math.clamp(index, 0, type.outputs().size() - 1),
                        Math.clamp(index + 1, 1, type.outputs().size()));
            }
        };
    }

    private static List<LogicPort> first(List<LogicPort> ports, int count) {
        return ports.subList(0, Math.clamp(count, 0, ports.size()));
    }
}
