---
navigation:
  title: Node editor
  icon: maxtech_storage:logic_controller
  parent: logic_controller.md
  position: 10
---

# Node editor

The node editor draws a graph as nodes and wires. Press **Edit** on the [Logic Controller](logic_controller.md)'s screen
to open it; it needs logic access.

Add nodes from the palette on the left (click or drag). Drag from a port to wire it: a wire joins an output to an input
of the same type (event, number, yes/no, item, label), and an input takes one wire. Select a node to set it in the
panel on the right: items by search or **Use held item** (`#tag` counts a tag), labels by name, sensor values by the
name the [sensor](sensor.md) lists.

**Save** (Ctrl+S) applies the graph. A red note on a node, such as an input that needs a wire, saves the graph but
pauses it. A graph holds <Config key="logic.maxNodes" /> nodes at most; Undo and Redo go back 100 steps.

Wires and nodes show live values, and the line at the bottom says how the last run went. The top bar has **History**,
**Simulate** and **Revert** (see [Testing rules](logic_controller.md#testing-rules)). A graph another player has open
opens read only.

## Sub-rules

Select nodes and press the sub-rule tool at the bottom left to fold them into one node: the wires that crossed the
selection become its inputs and outputs. Double-click the node to edit inside; the bar at the top leads back out, and
a click on its last part renames the sub-rule. Every rule on the network can use it from the palette's **Sub-rules**,
and a saved change inside reaches all of them. A sub-rule runs and costs exactly like the nodes it holds.

## Debugging

**Pause** in the top bar stops the rule: it takes no actions, and everyone in the editor sees it paused. **Step** runs
it once and marks the nodes that ran. The strip next to the tools at the bottom left holds the last
<Config key="logic.debugReplayRuns" /> runs; click or drag along it to see each run's values, and **Live** goes back.
Runs are kept only while the editor is open, and closing the last editor resumes a paused rule. **Resume** goes on
from the values as they are now; what happened while it was paused is not acted on.

## Notes and bends

The note tool at the bottom left adds a sticky note; double-click it to type, drag to move it, Del removes it.
Double-click a wire to bend it at that spot, drag the point to move it, and double-click the point to remove it. Notes
and bends are saved and exported with the rule and change nothing it does.
