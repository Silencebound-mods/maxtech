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
    /** The one mod that may register bare node ids: its built-in nodes. Every other mod uses {@code namespace:path}. */
    static final String BARE_ID_OWNER = "maxtech_storage";

    private final Map<String, LogicNodeType> nodes = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, SensorReading> readings = new ConcurrentHashMap<>();
    private volatile List<LogicNodeType> nodeOrder = List.of();
    private volatile List<SensorReading> readingOrder = List.of();
    private volatile boolean frozen;

    synchronized LogicNodeType register(LogicNodeType type) {
        checkOpen("node type " + type.id());
        if (type.bare() && !type.owner().equals(BARE_ID_OWNER)) {
            throw new IllegalArgumentException("Node id " + type.id() + " of " + type.owner() + " needs a namespace ("
                    + type.owner() + ":" + type.id() + "); only " + BARE_ID_OWNER + " may use bare ids");
        }
        if (nodes.containsKey(type.id())) {
            throw new IllegalArgumentException("Node type " + type.id() + " is registered twice");
        }
        nodes.put(type.id(), type);
        nodeOrder = append(nodeOrder, type);
        return type;
    }

    synchronized SensorReading register(SensorReading reading) {
        checkOpen("sensor reading " + reading.id());
        if (readings.containsKey(reading.id())) {
            throw new IllegalArgumentException("Sensor reading " + reading.id() + " is registered twice");
        }
        readings.put(reading.id(), reading);
        readingOrder = append(readingOrder, reading);
        return reading;
    }

    Optional<LogicNodeType> node(String id) {
        return Optional.ofNullable(nodes.get(id));
    }

    List<LogicNodeType> nodes() {
        return nodeOrder;
    }

    Optional<SensorReading> reading(ResourceLocation id) {
        return Optional.ofNullable(readings.get(id));
    }

    List<SensorReading> readings() {
        return readingOrder;
    }

    boolean isFrozen() {
        return frozen;
    }

    void freeze() {
        frozen = true;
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
