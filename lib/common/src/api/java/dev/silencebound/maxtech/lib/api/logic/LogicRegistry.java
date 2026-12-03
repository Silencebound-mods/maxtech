package dev.silencebound.maxtech.lib.api.logic;

import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * The node types and sensor readings of this game session. Mods register during mod construction only, never in their
 * own common setup, which can run before or after Lib's: Lib freezes the registry at its common setup, which runs after
 * every mod's construction and before any world (and its saved rules) loads, and a later {@code register} throws.
 * Registration is thread-safe (mods construct in parallel); lookups never lock and are safe from any thread.
 */
@ApiStatus.Experimental
public final class LogicRegistry {
    private static final LogicTable TABLE = new LogicTable();

    private LogicRegistry() {
    }

    /**
     * Registers {@code type} and returns it. Throws {@link IllegalStateException} after Lib's common setup, and
     * {@link IllegalArgumentException} for an id already registered or a bare id whose owner is not
     * {@code maxtech_storage} (every other mod, Farms included, uses {@code namespace:path}).
     */
    public static LogicNodeType register(LogicNodeType type) {
        return TABLE.register(type);
    }

    /**
     * Registers {@code reading} and returns it. Throws {@link IllegalStateException} after Lib's common setup and
     * {@link IllegalArgumentException} for an id already registered.
     */
    public static SensorReading register(SensorReading reading) {
        return TABLE.register(reading);
    }

    /** The node type registered under {@code id}, or empty. */
    public static Optional<LogicNodeType> node(String id) {
        return TABLE.node(id);
    }

    /** Every registered node type in registration order; an unmodifiable snapshot. */
    public static List<LogicNodeType> nodes() {
        return TABLE.nodes();
    }

    /** The sensor reading registered under {@code id}, or empty. */
    public static Optional<SensorReading> reading(ResourceLocation id) {
        return TABLE.reading(id);
    }

    /** Every registered sensor reading in registration order; an unmodifiable snapshot. */
    public static List<SensorReading> readings() {
        return TABLE.readings();
    }

    /** Whether registration is over (after Lib's common setup). */
    public static boolean isFrozen() {
        return TABLE.isFrozen();
    }

    /** Ends registration; Lib calls it at its common setup. Calling it again does nothing. */
    @ApiStatus.Internal
    public static void freeze() {
        TABLE.freeze();
    }
}
