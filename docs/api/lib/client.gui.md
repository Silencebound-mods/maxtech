# `lib.api.client.gui`

Part of the [Lib api inventory](../lib-1.0.md); labels as defined there.

| Package / type | Purpose | Label |
|---|---|---|
| **`lib.api.client.gui`** | The Accent Frame look and its widgets for MaxTech screens, client only (ADR-0016). Moved from `lib.client.gui`, `lib.client.gui.accent` and `lib.text` in Lib 0.15.0 for Farms (FM1). | experimental |
| `Accent` | Palette (ARGB) and drawing: panels with a title tab, boxes, slots, bars, button faces, fitted text. | experimental |
| `AccentButton`, `IconButton`, `Icon` | Text buttons (normal and compact, toggles lit while on); icon buttons (plain, toggle, cycle) and what they show (sprite, glyph, swatch, item). | experimental |
| `AccentPanel`, `AccentInset`, `AccentRow`, `AccentTabRow` | A panel as a layout with content edges; a dark well; list rows; page tabs with badges. | experimental |
| `AccentReadout`, `AccentTag`, `AccentStatus`, `AccentToast`, `ScrollBar` | A label and value; a small tag; state colours and dots; an in-screen toast and a notice outside screens; the scroll bar. | experimental |
| **`lib.api.client.gui.input`** | Input values the GUI api passes to mod code, so no api signature names a 1.21.1 input stand-in (ADR-0020, Lib 0.29.0). Widget overrides of their base classes' input methods keep the game's events. | experimental |
| `ButtonPress` | What pressed a button: mouse button or key and the modifier keys (`hasShiftDown`, ...); `AccentButton.dynamic` passes one to its action. | experimental |
