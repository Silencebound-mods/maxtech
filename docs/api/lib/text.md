# `lib.api.text`

Part of the [Lib api inventory](../lib-1.0.md); labels as defined there.

| Package / type | Purpose | Label |
|---|---|---|
| **`lib.api.text`** `TextFit` | Fitting text with an ellipsis; pure Java, both sides. | experimental |
| `Tooltips`, `TooltipBuilder` | Item tooltips described once: rows in fixed groups (`TooltipSection`), stat rows with `TooltipIcon` glyphs, bars (`TooltipBar`, fluid bars), state lines (`TooltipState`), tier pips and Shift/Ctrl rows (`TooltipDetail`). `appendTo` gives every row as a plain text line (search, Jade, server); Lib's client draws those lines with icons, bars, headers and a key hint, and a themed builder in the accent frame (client option `tooltips.accentFrame`). Both sides. | experimental |
| `TooltipStack` | One cell of a content preview (`TooltipBuilder.preview`): an item or fluid, its name and amount. `comparesAs`/`compare` mark stats that show their difference to a held item of the same group (Lib 0.18.0). Both sides; drawn on the client only. | experimental |
| `TooltipPortrait` | A picture beside a tooltip's rows (`TooltipBuilder.portrait`, Lib 0.50.0): a mob of an entity type (falls back to an item, by default its spawn egg), an item or a block state, 52 x 66 by default. With one, the drawn tooltip is a card: the portrait at the top left, the name and every row to its right. Client-drawn only. | experimental |
| `TooltipChip` | One chip of `TooltipBuilder.chips` (Lib 0.50.0): text and an optional `TooltipIcon` glyph in a frame of its colour. `tag` and `meter` rows need no type of their own. | experimental |
| `TooltipBuilder.header` | A dim title row with a hairline, always drawn where it is placed (Lib 0.52.0); in a card under the portrait at full width. Drawn with a 3 px gap above unless it is the first row. Text-only: its own line. Both sides; drawn on the client only. | experimental |
| `TooltipBuilder.drop`, `check` | One drop per line (item icon, name, amount, optional chance bar) and requirement lines with a `TICK` or `CROSS` glyph (Lib 0.51.0). Both sides; drawn on the client only. | experimental |
| `TooltipLayout` | The finished rows Lib's client draws; mods only build it. | internal |

## Cards: portrait, tag, meters, chips

```java
Tooltips.builder()
        .portrait(TooltipPortrait.entity(EntityType.COW))
        .tag(Component.translatable(CLASS_KEY, "I"), 0x55FF55)
        .meter(Component.translatable(GENERATION_KEY), 3, 10, 0x9B8CF0)
        .meter(Component.translatable(GROWTH_KEY), Component.literal("4"), 4, 10, 0x5CE08A)
        .chips(List.of(TooltipChip.of(TooltipIcon.CLOVER, Component.translatable(LUCKY_KEY), 0x55FF55)))
        .appendTo(lines);
```

- **Portrait:** a 52 x 66 box (`size(w, h)` changes it) with the item's name and every row 6 px to its right; the card is as tall as the portrait or the rows. A mob is made once per type and client level and kept unmoving, turned three quarters; a type that can't be made, isn't a living entity or whose renderer throws once shows the portrait's item instead. Lines other mods add after the builder's rows stay below the card, full width. Without rows there is no card.
- **Tag:** text in its colour, 5 px in, in a 1 px frame on the colour darkened to 22 %; 11 px tall with 1 px below.
- **Meter:** the label grey, then an optional value and 1 to 20 cells (3 x 5, 1 px apart) at the right edge, the first `lit` in the colour.
- **Chips:** 11 px tall, 2 px apart, with 2 px above and below the row; fill is the colour darkened to 28 %; a glyph sits 2 px in with 1 px of fill above and below, drawn in the chip's colour.
- **Text-only views:** a tag is its text in its colour, a meter "label: lit / cells" or "label: value", chips one line of their texts in their colours between commas; the portrait adds nothing.

## Drops and requirements

```java
Tooltips.builder()
        .portrait(TooltipPortrait.entity(EntityType.COW))
        .drop(new ItemStack(Items.LEATHER), Items.LEATHER.getDescription(), 0, 2, 0.8)
        .drop(new ItemStack(Items.BEEF), Items.BEEF.getDescription(), 1, 3, 1)
        .check(true, Component.translatable(RESEARCHED_KEY, "III"))
        .check(false, Component.translatable(STABILITY_KEY, 5))
        .appendTo(lines);
```

- **Drop:** an 18 px row: the item in an 18 x 18 slot, the name 21 px in, the amount grey at the right edge ("1", or "0–2" from `min` to `max`). With a chance (0 to 1) a 4 px bar under the name, filled to it, and the percent after it, 4 px apart; amber below 1, green at 1. Without one, no bar. A null icon leaves the slot empty; a negative `min` counts as 0 and a `max` below `min` as `min`. A name or requirement too wide for the screen (half of it, less 20 px) ends with an ellipsis. The row is at least 21 + 56 px wide with a chance. In a card the first drop and every row after it sit under the portrait at the card's full width.
- **Chance text:** whole percents as they are ("80%"), else to a tenth ("12.5%"); never "0%" for a chance above 0 ("<0.1%") or "100%" below 1 ("99.9%").
- **Requirement:** a `TICK` (green) or `CROSS` (red) glyph, 3 px, then the text: met lines dimmed (`#7A8088`), unmet ones white, unless the text has its own colour.
- **Text-only views:** a drop is "Leather 0–2 (80%)" (or "Beef 1–3" without a chance), grey where the name has no colour; a requirement "✔ Class III researched" or "✘ Stability 5+", the mark in the glyph's colour, the text dimmed or white as drawn.
