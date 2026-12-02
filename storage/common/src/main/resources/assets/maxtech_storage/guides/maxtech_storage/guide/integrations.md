---
navigation:
  title: Integrations
  icon: maxtech_storage:wireless_terminal
  position: 120
---

# Integrations

Other mods add to Storage when installed. With AE2 or Refined Storage, a [network bridge](bridges.md) links their
networks with yours.

With Curios, carried gadgets also work from its slots: the <ItemLink id="maxtech_storage:restock_belt" /> in the belt
slot, and the <ItemLink id="maxtech_storage:wireless_terminal" />, <ItemLink id="maxtech_storage:crafting_tablet" />,
<ItemLink id="maxtech_storage:logic_remote" />, <ItemLink id="maxtech_storage:pocket_uplink" />,
<ItemLink id="maxtech_storage:portable_storage_cell" /> and <ItemLink id="maxtech_storage:universal_terminal" /> in the
charm slot.

Bind **Open a carried gadget** (controls, MaxTech Storage gadgets) to open one from a slot.

With Building Gadgets 2 or Construction Wands, a bound <ItemLink id="maxtech_storage:pocket_uplink" /> carried in the
inventory or a Curios slot supplies their blocks from its network, within wireless range. Each block taken costs the
network energy like any other take. Only those two mods take from the network this way; other mods that look into
carried items see nothing in the uplink.

With CC: Tweaked, a computer next to a <ItemLink id="maxtech_storage:storage_controller" /> sees it as the peripheral
`maxtech_storage:controller`. A program can list and count what the network holds (`list`, `getCount`,
`getCountByTag`), list what it can craft (`listCraftable`, `isCraftable`) and ask for a craft (`requestCraft`) and
follow it (`getJob`, `getJobs`). It cannot move or take items. The computer acts as the controller's owner, so the
network's [security rules](security.md) apply: viewing needs view access, crafting needs craft access, and a computer
without it gets an error. Crafts queue like a stock keeper's: at most the network's per-job maximum, behind players.
The optional `kind` argument is `item`, `fluid` or another resource type's id (`maxtech_lib:mekanism_chemical` for chemicals,
named by their own ids such as `mekanism:hydrogen`, counted in mB).
Computers and wired modems touching the controller act as its owner, so only land claims and protection keep others
out of reach. The server config `computercraft.enabled` turns the peripheral off.
