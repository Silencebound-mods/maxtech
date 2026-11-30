---
navigation:
  title: Create Stock Link
  icon: maxtech_storage:network_stock_link
  position: 121
item_ids:
  - maxtech_storage:network_stock_link
---

# Create Stock Link

With Create installed, a <ItemLink id="maxtech_storage:network_stock_link" /> lets Create's logistics use the network
as one inventory. Connect it to the network with cable, put a Create packager against it facing away, and put a Create
stock link on the packager. Stock Keepers and Stock Tickers on that frequency then list everything the network holds,
and orders leave the network as packages. Packages sent back to the packager unpack into the network.

Only a packager facing it can reach the network through it; hoppers and funnels get nothing. Use a
[port](ports.md) for those. Several stock links on one network count its items once.
