package dev.silencebound.maxtech.storage.crafting.book;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Grouping by output (finding design, item 2): one group per output, identical recipes collapse, preferred first. */
class BookGroupsTest {
    /** A row: output, the recipe's body, source mod, rank and whether the book holds it. */
    private record Row(String output, String body, @Nullable String mod, int rank, boolean held) {
    }

    private static final BookGroups.Reader<Row> READER = BookGroups.reader(Row::output, Row::body, Row::mod, Row::rank,
            Row::held);

    @Test
    void groupsKeepTheListOrderAndCollapseIdenticalRecipes() {
        Row furnaceA = new Row("tin", "furnace:raw_tin", "moda", BookPreferences.UNRANKED, false);
        Row bread = new Row("bread", "crafter:wheat", null, BookPreferences.UNRANKED, true);
        Row furnaceB = new Row("tin", "furnace:raw_tin", "modb", BookPreferences.UNRANKED, true);
        Row blast = new Row("tin", "blast:raw_tin", "moda", BookPreferences.UNRANKED, false);
        List<BookGroups.Group<Row>> groups = BookGroups.group(List.of(furnaceA, bread, furnaceB, blast), READER);
        assertEquals(2, groups.size());
        BookGroups.Group<Row> tin = groups.getFirst();
        assertEquals(2, tin.variants().size());
        // The two furnace recipes are one variant naming both mods, shown by the one the book holds.
        assertEquals(furnaceB, tin.variants().getFirst().row());
        assertEquals(List.of("moda", "modb"), tin.variants().getFirst().sources());
        assertEquals(blast, tin.variants().get(1).row());
        assertEquals(List.of(), groups.get(1).variants().getFirst().sources());
    }

    @Test
    void preferredMachinesComeFirst() {
        Row furnace = new Row("iron", "furnace:raw_iron", "minecraft", 1, false);
        Row other = new Row("iron", "arc:raw_iron", "ie", BookPreferences.UNRANKED, false);
        Row blast = new Row("iron", "blast:raw_iron", "minecraft", 0, false);
        BookGroups.Group<Row> iron = BookGroups.group(List.of(furnace, other, blast), READER).getFirst();
        assertEquals(List.of(blast, furnace, other), iron.variants().stream().map(BookGroups.Variant::row).toList());
        assertEquals(0, iron.variants().getFirst().rank());
    }

    @Test
    void aPageSendsEveryGroupOneVariantWithinItsBudget() {
        int[] full = new int[20];
        Arrays.fill(full, 16);
        int[] sent = BookGroups.sent(full, 100, 16);
        assertEquals(100, Arrays.stream(sent).sum());
        assertEquals(16, sent[0]);
        assertEquals(1, sent[19]);
        assertEquals(List.of(2, 16, 1), Arrays.stream(BookGroups.sent(new int[]{2, 40, 1}, 100, 16)).boxed().toList());
    }
}
