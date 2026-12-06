package dev.silencebound.maxtech.lib.api.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.style.AccentTheme;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class TooltipBuilderTest {
    private static final Component USED = Component.literal("used");
    private static final Component KINDS = Component.literal("kinds");
    private static final Component PARTS = Component.literal("parts");
    private static final Component ID = Component.literal("id");
    private static final Component BOUND = Component.literal("bound");

    private static TooltipBuilder cell() {
        return Tooltips.builder(AccentTheme.LIB).bar(TooltipBar.STORAGE, USED, 3, 4).stat(TooltipIcon.KINDS, KINDS)
                .detail(TooltipDetail.SHIFT, b -> b.section(TooltipSection.ABOUT).line(PARTS))
                .detail(TooltipDetail.CTRL, b -> b.section(TooltipSection.ABOUT).line(ID));
    }

    @Test
    void textHasEveryRowInGroupOrderWithTheCallersComponents() {
        List<Component> lines = new ArrayList<>();
        cell().section(TooltipSection.STATE).state(TooltipState.OK, BOUND).appendTo(lines::add);
        assertEquals(5, lines.size());
        assertSame(PARTS, lines.get(0), "about comes first");
        assertSame(ID, lines.get(1));
        assertSame(USED, lines.get(2), "a bar's text is the caller's line");
        assertSame(KINDS, lines.get(3));
        assertEquals("bound", lines.get(4).getString());
        assertEquals(TextColor.fromRgb(TooltipState.OK.rgb()), lines.get(4).getStyle().getColor(), "state colour");
    }

    @Test
    void detailRestoresTheSectionAndLevel() {
        TooltipLayout layout = cell().line(BOUND).build();
        // BOUND went into stats again, at level 0.
        assertEquals(List.of(USED, KINDS, BOUND), texts(layout.rows(0)));
    }

    @Test
    void levelsHideRowsAndHintTheNextKey() {
        TooltipLayout layout = cell().build();
        List<TooltipLayout.Row> plain = layout.rows(0);
        assertEquals(3, plain.size());
        assertEquals(new TooltipLayout.Hint(TooltipDetail.SHIFT), plain.get(2));
        List<TooltipLayout.Row> shift = layout.rows(1);
        assertEquals(List.of(PARTS, USED, KINDS), texts(shift));
        assertEquals(new TooltipLayout.Hint(TooltipDetail.CTRL), shift.getLast());
        List<TooltipLayout.Row> ctrl = layout.rows(2);
        assertEquals(List.of(PARTS, ID, USED, KINDS), texts(ctrl));
        assertTrue(ctrl.stream().noneMatch(TooltipLayout.Hint.class::isInstance), "nothing left to hint");
    }

    @Test
    void headersOnlyWithThreeGroupsShown() {
        TooltipLayout two = Tooltips.builder().line(USED).section(TooltipSection.STATE).line(BOUND).build();
        assertTrue(two.rows(0).stream().noneMatch(TooltipLayout.Header.class::isInstance));
        TooltipLayout three = Tooltips.builder().line(USED).section(TooltipSection.STATE).line(BOUND)
                .section(TooltipSection.ABOUT, Component.literal("Parts")).line(PARTS).build();
        List<TooltipLayout.Row> rows = three.rows(0);
        assertEquals(6, rows.size());
        assertEquals("Parts", assertInstanceOf(TooltipLayout.Header.class, rows.get(0)).text().getString());
        TooltipLayout.Header stats = assertInstanceOf(TooltipLayout.Header.class, rows.get(2));
        assertEquals(TooltipSection.STATS.headerKey(),
                assertInstanceOf(TranslatableContents.class, stats.text().getContents()).getKey());
    }

    @Test
    void aHeaderShowsWithOnlyTwoGroups() {
        TooltipLayout layout = Tooltips.builder().line(USED).header(Component.literal("Per cycle"))
                .section(TooltipSection.STATE).line(BOUND).build();
        List<TooltipLayout.Row> rows = layout.rows(0);
        assertEquals(3, rows.size());
        assertEquals("Per cycle", assertInstanceOf(TooltipLayout.Heading.class, rows.get(1)).text().getString());
    }

    @Test
    void aHeaderReadsAsItsOwnTextLine() {
        List<Component> lines = new ArrayList<>();
        Tooltips.builder().line(USED).header(Component.literal("Per cycle")).appendTo(lines::add);
        assertEquals(List.of(USED.getString(), "Per cycle"), lines.stream().map(Component::getString).toList());
    }

    @Test
    void pairsAndTiersReadAsTextToo() {
        List<Component> lines = new ArrayList<>();
        Tooltips.builder().stat(TooltipIcon.ENERGY, Component.literal("Stored"), Component.literal("5 MU")).tier(9, 6)
                .tier(-1, 0).appendTo(lines::add);
        assertEquals(TooltipBuilder.STAT_KEY, key(lines.get(0)));
        assertEquals(TooltipBuilder.TIER_KEY, key(lines.get(1)));
        TranslatableContents tier = (TranslatableContents) lines.get(1).getContents();
        assertEquals(List.of(6, 6), List.of(tier.getArgs()), "clamped to the pips");
        TranslatableContents none = (TranslatableContents) lines.get(2).getContents();
        assertEquals(List.of(0, 1), List.of(none.getArgs()), "at least one pip");
    }

    @Test
    void anEmptyBuilderGivesNothing() {
        List<Component> lines = new ArrayList<>();
        Tooltips.builder().detail(TooltipDetail.SHIFT, b -> {
        }).appendTo(lines::add);
        assertTrue(lines.isEmpty());
    }

    @Test
    void levelsFollowTheKeys() {
        assertEquals(0, TooltipDetail.levelFor(false, false));
        assertEquals(1, TooltipDetail.levelFor(true, false));
        assertEquals(2, TooltipDetail.levelFor(false, true));
        assertEquals(2, TooltipDetail.levelFor(true, true));
    }

    @Test
    void iconsHavePixelsOnlyInside() {
        for (TooltipIcon icon : TooltipIcon.values()) {
            int count = 0;
            for (int y = 0; y < TooltipIcon.SIZE; y++) {
                for (int x = 0; x < TooltipIcon.SIZE; x++) {
                    count += icon.pixel(x, y) ? 1 : 0;
                }
            }
            assertTrue(count > 10, icon.name() + " is drawn");
            assertFalse(icon.pixel(-1, 0) || icon.pixel(TooltipIcon.SIZE, 0), icon.name());
        }
        assertTrue(TooltipIcon.FLUID.pixel(3, 0), "the drop's tip");
        assertFalse(TooltipIcon.FLUID.pixel(0, 0));
    }

    private static final ResourceLocation CELLS = ResourceLocation.fromNamespaceAndPath("test", "cells");

    private static TooltipLayout compared(ResourceLocation group, long bytes, long cost) {
        return Tooltips.builder().comparesAs(group).line(USED).compare("bytes", bytes).line(KINDS)
                .compare("cost", cost, false).line(PARTS).build();
    }

    @Test
    void differencesAreSignedAndJudgedBySide() {
        TooltipLayout big = compared(CELLS, 4096, 5);
        List<TooltipLayout.Difference> differences = big.differences(compared(CELLS, 1024, 2));
        assertEquals(2, differences.size());
        TooltipLayout.Difference bytes = differences.get(0);
        assertSame(big.comparisons().get(0).row(), bytes.row(), "drawn on the hovered item's row");
        assertEquals(3072, bytes.delta());
        assertTrue(bytes.better(), "more bytes is better");
        assertEquals(3, differences.get(1).delta());
        assertFalse(differences.get(1).better(), "a higher cost is worse");
        assertFalse(compared(CELLS, 1024, 9).differences(big).get(0).better(), "fewer bytes is worse");
    }

    @Test
    void equalStatsAndOtherGroupsShowNothing() {
        TooltipLayout cell = compared(CELLS, 4096, 5);
        assertEquals(1, cell.differences(compared(CELLS, 4096, 4)).size(), "equal bytes left out");
        assertTrue(cell.differences(compared(ResourceLocation.fromNamespaceAndPath("test", "other"), 1, 1)).isEmpty());
        TooltipLayout plain = Tooltips.builder().line(USED).compare("bytes", 1).build();
        assertTrue(plain.comparisons().isEmpty(), "no group, nothing compares");
        assertTrue(plain.differences(cell).isEmpty());
        assertTrue(cell.differences(plain).isEmpty());
        TooltipLayout bytesOnly = Tooltips.builder().comparesAs(CELLS).line(USED).compare("bytes", 1).build();
        assertEquals(1, cell.differences(bytesOnly).size(), "a stat the other lacks is left out");
    }

    @Test
    void differencesSaturate() {
        assertEquals(Long.MAX_VALUE, TooltipLayout.difference(Long.MAX_VALUE, -1));
        assertEquals(Long.MIN_VALUE, TooltipLayout.difference(Long.MIN_VALUE, 1));
        assertEquals(-5, TooltipLayout.difference(-2, 3));
    }

    @Test
    void compareNeedsARowBeforeIt() {
        assertThrows(IllegalStateException.class, () -> Tooltips.builder().compare("bytes", 1));
    }

    @Test
    void aPreviewWithoutStacksIsItsMoreLine() {
        List<Component> lines = new ArrayList<>();
        Tooltips.builder().line(USED).section(TooltipSection.CONTENTS).preview(List.of(), 3).preview(List.of(), 0)
                .appendTo(lines::add);
        assertEquals(2, lines.size(), "nothing for no kinds");
        assertEquals(TooltipBuilder.PREVIEW_MORE_KEY, key(lines.get(1)));
        assertEquals(List.of(3), List.of(((TranslatableContents) lines.get(1).getContents()).getArgs()));
    }

    @Test
    void contentsComeBetweenStatsAndState() {
        TooltipLayout layout = Tooltips.builder().section(TooltipSection.STATE).line(BOUND)
                .section(TooltipSection.CONTENTS).line(PARTS).section(TooltipSection.STATS).line(USED).build();
        assertEquals(List.of(USED, PARTS, BOUND), layout.texts());
    }

    @Test
    void tagsMetersAndChipsAreRowsAndReadableText() {
        Component cls = Component.literal("CLASS I");
        Component growth = Component.literal("Growth");
        Component gen = Component.literal("Generation");
        Component four = Component.literal("4");
        List<TooltipChip> traits = List.of(TooltipChip.of(TooltipIcon.CLOVER, Component.literal("Lucky"), 0x55FF55),
                TooltipChip.of(Component.literal("Hardy"), 0xFFAA00));
        TooltipBuilder builder = Tooltips.builder().tag(cls, 0x55FF55).meter(gen, 3, 10, 0x9B8CF0)
                .meter(growth, four, 4, 10, 0x5CE08A).chips(traits);
        List<TooltipLayout.Row> rows = builder.build().rows(0);
        TooltipLayout.Tag tag = assertInstanceOf(TooltipLayout.Tag.class, rows.get(0));
        assertEquals(0xFF55FF55, tag.argb(), "opaque");
        TooltipLayout.Meter plain = assertInstanceOf(TooltipLayout.Meter.class, rows.get(1));
        assertEquals(3, plain.lit());
        assertEquals(10, plain.cells());
        assertEquals(null, plain.value());
        TooltipLayout.Meter valued = assertInstanceOf(TooltipLayout.Meter.class, rows.get(2));
        assertSame(four, valued.value());
        TooltipLayout.Chips chips = assertInstanceOf(TooltipLayout.Chips.class, rows.get(3));
        assertEquals(traits, chips.chips());

        List<Component> lines = new ArrayList<>();
        builder.appendTo(lines::add);
        assertEquals(4, lines.size());
        assertEquals("CLASS I", lines.get(0).getString());
        assertEquals(TextColor.fromRgb(0x55FF55), lines.get(0).getStyle().getColor(), "a tag reads in its colour");
        assertEquals(TooltipBuilder.METER_KEY, key(lines.get(1)));
        TranslatableContents meter = (TranslatableContents) lines.get(1).getContents();
        assertEquals(List.of(gen, 3, 10), List.of(meter.getArgs()));
        assertEquals(TooltipBuilder.STAT_KEY, key(lines.get(2)), "a meter with a value reads label: value");
        assertEquals("Lucky, Hardy", lines.get(3).getString());
        assertEquals(TextColor.fromRgb(0xFFAA00), lines.get(3).getSiblings().get(2).getStyle().getColor(),
                "each chip in its colour");
    }

    @Test
    void metersClampAndEmptyChipsAddNothing() {
        TooltipLayout layout = Tooltips.builder().meter(USED, 30, 99, 0).meter(KINDS, -2, 0, 0).chips(List.of())
                .build();
        List<TooltipLayout.Row> rows = layout.rows(0);
        assertEquals(2, rows.size());
        TooltipLayout.Meter big = (TooltipLayout.Meter) rows.get(0);
        assertEquals(TooltipBuilder.METER_MAX_CELLS, big.cells());
        assertEquals(TooltipBuilder.METER_MAX_CELLS, big.lit());
        TooltipLayout.Meter none = (TooltipLayout.Meter) rows.get(1);
        assertEquals(1, none.cells(), "at least one cell");
        assertEquals(0, none.lit());
    }

    @Test
    void tagsAndChipsDoNotCompare() {
        TooltipBuilder builder = Tooltips.builder().comparesAs(CELLS).tag(USED, 0xFFFFFF);
        assertThrows(IllegalStateException.class, () -> builder.compare("tag", 1));
        builder.meter(KINDS, 1, 2, 0).compare("meter", 1);
        assertEquals(1, builder.build().comparisons().size());
    }

    @Test
    void chancesReadAsShortPercents() {
        assertEquals("80", TooltipBuilder.percent(0.8));
        assertEquals("95", TooltipBuilder.percent(0.95));
        assertEquals("12.5", TooltipBuilder.percent(0.125));
        assertEquals("100", TooltipBuilder.percent(1));
        assertEquals("0", TooltipBuilder.percent(0));
        assertEquals("<0.1", TooltipBuilder.percent(0.0001), "a chance never reads 0");
        assertEquals("99.9", TooltipBuilder.percent(0.9999), "an uncertain drop never reads 100");
        assertEquals("100", TooltipBuilder.percent(3), "clamped");
        assertEquals("0", TooltipBuilder.percent(Double.NaN));
    }

    @Test
    void dropsAndChecksReadAsPlainText() {
        Language previous = Language.getInstance();
        Language.inject(new Language() {
            private final Map<String, String> words = Map.of(TooltipBuilder.DROP_KEY, "%s %s",
                    TooltipBuilder.DROP_CHANCE_KEY, "%s %s (%s)", TooltipBuilder.RANGE_KEY, "%s–%s",
                    TooltipBuilder.PERCENT_KEY, "%s%%");

            @Override
            public String getOrDefault(String key, String fallback) {
                return words.getOrDefault(key, fallback);
            }

            @Override
            public boolean has(String key) {
                return words.containsKey(key);
            }

            @Override
            public boolean isDefaultRightToLeft() {
                return false;
            }

            @Override
            public FormattedCharSequence getVisualOrder(FormattedText text) {
                return FormattedCharSequence.EMPTY;
            }
        });
        try {
            List<Component> lines = new ArrayList<>();
            Tooltips.builder().drop(icon(), Component.literal("Leather"), 0, 2, 0.8)
                    .drop(icon(), Component.literal("Beef"), 3, 1)
                    .check(true, Component.literal("Class III researched"))
                    .check(false, Component.literal("Stability 5+")).appendTo(lines::add);
            assertEquals("Leather 0–2 (80%)", lines.get(0).getString());
            assertEquals("Beef 3", lines.get(1).getString(), "max below min is a fixed count");
            assertEquals("✔ Class III researched", lines.get(2).getString());
            assertEquals("✘ Stability 5+", lines.get(3).getString());
        } finally {
            Language.inject(previous);
        }
    }

    @Test
    void metRequirementsAreDimmedAndGlyphsKeepTheirColour() {
        List<Component> lines = new ArrayList<>();
        Component own = Component.literal("gold").withColor(0xFFAA00);
        Tooltips.builder().check(true, Component.literal("met")).check(false, Component.literal("missing"))
                .check(true, own).appendTo(lines::add);
        List<Component> met = lines.get(0).getSiblings();
        assertEquals(TextColor.fromRgb(0x5CE08A), met.get(0).getStyle().getColor(), "the tick is green");
        assertEquals(TextColor.fromRgb(0x7A8088), met.get(2).getStyle().getColor(), "a met line is dimmed");
        List<Component> missing = lines.get(1).getSiblings();
        assertEquals(TextColor.fromRgb(0xE05A5A), missing.get(0).getStyle().getColor(), "the cross is red");
        assertEquals(TextColor.fromRgb(0xFFFFFF), missing.get(2).getStyle().getColor(), "a missing line is white");
        assertSame(own, lines.get(2).getSiblings().get(2), "the caller's colour wins");
        List<TooltipLayout.Row> rows = Tooltips.builder().check(true, own).build().rows(0);
        assertEquals(new TooltipLayout.Check(true, own), rows.get(0));
    }

    @Test
    void dropsCarryTheirAmountAndChance() {
        List<TooltipLayout.Row> rows = Tooltips.builder().drop(icon(), USED, -3, 2, 1.7).drop(icon(), KINDS, 1, 1)
                .build().rows(0);
        TooltipLayout.Drop ranged = assertInstanceOf(TooltipLayout.Drop.class, rows.get(0));
        assertEquals(TooltipBuilder.RANGE_KEY, key(ranged.amount()));
        assertEquals(List.of(0, 2), List.of(((TranslatableContents) ranged.amount().getContents()).getArgs()));
        assertEquals(1.0, ranged.share(), "clamped");
        assertNotNull(ranged.chance());
        TooltipLayout.Drop fixed = assertInstanceOf(TooltipLayout.Drop.class, rows.get(1));
        assertEquals("1", fixed.amount().getString());
        assertNull(fixed.chance(), "no bar without a chance");
        assertThrows(IllegalStateException.class,
                () -> Tooltips.builder().comparesAs(CELLS).drop(icon(), USED, 1, 1).compare("drop", 1));
    }

    /** No stack: ItemStack can't load without the game bootstrapped (plain JUnit); a null icon is an empty slot. */
    private static @Nullable ItemStack icon() {
        return null;
    }

    private static String key(Component line) {
        return ((TranslatableContents) line.getContents()).getKey();
    }

    private static List<Component> texts(List<TooltipLayout.Row> rows) {
        List<Component> texts = new ArrayList<>();
        for (TooltipLayout.Row row : rows) {
            switch (row) {
                case TooltipLayout.Text text -> texts.add(text.text());
                case TooltipLayout.IconLine line -> texts.add(line.text());
                case TooltipLayout.Bar bar -> texts.add(bar.text());
                default -> {
                }
            }
        }
        return texts;
    }
}
