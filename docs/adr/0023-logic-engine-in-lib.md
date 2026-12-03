# ADR-0023: Logic engine in Lib

Date: 2026-12-03
Status: Accepted

## Context

Storage's logic (rules drawn as node graphs on a Logic Controller, sensors, about 37,500 lines) was Storage's alone.
Farms wants its machines in rules (a vat's progress), and later mods will too. Mods may use each other only through
Lib's api, so a Farms node could not register with Storage. Rules run on the network's scheduler on the server thread
and are a hot path (PRD §8.1): no polling, no allocation per run. Saved rules name nodes by id, so ids and the graph
format must not change.

## Options considered

1. **Keep logic in Storage.** No move; no other mod can add nodes or readings.
2. **Engine, editor and api in Lib; blocks stay in Storage (A).** One engine for every mod; Storage stays the only
   host with blocks. Lib grows by the engine and an api to keep stable.
3. **A separate MaxTech Logic mod with the blocks (B).** Logic without storage, but another mod to ship, and Storage's
   network nodes would need an api of their own.

## Decision

Option A (owner, 2026-12-03); B may follow after Storage's release if players want logic without storage.

- Lib holds the engine (`lib.logic`), the editor canvas and the api (`lib.api.logic`); Lib registers no blocks or items
  (ADR-0014). Storage keeps the controller, remote, sensors, recipes, research and guide pages, and is the host.
- Hybrid evaluator: MaxTech's core nodes keep the engine's `Op` switch; other mods' nodes, and Storage's network nodes,
  run through `NodeBehaviour` with a `NodeContext`.
- Ids: bare node ids stay MaxTech's built-in ones forever; every other mod uses `namespace:path`. One id space for
  built-in, addon and KubeJS script nodes. No alias layer; saves are untouched.
- The api is `@ApiStatus.Experimental` until a second host or Farms' use settles it.
- Other mods' actions run only when the controller's owner has at least LOGIC access on its network; an unowned
  controller runs none.
- While a rule evaluates, nodes get read-only services; only actions, after the run, get the host's action services.
- KubeJS script node types are registered by Lib's KubeJS plugin (`MaxtechLogicEvents.registerNodeTypes`, same names
  as before); Storage adds its `notice` and `ruleRan` events to the same group.
- Sensor readings (`SensorReading`) are one number from a block, no network; Storage's sensors read them as
  `reading.<namespace:path>`.

## Consequences

- Farms adds a node or reading with Lib's api alone, and it shows in Storage's controller when both are installed.
- Behaviour nodes cost a megamorphic call per run; the core's nodes keep the switch, and hot behaviours prepare their
  settings once (`prepare`) and set outputs by index.
- A mod's watch kind is only woken by a host that knows it; Storage's kinds are open to other mods' nodes.
- Storage imports Lib's internal logic packages, so each Storage release pins one Lib minor.
- Changing a released node id, setting name or reading id breaks saved rules; these are saved data.
