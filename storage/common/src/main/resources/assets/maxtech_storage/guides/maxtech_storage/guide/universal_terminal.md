---
navigation:
  title: Universal wireless terminal
  icon: maxtech_storage:universal_terminal
  position: 59
item_ids:
  - maxtech_storage:universal_terminal
---

# Universal wireless terminal

The <ItemLink id="maxtech_storage:universal_terminal" /> is the wireless terminal, the
[crafting tablet](crafting_tablet.md) and the [pocket uplink](pocket_tools.md) in one item.

<RecipeFor id="maxtech_storage:universal_terminal" />

The recipe keeps what the three held: the network link, both charges (up to
<Config key="signal.wireless.energyCapacity" unit="MU" />; charge above that is lost), the uplink's switches and list, and the terminal's view
filters. Parts bound to different networks do not craft; rebind one first. It cannot be taken apart again.

- Use it to open the terminal. The rail's **Crafting grid** and **Uplink** rows open the other screens; their screens
  have buttons back.
- Range, research and energy follow the wireless terminal (see [signal](signal.md)); every screen spends
  <Config key="signal.wireless.energyPerOperation" unit="MU" /> per operation from the one charge.
- Carried in the inventory or a Curios charm slot, it does the uplink's overflow and magnet work.
