package dev.silencebound.maxtech.storage.display.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.storage.display.ScreenRows;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Bar;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Colour;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Icon;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Kind;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Light;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Operand;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Problem;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Slot;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Style;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Text;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Value;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The template parser both sides share: placeholders, formatting, limits and every problem it reports. */
class DisplayTemplateTest {
    private static final Set<String> ITEMS = Set.of("minecraft:iron_ingot", "minecraft:diamond", "mod:gear");

    private static DisplayTemplate parse(String text) {
        return DisplayTemplate.parse(text, 24, 32, ITEMS::contains);
    }

    private static Problem only(String text) {
        List<Problem> problems = parse(text).problems();
        assertEquals(1, problems.size(), problems.toString());
        return problems.getFirst();
    }

    @Test
    void readsEveryPlaceholder() {
        DisplayTemplate template = parse("""
                {count iron_ingot} {count #c:ingots/iron} {rate diamond 5m} {rate #logs}
                {top 3} {bytes used} {bytes free} {bytes percent} {power stored} {power in} {power out}
                {eta full} {eta empty} {jobs running} {job mod:gear progress} {alarms count}""");
        assertTrue(template.ok(), template.problems().toString());
        assertEquals(List.of(new Slot(Kind.COUNT, "minecraft:iron_ingot", 0), new Slot(Kind.COUNT, "#c:ingots/iron", 0),
                new Slot(Kind.RATE, "minecraft:diamond", 6000),
                new Slot(Kind.RATE, "#minecraft:logs", DisplayTemplate.DEFAULT_WINDOW), new Slot(Kind.TOP, "", 3),
                new Slot(Kind.BYTES_USED, "", 0), new Slot(Kind.BYTES_FREE, "", 0), new Slot(Kind.BYTES_PERCENT, "", 0),
                new Slot(Kind.POWER_STORED, "", 0), new Slot(Kind.POWER_IN, "", 0), new Slot(Kind.POWER_OUT, "", 0),
                new Slot(Kind.ETA_FULL, "", 0), new Slot(Kind.ETA_EMPTY, "", 0), new Slot(Kind.JOBS_RUNNING, "", 0),
                new Slot(Kind.JOB_PROGRESS, "mod:gear", 0), new Slot(Kind.ALARMS, "", 0)), template.slots());
        assertEquals(3, template.lines().size());
    }

    @Test
    void namesAndWordsIgnoreCaseAndExtraSpaces() {
        DisplayTemplate template = parse("{ COUNT   Iron_Ingot } {Bytes USED}");
        assertTrue(template.ok(), template.problems().toString());
        assertEquals(new Slot(Kind.COUNT, "minecraft:iron_ingot", 0), template.slots().getFirst());
        assertEquals(Kind.BYTES_USED, template.slots().get(1).kind());
    }

    @Test
    void textAndValuesInReadingOrder() {
        DisplayTemplate template = parse("Iron {count iron_ingot} left");
        assertEquals(List.of(new Text("Iron ", Style.PLAIN), new Value(0, Style.PLAIN), new Text(" left", Style.PLAIN)),
                template.lines().getFirst().left());
        assertEquals(List.of(), template.lines().getFirst().right());
    }

    @Test
    void rightAlignsTheRestOfTheLine() {
        DisplayTemplate template = parse("Used{right}{bytes used} B");
        DisplayTemplate.Line line = template.lines().getFirst();
        assertEquals(List.of(new Text("Used", Style.PLAIN)), line.left());
        assertEquals(List.of(new Value(0, Style.PLAIN), new Text(" B", Style.PLAIN)), line.right());
        assertEquals(DisplayTemplate.RIGHT_TWICE, only("a{right}b{right}c").code());
    }

    @Test
    void formattingTagsNest() {
        DisplayTemplate template = parse("{cyan}a{bold}b{red}c{/}d{/}e{/}f");
        Style cyan = new Style(Colour.CYAN, false);
        assertEquals(List.of(new Text("a", cyan), new Text("b", new Style(Colour.CYAN, true)),
                new Text("c", new Style(Colour.RED, true)), new Text("d", new Style(Colour.CYAN, true)),
                new Text("e", cyan), new Text("f", Style.PLAIN)), template.lines().getFirst().left());
    }

    @Test
    void valuesTakeTheOpenStyleAndTagsCloseAtTheLineEnd() {
        DisplayTemplate template = parse("{amber}{bold}{count diamond}\nplain");
        assertTrue(template.ok());
        assertEquals(List.of(new Value(0, new Style(Colour.AMBER, true))), template.lines().getFirst().left());
        assertEquals(List.of(new Text("plain", Style.PLAIN)), template.lines().get(1).left());
    }

    @Test
    void everyColourOfThePalette() {
        for (Colour colour : Colour.values()) {
            DisplayTemplate template = parse("{" + colour.tag() + "}x");
            assertEquals(List.of(new Text("x", new Style(colour, false))), template.lines().getFirst().left(),
                    colour.tag());
        }
    }

    @Test
    void closingWithNothingOpenIsAProblem() {
        Problem problem = only("ok{/}");
        assertEquals(new Problem(1, 3, DisplayTemplate.NOTHING_TO_CLOSE, ""), problem);
        // Tags of the line before are closed already.
        assertEquals(DisplayTemplate.NOTHING_TO_CLOSE, only("{cyan}a\n{/}").code());
    }

    @Test
    void escapesShowBracesAsText() {
        DisplayTemplate template = parse("\\{count iron_ingot\\} \\\\ a}b");
        assertTrue(template.ok(), template.problems().toString());
        assertEquals(List.of(new Text("{count iron_ingot} \\ a}b", Style.PLAIN)), template.lines().getFirst().left());
        assertEquals("\\{x\\}\\\\", DisplayTemplate.escape("{x}\\"));
    }

    @Test
    void problemsHaveLineAndColumn() {
        assertEquals(new Problem(2, 4, DisplayTemplate.UNKNOWN, "colour"), only("ok\nab {colour}"));
        assertEquals(new Problem(1, 1, DisplayTemplate.UNCLOSED, ""), only("{count iron_ingot"));
        assertEquals(new Problem(1, 7, DisplayTemplate.NO_SUCH_ITEM, "stone"), only("Stone {count stone}"));
        assertEquals(new Problem(1, 1, DisplayTemplate.UNKNOWN, ""), only("{}"));
    }

    @Test
    void wrongWordsShowTheUsage() {
        for (String bad : List.of("{count}", "{count a b}", "{rate}", "{top}", "{top x}", "{top 0}", "{top 17}",
                "{bytes}", "{bytes total}", "{power}", "{power max}", "{eta}", "{eta soon}", "{jobs}", "{jobs done}",
                "{job diamond}", "{job diamond done}", "{job #logs progress}", "{alarms}", "{alarms all}")) {
            Problem problem = only(bad);
            assertEquals(DisplayTemplate.USAGE, problem.code(), bad);
            assertTrue(DisplayTemplate.NAMES.contains(problem.detail()), bad);
        }
    }

    @Test
    void unknownItemsAndBadTags() {
        assertEquals(new Problem(1, 1, DisplayTemplate.NO_SUCH_ITEM, "mod:nothing"), only("{count mod:nothing}"));
        assertEquals(DisplayTemplate.USAGE, only("{count Iron Ingot}").code());
        assertEquals(DisplayTemplate.NO_SUCH_ITEM, only("{count a:b:c}").code());
        assertEquals(DisplayTemplate.BAD_TAG, only("{count #a:b:c}").code());
        assertEquals(new Problem(1, 1, DisplayTemplate.BAD_TAG, "#bad!"), only("{rate #bad! 5m}"));
        assertEquals(DisplayTemplate.NO_SUCH_ITEM, only("{job nothing progress}").code());
    }

    @Test
    void rateWindows() {
        assertEquals(600, parse("{rate diamond 30s}").slots().getFirst().number());
        assertEquals(72_000, parse("{rate diamond 1h}").slots().getFirst().number());
        assertEquals(200, parse("{rate diamond 10s}").slots().getFirst().number());
        for (String bad : List.of("5", "9s", "2h", "5x", "m", "-5m", "1.5m", "99999m")) {
            assertEquals(new Problem(1, 1, DisplayTemplate.BAD_WINDOW, bad), only("{rate diamond " + bad + "}"), bad);
        }
    }

    @Test
    void lineLimit() {
        String lines = "a\n".repeat(24) + "b";
        assertEquals(new Problem(25, 1, DisplayTemplate.TOO_MANY_LINES, "24"), only(lines));
        assertEquals(24, parse(lines).lines().size());
        assertTrue(parse("a\n".repeat(23) + "b").ok());
        assertEquals(DisplayTemplate.TOO_MANY_LINES,
                DisplayTemplate.parse("a\nb", 1, 32, ITEMS::contains).problems().getFirst().code());
    }

    @Test
    void placeholderLimit() {
        assertTrue(parse("{bytes used}".repeat(32)).ok());
        DisplayTemplate over = parse("{bytes used}".repeat(33));
        assertEquals(List.of(new Problem(1, 32 * 12 + 1, DisplayTemplate.TOO_MANY_SLOTS, "32")), over.problems());
        assertEquals(32, over.slots().size());
        // Formatting tags are no placeholders.
        assertTrue(parse("{cyan}{/}".repeat(40) + "{bytes used}".repeat(32)).ok());
        assertEquals(DisplayTemplate.TOO_MANY_SLOTS,
                DisplayTemplate.parse("{alarms count}", 24, 0, ITEMS::contains).problems().getFirst().code());
    }

    @Test
    void limitsAreClampedToTheHardCaps() {
        DisplayTemplate template = DisplayTemplate.parse("{bytes used}".repeat(70), 999, 999, ITEMS::contains);
        assertEquals(DisplayTemplate.MAX_SLOTS, template.slots().size());
    }

    @Test
    void lengthLimitAndEmptyTemplates() {
        String tooLong = "x".repeat(DisplayTemplate.MAX_LENGTH + 1);
        assertEquals(DisplayTemplate.TOO_LONG, parse(tooLong).problems().getFirst().code());
        assertEquals(DisplayTemplate.EMPTY, only("").code());
        assertEquals(DisplayTemplate.EMPTY, only(" \n ").code());
    }

    @Test
    void controlCharactersAndSectionSignsAreDropped() {
        DisplayTemplate template = parse("a\u0007b§cd\r\ne");
        assertEquals(List.of(new Text("abcd", Style.PLAIN)), template.lines().getFirst().left());
        assertEquals(2, template.lines().size());
    }

    @Test
    void widgetsWithNumbersAndPlaceholders() {
        DisplayTemplate template = parse(
                "{amber}{bar {count iron_ingot} 10k}{/} {icon diamond}{right}{light {alarms count} 1 3}");
        assertTrue(template.ok(), template.problems().toString());
        DisplayTemplate.Line line = template.lines().getFirst();
        assertEquals(List.of(new Bar(Operand.slot(0), Operand.of(10_000), new Style(Colour.AMBER, false)),
                new Text(" ", Style.PLAIN), new Icon("minecraft:diamond", Style.PLAIN)), line.left());
        assertEquals(List.of(new Light(Operand.slot(1), Operand.of(1), Operand.of(3), Style.PLAIN)), line.right());
        assertEquals(List.of(new Slot(Kind.COUNT, "minecraft:iron_ingot", 0), new Slot(Kind.ALARMS, "", 0)),
                template.slots());
        // Two placeholders inside, three widgets.
        assertEquals(5, template.used());
        DisplayTemplate both = parse("{bar {bytes used} {count #c:ingots/iron}} {light 5 {count diamond} 1.5k}");
        assertTrue(both.ok(), both.problems().toString());
        assertEquals(List.of(Kind.BYTES_USED, Kind.COUNT, Kind.COUNT), both.slots().stream().map(Slot::kind).toList());
        assertEquals(new Bar(Operand.slot(0), Operand.slot(1), Style.PLAIN), both.lines().getFirst().left().getFirst());
    }

    @Test
    void widgetProblems() {
        for (String bad : List.of("{bar}", "{bar 1}", "{bar 1 2 3}", "{light 1 2}", "{icon}", "{icon a b}",
                "{icon #logs}")) {
            Problem problem = only(bad);
            assertEquals(DisplayTemplate.USAGE, problem.code(), bad);
            assertTrue(DisplayTemplate.WIDGETS.contains(problem.detail()), bad);
        }
        assertEquals(new Problem(1, 3, DisplayTemplate.BAD_NUMBER, "lots"), only("a {bar lots 10}"));
        assertEquals(new Problem(1, 1, DisplayTemplate.BAD_NUMBER, "{cyan}"), only("{bar {cyan} 10}"));
        assertEquals(new Problem(1, 1, DisplayTemplate.BAD_NUMBER, "{bar 1 2}"), only("{bar {bar 1 2} 10}"));
        assertEquals(DisplayTemplate.BAD_NUMBER, only("{bar {count {x}} 10}").code());
        assertEquals(DisplayTemplate.BAD_NUMBER, only("{bar -5 10}").code());
        assertEquals(new Problem(1, 1, DisplayTemplate.NO_SUCH_ITEM, "stone"), only("{icon stone}"));
        assertEquals(new Problem(1, 1, DisplayTemplate.NO_SUCH_ITEM, "stone"), only("{bar {count stone} 9}"));
        assertEquals(DisplayTemplate.USAGE, only("{bar {count} 9}").code());
        assertEquals(new Problem(1, 1, DisplayTemplate.NESTED, "count"), only("{count {diamond}}"));
        assertEquals(DisplayTemplate.UNCLOSED, only("{bar {count diamond} 9").code());
    }

    @Test
    void widgetsCountTowardThePlaceholderLimit() {
        assertTrue(parse("{icon diamond}".repeat(32)).ok());
        assertEquals(DisplayTemplate.TOO_MANY_SLOTS, only("{icon diamond}".repeat(32) + "{bytes used}").code());
        // The bar and its placeholder are two of the 32.
        assertTrue(parse("{bytes used}".repeat(30) + "{bar {bytes free} 5}").ok());
        assertEquals(DisplayTemplate.TOO_MANY_SLOTS, only("{bytes used}".repeat(31) + "{bar {bytes free} 5}").code());
    }

    @Test
    void barFillAndLightTone() {
        assertEquals(0.25F, DisplayTemplate.fill(25, 100));
        assertEquals(1F, DisplayTemplate.fill(250, 100));
        assertEquals(0F, DisplayTemplate.fill(-5, 100));
        assertEquals(0F, DisplayTemplate.fill(5, 0));
        assertEquals(ScreenRows.GOOD, DisplayTemplate.tone(0, 1, 3));
        assertEquals(ScreenRows.WARN, DisplayTemplate.tone(1, 1, 3));
        assertEquals(ScreenRows.BAD, DisplayTemplate.tone(3, 1, 3));
        // Bad below warn: lower is worse, as for stock running out.
        assertEquals(ScreenRows.GOOD, DisplayTemplate.tone(5000, 1000, 100));
        assertEquals(ScreenRows.WARN, DisplayTemplate.tone(1000, 1000, 100));
        assertEquals(ScreenRows.BAD, DisplayTemplate.tone(100, 1000, 100));
    }

    @Test
    void wordsKeepBracesTogether() {
        assertEquals(List.of("bar", "{count iron_ingot}", "10"),
                List.of(DisplayTemplate.words("bar  {count iron_ingot} 10")));
        assertEquals(List.of(""), List.of(DisplayTemplate.words("")));
        assertEquals(8, DisplayTemplate.close("{a {b} c}x", 0));
        assertEquals(-1, DisplayTemplate.close("{a {b}", 0));
    }

    @Test
    void namespaces() {
        assertEquals("minecraft:stone", DisplayTemplate.withNamespace("Stone"));
        assertEquals("mod:a/b", DisplayTemplate.withNamespace("mod:a/b"));
        assertFalse(DisplayTemplate.validId("minecraft:"));
        assertFalse(DisplayTemplate.validId(":a"));
        assertFalse(DisplayTemplate.validId("a/b:c"));
        assertTrue(DisplayTemplate.validId("c:ingots/iron"));
    }

    private static DisplayTemplate quick(String text) {
        return assertTimeoutPreemptively(Duration.ofSeconds(2), () -> parse(text));
    }

    @Test
    void failedWidgetLeavesNoOrphanSlot() {
        DisplayTemplate template = parse("{bar {count iron_ingot} nope}");
        assertEquals(DisplayTemplate.BAD_NUMBER, template.problems().getFirst().code());
        assertEquals(List.of(), template.slots());
        assertEquals(0, template.used());
        DisplayTemplate light = parse("{light {count iron_ingot} {count diamond} x} {count diamond}");
        assertEquals(List.of(new Slot(Kind.COUNT, "minecraft:diamond", 0)), light.slots());
        assertEquals(new Value(0, Style.PLAIN), light.lines().getFirst().left().getLast());
        assertEquals(1, light.used());
    }

    @Test
    void wrongWidgetArityLeavesNoSlot() {
        DisplayTemplate template = parse("{bar {count iron_ingot}}");
        assertEquals(List.of(), template.slots());
        assertEquals(1, template.problems().size());
    }

    @Test
    void failedWidgetDoesNotUseUpTheLimit() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            text.append("{bar {count iron_ingot} x}");
        }
        text.append("{count diamond}");
        DisplayTemplate template = quick(text.toString());
        assertEquals(List.of(new Slot(Kind.COUNT, "minecraft:diamond", 0)), template.slots());
        assertTrue(template.problems().stream().noneMatch(p -> p.code().equals(DisplayTemplate.TOO_MANY_SLOTS)));
    }

    @Test
    void widgetOverTheLimitLeavesNoSlot() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 31; i++) {
            text.append("{count diamond}");
        }
        text.append("{bar {count diamond} 10}");
        DisplayTemplate template = quick(text.toString());
        assertEquals(31, template.slots().size());
        assertEquals(31, template.used());
        assertTrue(template.problems().stream().anyMatch(p -> p.code().equals(DisplayTemplate.TOO_MANY_SLOTS)));
    }

    @Test
    void nestedWidgetsWithBadArgsAreRejected() {
        for (String text : new String[]{"{bar {bar {count diamond} 1} 2}", "{bar {count {count diamond}} 2}",
                "{bar {icon diamond} 2}", "{light {bar 1 2} 1 2}", "{icon {count diamond}}", "{bar {} {}}",
                "{bar {count} 1}", "{bar {count #} 1}", "{bar 1 {rate diamond 0s}}", "{bar { 1}"}) {
            DisplayTemplate template = quick(text);
            assertFalse(template.ok(), text);
            assertEquals(List.of(), template.slots(), text);
        }
    }

    @Test
    void deepNestingIsRejectedWithoutRecursion() {
        String text = "{bar ".repeat(1000) + "1 2" + "}".repeat(1000);
        DisplayTemplate template = quick(text);
        assertFalse(template.ok());
        assertEquals(List.of(), template.slots());
        DisplayTemplate braces = quick("{".repeat(2048));
        assertFalse(braces.ok());
        assertTrue(quick("{".repeat(100) + "}".repeat(100)).problems().size() <= DisplayTemplate.MAX_LINES);
    }

    @Test
    void overLongTokensAreUnclosed() {
        DisplayTemplate template = quick("{count " + "a".repeat(200) + "}");
        assertEquals(DisplayTemplate.UNCLOSED, only("{count " + "a".repeat(200) + "}").code());
        assertEquals(List.of(), template.slots());
        assertTrue(parse("{count " + "a".repeat(100) + "}").problems().stream()
                .noneMatch(p -> p.code().equals(DisplayTemplate.UNCLOSED)));
    }

    @Test
    void tooManyPlaceholdersAreCapped() {
        DisplayTemplate template = quick("{bytes used}".repeat(170));
        assertEquals(32, template.slots().size());
        assertFalse(template.problems().isEmpty());
        assertTrue(template.problems().stream().allMatch(p -> p.code().equals(DisplayTemplate.TOO_MANY_SLOTS)));
        assertEquals(DisplayTemplate.MAX_SLOTS,
                DisplayTemplate.parse("{bytes used}".repeat(170), 24, 10_000, ITEMS::contains).slots().size());
    }

    @Test
    void hugeTemplatesAreCutAtTheLimit() {
        DisplayTemplate template = quick("x\n".replace("\\n", "\n").repeat(100_000));
        assertTrue(template.problems().stream().anyMatch(p -> p.code().equals(DisplayTemplate.TOO_LONG)));
        assertTrue(template.lines().size() <= 24);
        assertTrue(template.problems().stream().anyMatch(p -> p.code().equals(DisplayTemplate.TOO_MANY_LINES)));
        assertEquals(DisplayTemplate.TOO_LONG, quick("a".repeat(1_000_000)).problems().getFirst().code());
        assertTrue(quick("{bold}".repeat(100_000)).problems().stream()
                .anyMatch(p -> p.code().equals(DisplayTemplate.TOO_LONG)));
    }

    @Test
    void strayBracesAndEscapesNeverThrow() {
        for (String text : new String[]{"}", "}}{{", "{", "\\", "\\{", "\\}", "a\\", "\\\\{count diamond}",
                "\\{count diamond\\}", "{count diamond", "count diamond}", "{}", "{ }", "{/}{/}{/}", "{right}{right}",
                "{bold}{/}{/}", "§§{count diamond}", "\u0000{\u0000}", "{count diamond}}", "{{count diamond}}"}) {
            DisplayTemplate template = quick(text);
            assertTrue(template.slots().size() <= 24, text);
            assertTrue(template.lines().size() <= 24, text);
        }
        assertEquals(DisplayTemplate.UNCLOSED, only("{count diamond").code());
        assertEquals(List.of(new Text("{count diamond}", Style.PLAIN)),
                parse("\\{count diamond\\}").lines().getFirst().left());
        assertEquals(DisplayTemplate.UNKNOWN, parse("{{count diamond}}").problems().getFirst().code());
    }
}
