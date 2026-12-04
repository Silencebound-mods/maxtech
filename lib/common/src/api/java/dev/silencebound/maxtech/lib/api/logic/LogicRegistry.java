package dev.silencebound.maxtech.lib.api.logic;

import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * The node types and sensor readings of this game session. Mods register during mod construction only, never in their
 * own common setup, which can run before or after Lib's: Lib freezes the registry at its common setup, which runs after
 * every mod's construction and before any world (and its saved rules) loads, and a later {@code register} throws.
 * Registration is thread-safe (mods construct in parallel); lookups never lock, are safe from any thread and allocate
 * nothing (a hit returns the same {@code Optional} every time).
 * <p>
 * One id space: every node id a saved rule can name is here, MaxTech's built-in nodes, other mods' nodes and pack
 * script nodes alike, so an id clash anywhere fails at registration.
 */
@ApiStatus.Experimental
public final class LogicRegistry {
    private static final LogicTable TABLE = new LogicTable();

    private LogicRegistry() {
    }

    /**
     * Registers {@code type} and returns it. Throws {@link IllegalStateException} after Lib's common setup, and
     * {@link IllegalArgumentException} for an id already registered, or a bare id or a type without a behaviour whose
     * owner is not {@code maxtech_storage} (every other mod, Farms included, uses {@code namespace:path} and a
     * behaviour).
     * <p>
     * The owner check is a convention, not a security boundary: the registry trusts the owner string the builder was
     * given, so a mod that claims {@code maxtech_storage} gets past it. It keeps honest mods from taking ids MaxTech
     * may add later.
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

    /**
     * Registers watch kind {@code kind} and returns it. Throws {@link IllegalStateException} after Lib's common setup,
     * and {@link IllegalArgumentException} for an id already registered or one without a namespace.
     */
    public static <W extends LogicWatchKind> W register(W kind) {
        TABLE.register(kind);
        return kind;
    }

    /** The watch kind registered under {@code id}, or empty. */
    public static Optional<LogicWatchKind> watchKind(String id) {
        return TABLE.watchKind(id);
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

    /**
     * Ends registration; Lib calls it at its common setup. Calling it again does nothing. Safe against a registration
     * running at the same time: that one either finishes first or throws. Lib closes script node registering
     * ({@code ScriptNodes.close}) as a separate common-setup task that may run in parallel with this one, so script
     * node types must also be registered during mod construction.
     */
    @ApiStatus.Internal
    public static void freeze() {
        TABLE.freeze();
    }

    /** Forgets node type {@code id}, so tests can register it again; throws after the freeze, so never in a game. */
    @ApiStatus.Internal
    public static void unregisterForTests(String id) {
        TABLE.unregister(id);
    }
}
