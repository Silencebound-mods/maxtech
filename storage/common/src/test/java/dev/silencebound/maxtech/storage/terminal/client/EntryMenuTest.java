package dev.silencebound.maxtech.storage.terminal.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.MaxtechStorage;
import dev.silencebound.maxtech.storage.terminal.TerminalAction;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class EntryMenuTest {
    private static final class FakeTarget implements EntryMenu.Target {
        final boolean networked;
        boolean pinned;
        final List<TerminalAction.Kind> sent = new ArrayList<>();

        FakeTarget(boolean networked) {
            this.networked = networked;
        }

        @Override
        public StoredKey<?> key() {
            throw new UnsupportedOperationException();
        }

        @Override
        public int entryId() {
            return 3;
        }

        @Override
        public boolean networked() {
            return networked;
        }

        @Override
        public boolean pinned() {
            return pinned;
        }

        @Override
        public void togglePin() {
            pinned = !pinned;
        }

        @Override
        public void send(TerminalAction.Kind kind) {
            sent.add(kind);
        }
    }

    private static List<String> ids(EntryMenu.Target target) {
        return EntryMenu.rowsFor(target).stream().map(row -> row.id().getPath()).toList();
    }

    /** The built-in rows only: another test registers an extra row into the shared registry. */
    private static List<String> builtIn(EntryMenu.Target target) {
        return ids(target).stream().filter(path -> !path.equals("test_extra")).toList();
    }

    @Test
    void pinAndLocateAreListedInOrderAndLocateNeedsANetwork() {
        assertEquals(List.of("pin", "locate"), builtIn(new FakeTarget(true)));
        assertEquals(List.of("pin"), builtIn(new FakeTarget(false)));
    }

    @Test
    void rowsRunTheirActionOnTheTarget() {
        FakeTarget target = new FakeTarget(true);
        List<EntryMenu.Row> rows = EntryMenu.rowsFor(target).stream()
                .filter(row -> !row.id().getPath().equals("test_extra")).toList();
        rows.get(0).action().accept(target);
        rows.get(1).action().accept(target);
        assertEquals(true, target.pinned);
        assertEquals(List.of(TerminalAction.Kind.LOCATE), target.sent);
    }

    @Test
    void aLaterFeatureAddsARowWithoutEditingTheMenu() {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MaxtechStorage.MOD_ID, "test_extra");
        EntryMenu.register(new EntryMenu.Row(id, EntryMenu.ORDER_PIN + 1, target -> true,
                target -> Component.literal("Extra"), target -> {
                }));
        assertEquals(List.of("pin", "test_extra", "locate"), ids(new FakeTarget(true)));
        assertThrows(IllegalArgumentException.class, () -> EntryMenu
                .register(new EntryMenu.Row(id, 0, target -> true, target -> Component.literal("Again"), target -> {
                })));
    }
}
