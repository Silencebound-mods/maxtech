package dev.silencebound.maxtech.storage.display.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Kind;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Problem;
import dev.silencebound.maxtech.storage.display.template.DisplayTemplate.Slot;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The layout script parser: rows, columns, indentation, widgets, limits and the template conversion. */
class LayoutScriptTest {
    private static final Set<String> ITEMS = Set.of("minecraft:iron_ingot", "minecraft:diamond");
    private static final String EXAMPLE = """
            #script
            row: icon minecraft:diamond | big {count minecraft:diamond}
            row: sparkline {rate minecraft:diamond 5m}
            columns 2
              gauge {power stored}
              ring {bytes percent}
            """;

    private static LayoutScript parse(String text) {
        return LayoutScript.parse(text, 24, 32, ITEMS::contains);
    }

    private static Problem only(String text) {
        List<Problem> problems = parse(text).problems();
        assertEquals(1, problems.size(), problems.toString());
        return problems.getFirst();
    }

    @Test
    void ownersExampleParses() {
        LayoutScript script = parse(EXAMPLE);
        assertTrue(script.ok(), script.problems().toString());
        assertEquals(3, script.blocks().size());
        LayoutScript.Row first = assertInstanceOf(LayoutScript.Row.class, script.blocks().get(0));
        assertEquals(List.of(LayoutScript.Kind.ICON, LayoutScript.Kind.BIG),
                first.elements().stream().map(LayoutScript.Element::kind).toList());
        assertEquals("minecraft:diamond", first.elements().get(0).item());
        LayoutScript.Columns columns = assertInstanceOf(LayoutScript.Columns.class, script.blocks().get(2));
        assertEquals(2, columns.count());
        assertEquals(2, columns.elements().size());
        assertEquals(
                List.of(new Slot(Kind.COUNT, "minecraft:diamond", 0), new Slot(Kind.RATE, "minecraft:diamond", 6000),
                        new Slot(Kind.POWER_STORED, "", 0), new Slot(Kind.BYTES_PERCENT, "", 0)),
                script.slots());
        // Four placeholders and five widgets.
        assertEquals(9, script.used());
        assertEquals(5, script.lines());
    }

    @Test
    void gaugeAndRingDefaultTheirMaximumToOneHundred() {
        LayoutScript script = parse("#script\nring {bytes percent}\ngauge {power stored} 10k");
        assertTrue(script.ok(), script.problems().toString());
        assertEquals(100, script.blocks().get(0).elements().getFirst().args().get(1).number());
        assertEquals(10_000, script.blocks().get(1).elements().getFirst().args().get(1).number());
    }

    @Test
    void textWidgetsTakeATemplateLine() {
        LayoutScript script = parse("#script\ntext {cyan}Iron{/} {count iron_ingot}{right}{bytes used}");
        assertTrue(script.ok(), script.problems().toString());
        LayoutScript.Element text = script.blocks().getFirst().elements().getFirst();
        assertEquals(2, script.slots().size());
        assertEquals(1, text.text().right().size());
    }

    @Test
    void gridAndTableTakeItemsAndPlaceholders() {
        LayoutScript script = parse("#script\ngrid diamond {top 1} #minecraft:logs\ntable iron_ingot");
        assertTrue(script.ok(), script.problems().toString());
        assertEquals(3, script.blocks().getFirst().elements().getFirst().args().size());
        assertEquals(Kind.TOP, script.slots().get(1).kind());
        assertEquals("#minecraft:logs", script.slots().get(2).target());
    }

    @Test
    void everyWidgetKeywordParses() {
        String text = """
                #script
                text hi
                ticker hello {count iron_ingot}
                big 5
                eta {eta full}
                sparkline {rate iron_ingot}
                progress {count iron_ingot} 10k
                bar 1 2
                light {alarms count} 1 3
                gauge 5
                ring 5
                histogram 1 2 3
                stacked {bytes used} {bytes free}
                icon iron_ingot
                grid iron_ingot
                table iron_ingot
                blockers iron_ingot
                """;
        LayoutScript script = LayoutScript.parse(text, 40, 60, ITEMS::contains);
        assertTrue(script.ok(), script.problems().toString());
        // steps is the other job widget and a script has one of them.
        assertEquals(LayoutScript.WIDGETS.size() - 1, script.blocks().size());
    }

    @Test
    void indentWithoutColumnsIsRefused() {
        Problem problem = only("#script\n  big 5");
        assertEquals(LayoutScript.BAD_INDENT, problem.code());
        assertEquals(2, problem.line());
        assertEquals(LayoutScript.BAD_INDENT, only("#script\nbig 5\n  big 6").code());
    }

    @Test
    void indentMustMatchWithinABlock() {
        Problem problem = only("#script\ncolumns 2\n  big 1\n    big 2");
        assertEquals(LayoutScript.BAD_INDENT, problem.code());
        assertEquals(4, problem.line());
        assertTrue(parse("#script\ncolumns 2\n\tbig 1\n\tbig 2").ok());
    }

    @Test
    void aLineWithoutIndentEndsTheColumns() {
        LayoutScript script = parse("#script\ncolumns 2\n  big 1\n  big 2\nbig 3");
        assertTrue(script.ok(), script.problems().toString());
        assertEquals(2, script.blocks().size());
        assertEquals(1, script.blocks().get(1).elements().size());
    }

    @Test
    void columnsNeedAValidCountAndABody() {
        assertEquals(LayoutScript.BAD_COLUMNS, parse("#script\ncolumns 5\n  big 1").problems().getFirst().code());
        assertEquals(LayoutScript.BAD_COLUMNS, parse("#script\ncolumns\n  big 1").problems().getFirst().code());
        assertEquals(LayoutScript.BAD_COLUMNS, parse("#script\ncolumns x\n  big 1").problems().getFirst().code());
        assertEquals(LayoutScript.EMPTY_COLUMNS, only("#script\ncolumns 2\nbig 1").code());
        assertEquals(LayoutScript.EMPTY_COLUMNS, only("#script\ncolumns 2").code());
    }

    @Test
    void rowsAndColumnsDoNotNest() {
        assertEquals(LayoutScript.NOT_HERE,
                parse("#script\ncolumns 2\n  row: big 1 | big 2").problems().getFirst().code());
        assertEquals(LayoutScript.NOT_HERE, parse("#script\ncolumns 2\n  columns 2").problems().getFirst().code());
    }

    @Test
    void unknownWidgetIsReportedWithItsPlace() {
        Problem problem = only("#script\nbig 1\nrow: big 1 | pie 3");
        assertEquals(LayoutScript.UNKNOWN_WIDGET, problem.code());
        assertEquals("pie", problem.detail());
        assertEquals(3, problem.line());
        assertEquals(14, problem.column());
    }

    @Test
    void wrongArgumentsAreAUsageProblem() {
        for (String line : List.of("big", "big 1 2", "progress 1", "light 1 2", "gauge 1 2 3", "icon", "histogram",
                "grid", "text")) {
            Problem problem = only("#script\n" + line);
            assertEquals(DisplayTemplate.USAGE, problem.code(), line);
            assertEquals("script." + (line.contains(" ") ? line.substring(0, line.indexOf(' ')) : line),
                    problem.detail(), line);
        }
        assertEquals(DisplayTemplate.BAD_NUMBER, only("#script\nbig abc").code());
        assertEquals(DisplayTemplate.NO_SUCH_ITEM, only("#script\nicon nothing").code());
        assertEquals(DisplayTemplate.NO_SUCH_ITEM, only("#script\ngrid nothing").code());
    }

    @Test
    void textLineProblemsKeepTheirColumnInTheScript() {
        Problem problem = only("#script\nrow: big 1 | text {count nothing}");
        assertEquals(DisplayTemplate.NO_SUCH_ITEM, problem.code());
        assertEquals(2, problem.line());
        assertEquals(19, problem.column());
        assertEquals(LayoutScript.NO_INLINE, only("#script\ntext a {bar 1 2}").code());
    }

    @Test
    void emptyRowPartsAndTooWideRowsAreRefused() {
        assertEquals(LayoutScript.EMPTY_PART, only("#script\nrow: big 1 | | big 2").code());
        assertEquals(LayoutScript.EMPTY_PART, only("#script\nrow:").code());
        String wide = "#script\nrow:" + " big 1 |".repeat(LayoutScript.MAX_ROW + 1);
        assertEquals(LayoutScript.TOO_WIDE, parse(wide).problems().getFirst().code());
    }

    @Test
    void aPipeInsideBracesIsNotASeparator() {
        LayoutScript script = parse("#script\nrow: text a{count iron_ingot} | big 1");
        assertTrue(script.ok(), script.problems().toString());
        assertEquals(2, script.blocks().getFirst().elements().size());
    }

    @Test
    void theMarkerIsRequired() {
        assertEquals(LayoutScript.NO_MARKER, only("big 1").code());
        assertEquals(DisplayTemplate.EMPTY, only("").code());
        assertTrue(LayoutScript.isScript("#SCRIPT \nbig 1"));
        assertFalse(LayoutScript.isScript("big 1\n#script"));
    }

    @Test
    void limitsCountLinesAndPlaceholders() {
        StringBuilder lines = new StringBuilder("#script");
        for (int i = 0; i < 5; i++) {
            lines.append("\nbig 1");
        }
        LayoutScript tooMany = LayoutScript.parse(lines.toString(), 4, 32, ITEMS::contains);
        assertEquals(DisplayTemplate.TOO_MANY_LINES, tooMany.problems().getFirst().code());
        assertEquals(4, tooMany.lines());
        assertTrue(LayoutScript.parse(lines.toString(), 5, 32, ITEMS::contains).ok());
        LayoutScript slots = LayoutScript.parse("#script\nbig {bytes used}\nbig {bytes free}", 24, 3, ITEMS::contains);
        assertEquals(DisplayTemplate.TOO_MANY_SLOTS, slots.problems().getFirst().code());
        assertTrue(slots.slots().size() <= 3, "a refused widget leaves no placeholders behind");
        LayoutScript hard = LayoutScript.parse("#script\n" + "big {bytes used}\n".repeat(60), 999, 999,
                ITEMS::contains);
        assertTrue(hard.used() <= DisplayTemplate.MAX_SLOTS);
        assertTrue(hard.lines() <= DisplayTemplate.MAX_LINES);
        assertFalse(hard.ok());
    }

    @Test
    void tooLongIsRefused() {
        LayoutScript script = parse("#script\n" + "big 1\n".repeat(600));
        assertEquals(DisplayTemplate.TOO_LONG, script.problems().getFirst().code());
    }

    @Test
    void garbageNeverThrows() {
        for (String text : List.of("#script\n{{{", "#script\nrow:|||", "#script\n\t\t\n  \ncolumns", "#script\ntext {",
                "#script\nbig {count", "#script\nrow: text \\", "#script\n\u0000§big 1", "#script\n  ", "#script",
                "\n\n#script")) {
            parse(text);
        }
    }

    @Test
    void aTemplateBecomesAScriptThatShowsTheSame() {
        String template = "{cyan}{bold}Iron{/}{/}\n{count iron_ingot}{right}{bar {count iron_ingot} 10k}\n\n{icon diamond} x";
        String script = LayoutScript.fromTemplate(template);
        LayoutScript parsed = parse(script);
        assertTrue(parsed.ok(), script + parsed.problems());
        assertEquals(3, parsed.blocks().size());
        assertEquals(2, parsed.blocks().get(1).elements().size());
        assertEquals(LayoutScript.Kind.BAR, parsed.blocks().get(1).elements().get(1).kind());
        assertEquals(LayoutScript.Kind.ICON, parsed.blocks().get(2).elements().get(0).kind());
    }

    @Test
    void blockersAndStepsTakeAnOptionalItem() {
        LayoutScript script = parse("#script\nrow: blockers minecraft:iron_ingot");
        assertTrue(script.ok(), script.problems().toString());
        assertEquals(LayoutScript.Kind.BLOCKERS, script.blocks().get(0).elements().get(0).kind());
        assertEquals("minecraft:iron_ingot", script.blocks().get(0).elements().get(0).item());
        LayoutScript bare = parse("#script\nsteps");
        assertEquals(LayoutScript.Kind.STEPS, bare.blocks().get(0).elements().get(0).kind());
        assertEquals("", bare.blocks().get(0).elements().get(0).item());
        assertTrue(LayoutScript.Kind.STEPS.job());
        LayoutScript.Element widget = parse("#script\nbig 1\nblockers").jobWidget();
        assertTrue(widget != null && widget.kind() == LayoutScript.Kind.BLOCKERS);
    }

    @Test
    void jobWidgetsReportTheirProblems() {
        assertEquals(DisplayTemplate.USAGE, only("#script\nblockers a b").code());
        assertEquals(DisplayTemplate.NO_SUCH_ITEM, only("#script\nsteps minecraft:nothing").code());
        assertEquals(LayoutScript.ONE_JOB, only("#script\nblockers\nsteps").code());
    }
}
