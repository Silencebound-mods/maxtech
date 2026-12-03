package dev.silencebound.maxtech.lib.api.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;

/**
 * The tables behind {@link LogicRegistry}, an instance so tests start empty. Registering locks; lookups read a
 * concurrent map or a list copied on each registration (registration happens only while the game starts).
 */
final class LogicTable {
    /**
     * The one mod that may register bare node ids (its built-in nodes) and types without a behaviour (those and pack
     * script nodes, which its engine runs itself). Every other mod uses {@code namespace:path} and a behaviour.
     */
    static final String BARE_ID_OWNER = "maxtech_storage";

    // Each entry's Optional is made once, so a hit allocates nothing.
    private final Map<String, Optional<LogicNodeType>> nodes = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, Optional<SensorReading>> readings = new ConcurrentHashMap<>();
    private final Map<String, Optional<LogicWatchKind>> watchKinds = new ConcurrentHashMap<>();
    private volatile List<LogicNodeType> nodeOrder = List.of();
    private volatile List<SensorReading> readingOrder = List.of();
    private volatile boolean frozen;

    synchronized LogicNodeType register(LogicNodeType type) {
        checkOpen("node type " + type.id());
        if (type.bare() && !type.owner().equals(BARE_ID_OWNER)) {
            throw new IllegalArgumentException("Node id " + type.id() + " of " + type.owner() + " needs a namespace ("
                    + type.owner() + ":" + type.id() + "); only " + BARE_ID_OWNER + " may use bare ids");
        }
        if (type.behaviour().isEmpty() && !type.owner().equals(BARE_ID_OWNER)) {
            throw new IllegalArgumentException("Node type " + type.id() + " has no behaviour");
        }
        if (nodes.containsKey(type.id())) {
            throw new IllegalArgumentException("Node type " + type.id() + " is registered twice");
        }
        nodes.put(type.id(), Optional.of(type));
        nodeOrder = append(nodeOrder, type);
        return type;
    }

    synchronized SensorReading register(SensorReading reading) {
        checkOpen("sensor reading " + reading.id());
        if (readings.containsKey(reading.id())) {
            throw new IllegalArgumentException("Sensor reading " + reading.id() + " is registered twice");
        }
        readings.put(reading.id(), Optional.of(reading));
        readingOrder = append(readingOrder, reading);
        return reading;
    }

    synchronized void register(LogicWatchKind kind) {
        checkOpen("watch kind " + kind.id());
        if (!LogicNodeType.NAMESPACED_ID.matcher(kind.id()).matches()) {
            throw new IllegalArgumentException("Watch kind " + kind.id() + " needs a namespace (mymod:my_kind)");
        }
        if (watchKinds.containsKey(kind.id())) {
            throw new IllegalArgumentException("Watch kind " + kind.id() + " is registered twice");
        }
        watchKinds.put(kind.id(), Optional.of(kind));
    }

    Optional<LogicWatchKind> watchKind(String id) {
        return watchKinds.getOrDefault(id, Optional.empty());
    }

    Optional<LogicNodeType> node(String id) {
        return nodes.getOrDefault(id, Optional.empty());
    }

    List<LogicNodeType> nodes() {
        return nodeOrder;
    }

    Optional<SensorReading> reading(ResourceLocation id) {
        return readings.getOrDefault(id, Optional.empty());
    }

    List<SensorReading> readings() {
        return readingOrder;
    }

    boolean isFrozen() {
        return frozen;
    }

    // Locks like register, so a registration running while Lib freezes finishes before the freeze, never after.
    synchronized void freeze() {
        frozen = true;
    }

    /** Forgets node type {@code id} before the freeze; tests only. Throws after the freeze. */
    synchronized void unregister(String id) {
        checkOpen("removal of " + id);
        if (nodes.remove(id) != null) {
            List<LogicNodeType> kept = new ArrayList<>(nodeOrder.size());
            for (LogicNodeType type : nodeOrder) {
                if (!type.id().equals(id)) {
                    kept.add(type);
                }
            }
            nodeOrder = List.copyOf(kept);
        }
    }

    private void checkOpen(String what) {
        if (frozen) {
            throw new IllegalStateException("Logic registration is over (Lib's common setup); register the " + what
                    + " during mod construction");
        }
    }

    private static <T> List<T> append(List<T> list, T item) {
        List<T> copy = new ArrayList<>(list.size() + 1);
        copy.addAll(list);
        copy.add(item);
        return List.copyOf(copy);
    }
}
