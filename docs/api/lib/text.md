# `lib.api.text`

Part of the [Lib api inventory](../lib-1.0.md); labels as defined there.

| Package / type | Purpose | Label |
|---|---|---|
| **`lib.api.text`** `TextFit` | Fitting text with an ellipsis; pure Java, both sides. | experimental |
| `Tooltips`, `TooltipBuilder` | Item tooltips described once: rows in fixed groups (`TooltipSection`), stat rows with `TooltipIcon` glyphs, bars (`TooltipBar`, fluid bars), state lines (`TooltipState`), tier pips and Shift/Ctrl rows (`TooltipDetail`). `appendTo` gives every row as a plain text line (search, Jade, server); Lib's client draws those lines with icons, bars, headers and a key hint, and a themed builder in the accent frame (client option `tooltips.accentFrame`). Both sides. | experimental |
| `TooltipStack` | One cell of a content preview (`TooltipBuilder.preview`): an item or fluid, its name and amount. `comparesAs`/`compare` mark stats that show their difference to a held item of the same group (Lib 0.18.0). Both sides; drawn on the client only. | experimental |
| `TooltipLayout` | The finished rows Lib's client draws; mods only build it. | internal |
