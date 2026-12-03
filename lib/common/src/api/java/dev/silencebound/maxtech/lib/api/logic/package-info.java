/**
 * The logic api: node types for MaxTech's rule engine and sensor readings, registered by any mod. A mod describes a
 * node with {@link LogicNodeType#builder} (ports, settings, palette category, lang keys, cost and memory) and, unless
 * it is one of MaxTech's built-in nodes, a {@link NodeBehaviour} the engine runs with a {@link NodeContext}. A
 * {@link SensorReading} names one number a sensor can read from a block, with no network involved. Both go into the
 * {@link LogicRegistry}.
 * <p>
 * Ids: MaxTech's built-in node ids are bare ({@code item_count}) and reserved for MaxTech forever; every other mod's
 * node ids are {@code namespace:path}. Saved rules name nodes by id, so an id never changes once released.
 * <p>
 * Registration window: during mod construction only. Lib freezes the registry at its common setup, which runs after
 * every mod's construction; a later {@code register} throws. Saved rules load with worlds, after that.
 * <p>
 * Threading: registration is thread-safe (mods construct in parallel); lookups are safe from any thread. Behaviours and
 * readings run on the server thread: rules run as tasks on their network's scheduler during the level tick, and sensors
 * read their targets there too.
 * <p>
 * A node reads what changes outside the rule through watches ({@link LogicWatch}, of a {@link LogicWatchKind} its mod
 * registers): the host subscribes to them and wakes the rule when one changes, so nothing polls.
 * <p>
 * Experimental (Lib 0.41.0; ADR-0023). Storage's Logic Controller is the host today: it runs every behaviour node and
 * carries out other mods' actions only when the controller's owner has the LOGIC access level on its network, and its
 * sensors read every registered reading ({@code reading.<namespace:path>}). How to add nodes and readings:
 * {@code docs/api/logic-addon.md}. Any type may change in a Lib minor version.
 */
@ApiStatus.Experimental
@NullMarked
package dev.silencebound.maxtech.lib.api.logic;

import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.NullMarked;
