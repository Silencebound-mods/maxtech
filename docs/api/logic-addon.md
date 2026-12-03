# Adding logic nodes and sensor readings

How a mod adds its own nodes and sensor readings to MaxTech's logic engine with Lib's api jar alone (ADR-0023).
Everything named here is in `lib.api.logic` and is `@ApiStatus.Experimental`: any type may change in a Lib minor
version. Storage's GameTests `logic_api_*` do the same with the api only; Farms' gel vat reading
(`farms.vat.VatReadings`) is a real example.

## What Lib does and what the mod does

Lib owns the rule engine: graphs, the compiler, the evaluator and the editor canvas. A host runs it: Storage's Logic
Controller is the only host today. The host decides what a rule can reach (its services), wakes rules when something
they watch changes, charges their cost and carries out their actions.

The mod brings node types (`LogicNodeType`, with a `NodeBehaviour`), the watch kinds its nodes read (`LogicWatchKind`)
and sensor readings for its blocks (`SensorReading`). It registers them with `LogicRegistry` and adds lang texts.

## Registering

Register during your mod's construction, for example from static fields of a class your constructor loads. Lib freezes
the registry at its common setup, which runs after every mod's construction and before any world loads; a later
`register` throws `IllegalStateException`. Registration is thread-safe; lookups are safe from any thread.

Ids:

- Node ids are saved in rules and never change once released. MaxTech's built-in nodes have bare ids (`item_count`),
  reserved for them; every other mod uses `namespace:path` (`maxtech_farms:...`, `mymod:...`).
- Node ids, KubeJS script node ids and built-in ids share one id space; a clash throws `IllegalArgumentException` at
  registration.
- Watch kind ids are `namespace:path`. Sensor reading ids are `ResourceLocation`s and are saved in rules too.

## A node

```java
public final class MyNodes {
    static final LogicNodeType HALF = LogicRegistry.register(LogicNodeType.builder("mymod", "mymod:half")
            .category(LogicCategory.CHECK)
            .requiredInput("value", LogicPortType.NUMBER)
            .output("half", LogicPortType.NUMBER)
            .behaviour(context -> context.setNumber("half", context.number("value") / 2))
            .build());

    static void init() {
    }
}
```

Lang keys default to `gui.<namespace>.logic.node.<path>` for the name, `.desc`, `.sentence`, and `.port.<name>` and
`.setting.<name>` for ports and settings; `langPrefix` or `nameKey` override them. A node type with a behaviour has
number, yes/no, event, item, label, list and text ports, at most 16 a side, a cost of 1 to 64 checks and up to 64 memory slots.

The behaviour runs on the server thread, while a rule runs, at most once per node per run and only when an input or a
watch changed. It reads inputs, settings, memory and watches through the `NodeContext`, sets outputs and memory, and
must return quickly, allocate nothing and change nothing in the world. Work out per-node constants once in
`prepare(settings)` (it may run on the client, so it must be pure) and read them with `context.prepared()`. Output
indices from `LogicNodeType.outputIndex` let a hot node set outputs without name lookups. Throwing pauses the rule with
the message on the node; nothing the run asked for is done.

## Lists and texts

A list wire carries up to 64 entries, each a `NodeKey` with an amount (a server may allow fewer:
`context.listLimit()`); a text wire carries up to 256 characters. Read them with `context.list(name)` and
`context.text(name)`; write a list with `context.writeList(output)` (it starts empty, `add` returns false once full) and
a text with `context.setText(output, chars)`. The engine keeps one list or text per wire and reuses it, so keep nothing
from a list after the run; the nodes a wire feeds run only when its contents changed. Keys are the host's: put keys the
node read (`context.key`, another list's `key(i)`) into lists, never ones the node made.

## Watches

A node never polls. It declares what it reads with `Builder.watch(LogicWatch.of(kind).item("item").label("label"))`;
the host subscribes to each watch of a rule and wakes the rule when it changes. The node reads the value with
`context.watched(i)` or an event with `context.signalled(i)`, where `i` is the watch's index on the type.
`NodeBehaviour.matters(context, watch, value)` lets the host skip a run that a new value cannot change (a crossing
whose limit was not crossed).

A host offers only the kinds it knows: its value reads 0 and its event never comes in a host that does not. A mod can
read a host's kinds through `LogicRegistry.watchKind(id)` (Storage's are `maxtech_storage:<name>`); a kind of its own
needs a host that knows it.

## Actions and the access gate

A behaviour asks for an action with `context.act(action)`; it never changes the world itself. The host keeps the run's
actions and carries them out after the run finished without error, in the order asked, each equal action once
(make actions records). `NodeAction.replaces()` and `sameTarget()` make a later setting of the same target win.
`perform(services)` runs on the server thread with the host's services.

Storage's controller gates other mods' actions: they run only when the controller's owner has at least the LOGIC
access level on the controller's network, and never from an unowned controller or a simulating rule. A skipped action
shows a reason on the node. Mark action nodes with `actionPoints(n)`, charged per action like Storage's own.

## Services

`context.service(Type.class)` and `perform`'s `services.service(Type.class)` return what the host offers, or empty.
While a rule evaluates, nodes get read-only services only: Storage offers nothing that can change the world there.
Actions get the host's action services. A node or action that misses a service does nothing (or reads 0), so it works
in any host.

## Sensor readings

```java
public static final SensorReading PROGRESS = new SensorReading(
        ResourceLocation.fromNamespaceAndPath("mymod", "progress"), "gui.mymod.logic.reading.progress",
        state -> state.is(MyBlocks.MACHINE.get()),
        (level, pos, state, blockEntity) -> blockEntity instanceof MachineEntity machine ? machine.progress() : 0);
// in construction:
LogicRegistry.register(PROGRESS);
```

A reading is one number from the block in front of a sensor; it needs no network. `appliesTo` is asked when the
sensor's target changes, `read` on the server thread when the sensor reads (a block update, or its poll interval).
It must only read, return quickly and allocate nothing; throwing reads 0 and is logged once. A value that changes
without a block update (progress) is seen only as often as the sensor polls.

In Storage, a sensor lists the reading under the mod's namespace and rules name it `reading.<namespace:path>`
(`reading.maxtech_farms:vat_progress`). A rule naming a reading whose mod is gone reads 0.
