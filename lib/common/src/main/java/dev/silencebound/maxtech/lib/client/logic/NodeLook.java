package dev.silencebound.maxtech.lib.client.logic;

import dev.silencebound.maxtech.lib.api.logic.LogicCategory;
import dev.silencebound.maxtech.lib.api.logic.LogicNodeType;
import dev.silencebound.maxtech.lib.api.logic.LogicPort;
import dev.silencebound.maxtech.lib.api.logic.LogicPortType;
import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.NodeSettingsView;
import dev.silencebound.maxtech.lib.logic.LogicNode;
import dev.silencebound.maxtech.lib.logic.NodeCategory;
import dev.silencebound.maxtech.lib.logic.NodeSettings;
import dev.silencebound.maxtech.lib.logic.NodeType;
import dev.silencebound.maxtech.lib.logic.Port;
import dev.silencebound.maxtech.lib.logic.PortType;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What the node editor draws for a node: its palette category and the ports it shows with its settings, read from the
 * logic api's {@link LogicNodeType} ({@link LogicRegistry}) and its {@code PortShape}, so another mod's nodes draw with
 * their own ports and colours like MaxTech's. Every MaxTech node type is registered there too; a type the registry
 * lacks (a stand-in for an id nothing registers) falls back to its own ports. Allocates a settings view and sublists
 * for each call; the editor calls it when the graph changes, not per frame. Any thread.
 */
public final class NodeLook {
    private NodeLook() {
    }

    /** The api's description of {@code type}, or empty for an id nothing registers. */
    public static Optional<LogicNodeType> api(NodeType type) {
        return LogicRegistry.node(type.id());
    }

    /** {@code type}'s palette category. */
    public static LogicCategory category(NodeType type) {
        Optional<LogicNodeType> api = api(type);
        return api.isPresent() ? api.get().category() : category(type.category());
    }

    /** The api category of a palette heading. */
    public static LogicCategory category(NodeCategory category) {
        return switch (category) {
            case EVENTS -> LogicCategory.EVENTS;
            case READ -> LogicCategory.READ;
            case CHECK -> LogicCategory.CHECK;
            case REMEMBER -> LogicCategory.REMEMBER;
            case ACT -> LogicCategory.ACT;
            case TIME -> LogicCategory.TIME;
        };
    }

    /** The api port type of {@code type}. */
    public static LogicPortType portType(PortType type) {
        return switch (type) {
            case EVENT -> LogicPortType.EVENT;
            case NUMBER -> LogicPortType.NUMBER;
            case YES_NO -> LogicPortType.YES_NO;
            case ITEM -> LogicPortType.ITEM;
            case LABEL -> LogicPortType.LABEL;
            case LIST -> LogicPortType.LIST;
            case TEXT -> LogicPortType.TEXT;
        };
    }

    /** The rule core's port type of {@code type}, for the palette's wire filter and the type's lang keys. */
    public static PortType portType(LogicPortType type) {
        return switch (type) {
            case EVENT -> PortType.EVENT;
            case NUMBER -> PortType.NUMBER;
            case YES_NO -> PortType.YES_NO;
            case ITEM -> PortType.ITEM;
            case LABEL -> PortType.LABEL;
            case LIST -> PortType.LIST;
            case TEXT -> PortType.TEXT;
        };
    }

    /** The inputs {@code node} shows. */
    public static List<LogicPort> inputs(LogicNode<?> node) {
        return inputs(node.type(), node.settings());
    }

    /** The outputs {@code node} shows. */
    public static List<LogicPort> outputs(LogicNode<?> node) {
        return outputs(node.type(), node.settings());
    }

    /** The inputs a node of {@code type} with {@code settings} shows. */
    public static List<LogicPort> inputs(NodeType type, NodeSettings<?> settings) {
        Optional<LogicNodeType> api = api(type);
        return api.isPresent() ? api.get().inputs(view(api.get(), settings)) : ports(type.inputs(settings));
    }

    /** The outputs a node of {@code type} with {@code settings} shows. */
    public static List<LogicPort> outputs(NodeType type, NodeSettings<?> settings) {
        Optional<LogicNodeType> api = api(type);
        return api.isPresent() ? api.get().outputs(view(api.get(), settings)) : ports(type.outputs(settings));
    }

    /** The index of the port called {@code name} in {@code ports}, or -1. */
    public static int index(List<LogicPort> ports, String name) {
        for (int i = 0; i < ports.size(); i++) {
            if (ports.get(i).name().equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /** {@code settings} as the api type's port shape reads them: numbers clamped, unset ones at their default. */
    private static NodeSettingsView view(LogicNodeType type, NodeSettings<?> settings) {
        return new NodeSettingsView() {
            @Override
            public long number(String name) {
                return type.setting(name).map(
                        spec -> Math.clamp(settings.number(name).orElse(spec.defaultValue()), spec.min(), spec.max()))
                        .orElse(0L);
            }

            @Override
            public String text(String name) {
                return settings.text(name).orElse("");
            }

            @Override
            public boolean isSet(String name) {
                return settings.values().containsKey(name);
            }
        };
    }

    private static List<LogicPort> ports(List<Port> ports) {
        List<LogicPort> out = new ArrayList<>(ports.size());
        for (Port port : ports) {
            out.add(new LogicPort(port.name(), portType(port.type()), port.required(), port.fallback(),
                    port.nameKey()));
        }
        return out;
    }
}
