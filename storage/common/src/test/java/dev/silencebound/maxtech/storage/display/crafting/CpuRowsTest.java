package dev.silencebound.maxtech.storage.display.crafting;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.storage.crafting.worker.WorkerCounts;
import dev.silencebound.maxtech.storage.display.ScreenRows;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

/** The crafting CPUs source's rows: the line per CPU (active and idle) and the ranked, capped step list. */
class CpuRowsTest {
    private static String key(Component component) {
        return ((TranslatableContents) component.getContents()).getKey();
    }

    private static List<Object> args(Component component) {
        return List.of(((TranslatableContents) component.getContents()).getArgs());
    }

    private static CpuRows.Step step(String name, long crafts, long remaining, long flying, int order) {
        return new CpuRows.Step(Component.literal(name), null, crafts, remaining, flying, order);
    }

    private static String name(ScreenRows.Row row) {
        return row.text().getString();
    }

    @Test
    void activeCpuShowsItemBarCountsAndTimeLeft() {
        // 40 of 100 crafts after 400 ticks: 600 ticks (30 s) left at that pace.
        CpuRows.Line cpu = new CpuRows.Line(1, Component.literal("Iron Ingot x64"), null, false, 100, 60, false, 400);
        ScreenRows.Row row = CpuRows.line(cpu);
        assertEquals("Iron Ingot x64", name(row));
        assertEquals(CraftingTexts.CPU_COUNT_LEFT, key(row.note()));
        assertEquals(List.of(40L, 100L, "30s"), args(row.note()));
        assertEquals(400, row.fill());
        assertEquals(ScreenRows.GOOD, row.tone());
    }

    @Test
    void cpuWithoutProgressYetShowsNoTime() {
        ScreenRows.Row row = CpuRows.line(new CpuRows.Line(1, Component.literal("x"), null, false, 10, 10, false, 50));
        assertEquals(CraftingTexts.CPU_COUNT, key(row.note()));
        assertEquals(0, row.fill());
    }

    @Test
    void stalledCpuIsAmber() {
        ScreenRows.Row row = CpuRows.line(new CpuRows.Line(1, Component.literal("x"), null, false, 10, 5, true, 50));
        assertEquals(CraftingTexts.CPU_COUNT_NO_POWER, key(row.note()));
        assertEquals(ScreenRows.WARN, row.tone());
    }

    @Test
    void idleCpuSaysIdleAndConflictSaysSo() {
        ScreenRows.Row idle = CpuRows.line(new CpuRows.Line(2, null, null, false, 0, 0, false, -1));
        assertEquals(CraftingTexts.CPU_NAME, key(idle.text()));
        assertEquals(List.of(2), args(idle.text()));
        assertEquals(CraftingTexts.CPU_IDLE, key(idle.note()));
        assertEquals(ScreenRows.NO_FILL, idle.fill());
        ScreenRows.Row conflict = CpuRows.line(new CpuRows.Line(3, null, null, true, 0, 0, false, -1));
        assertEquals(CraftingTexts.CPU_CONFLICT, key(conflict.note()));
    }

    @Test
    void linesCountBusyCpusAndNoCpusIsOneDimRow() {
        ScreenRows rows = CpuRows
                .lines(List.of(new CpuRows.Line(1, Component.literal("a"), null, false, 4, 2, false, 10),
                        new CpuRows.Line(2, null, null, false, 0, 0, false, -1)));
        assertEquals(2, rows.rows().size());
        assertEquals(List.of(1, 2), args(rows.status()));
        assertEquals(CraftingTexts.CPU_NONE, key(CpuRows.lines(List.of()).rows().getFirst().text()));
    }

    @Test
    void listRanksByFlightThenLeftThenOrderAndSkipsInactive() {
        ScreenRows rows = CpuRows.list(List.of(step("idle", 8, 8, 0, 0), step("done", 8, 0, 2, 1),
                step("b", 8, 5, 2, 3), step("a", 8, 5, 2, 2), step("big", 8, 8, 2, 4), step("many", 8, 1, 5, 5)));
        List<String> names = new ArrayList<>();
        rows.rows().forEach(row -> names.add(name(row)));
        assertEquals(List.of("many", "big", "a", "b"), names);
        assertEquals(CraftingTexts.CPU_STEP, key(rows.rows().getFirst().note()));
        assertEquals(List.of(7L, 8L, 5L), args(rows.rows().getFirst().note()));
    }

    @Test
    void listIsCappedAndSaysSo() {
        List<CpuRows.Step> many = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            many.add(step("s" + i, 10, 5, 1, i));
        }
        ScreenRows rows = CpuRows.list(many);
        assertEquals(8, rows.rows().size());
        assertEquals("s0", name(rows.rows().getFirst()));
        assertEquals(CraftingTexts.CPU_LIST_STATUS_TOP, key(rows.status()));
        assertEquals(List.of(8, 11), args(rows.status()));
        assertEquals(CraftingTexts.CPU_LIST_NONE, key(CpuRows.list(List.of()).rows().getFirst().text()));
    }

    @Test
    void bookStepNamesItsWorkerGroupLoad() {
        CpuRows.Step busy = new CpuRows.Step(Component.literal("busy"), null, 8, 5, 2, 0,
                new WorkerCounts(2, 5, List.of()));
        CpuRows.Step idle = new CpuRows.Step(Component.literal("idle"), null, 8, 8, 0, 1,
                new WorkerCounts(0, 2, List.of()));
        ScreenRows rows = CpuRows.list(List.of(busy, idle));
        assertEquals(1, rows.rows().size(), "a step without crafts in flight or a stuck group does not show");
        ScreenRows.Row row = rows.rows().getFirst();
        assertEquals(CraftingTexts.CPU_STEP_WORKERS, key(row.note()));
        assertEquals(List.of(3L, 8L, 2, 5), args(row.note()));
        assertEquals(ScreenRows.GOOD, row.tone());
    }
}
