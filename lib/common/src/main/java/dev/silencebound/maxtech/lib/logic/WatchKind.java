package dev.silencebound.maxtech.lib.logic;

import dev.silencebound.maxtech.lib.api.logic.LogicRegistry;
import dev.silencebound.maxtech.lib.api.logic.LogicWatchKind;

/**
 * What the core's own nodes watch ({@link Watch}): the world around the host and the host's rules, nothing of a
 * network. The host subscribes to each watch of a compiled graph and tells the evaluator when it changed
 * ({@link LogicEvaluator#changed}) or, for events, when it happened ({@link LogicEvaluator#signal}). Other mods' nodes
 * watch kinds of their own ({@link LogicWatchKind}).
 */
public enum WatchKind implements LogicWatchKind {
    /**
     * The redstone strength (0 to 15) into the devices labelled {@link Watch#label()}, or into the host block itself.
     */
    REDSTONE("redstone", false),
    /**
     * The host level's time of day and whether it is day, packed as {@code timeOfDay * 2 + (day ? 1 : 0)}:
     * {@link #packDaytime}. The day bit follows {@code Level.isBrightOutside()}; the host offers a new value only when
     * it flips, and every run reads the time afresh ({@link #volatileValue()}).
     */
    DAYTIME("daytime", false),
    /** The host level's weather: 0 clear, 1 rain, 2 thunder. */
    WEATHER("weather", false),
    /**
     * Players within {@link Watch#number()} blocks of a device labelled {@link Watch#label()} (or the host block when
     * empty). Looked at on a timer while a graph uses it; no event says a player moved.
     */
    PLAYERS_NEAR("players_near", false),
    /** The value of the host's shared variable {@link Watch#name()}; 0 while it has none. */
    VARIABLE("variable", false),
    /** Another graph of the host ran this one ("Run another rule"). A signal. */
    RULE_CALLED("rule_called", true),
    /**
     * The value (0 to 15) of the host's bundled redstone channel {@link Watch#number()} (a dye colour id), which the
     * redstone nodes' channel setting picks in place of a label. Storage's network channels are such a host's.
     */
    CHANNEL("channel", false);

    private final String id;
    private final boolean signal;

    WatchKind(String path, boolean signal) {
        this.id = "maxtech_lib:" + path;
        this.signal = signal;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public boolean signal() {
        return signal;
    }

    @Override
    public boolean volatileValue() {
        return this == DAYTIME;
    }

    /** Registers the core's kinds with Lib's logic registry; Lib calls it once while it is constructed. */
    public static void registerAll() {
        for (WatchKind kind : values()) {
            LogicRegistry.register(kind);
        }
    }

    /** A {@link #DAYTIME} value: {@code timeOfDay} (0 to 23999) and whether it is day. */
    public static long packDaytime(long timeOfDay, boolean day) {
        return timeOfDay * 2 + (day ? 1 : 0);
    }
}
