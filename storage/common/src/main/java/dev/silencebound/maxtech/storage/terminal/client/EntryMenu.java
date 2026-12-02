package dev.silencebound.maxtech.storage.terminal.client;

import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.terminal.TerminalAction;
import dev.silencebound.maxtech.storage.terminal.TerminalContent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The entries of the terminal's per-entry menu (alt-right-click on a stored entry). Features add rows with
 * {@link #register} (client setup) and never edit the screen: a row decides per entry whether it is shown, what it says
 * and what it does. Rows are listed by {@code order}, then by id. Client thread only.
 */
public final class EntryMenu {
    /** What a row acts on: the entry the menu was opened for, and the screen's means to act on it. */
    public interface Target {
        StoredKey<?> key();

        /** The id of the entry in the terminal's list, as the server knows it. */
        int entryId();

        /** Whether the terminal is connected to a network. */
        boolean networked();

        boolean pinned();

        void togglePin();

        /** Sends a terminal action for the entry. */
        void send(TerminalAction.Kind kind);
    }

    /** One row: {@code shown} filters it per entry, {@code label} names it, {@code action} runs on a click. */
    public record Row(ResourceLocation id, int order, Predicate<Target> shown, Function<Target, Component> label,
            Consumer<Target> action) {
    }

    /** Orders of the built-in rows; later features pick numbers between or after them. */
    public static final int ORDER_PIN = 100;
    public static final int ORDER_LOCATE = 200;

    private static final List<Row> ROWS = new ArrayList<>();

    static {
        register(new Row(id("pin"), ORDER_PIN, target -> true,
                target -> Component.translatable(
                        target.pinned() ? TerminalContent.ENTRY_UNPIN_KEY : TerminalContent.ENTRY_PIN_KEY),
                Target::togglePin));
        register(new Row(id("locate"), ORDER_LOCATE, Target::networked,
                target -> Component.translatable(TerminalContent.ENTRY_LOCATE_KEY),
                target -> target.send(TerminalAction.Kind.LOCATE)));
    }

    private EntryMenu() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(dev.silencebound.maxtech.storage.MaxtechStorage.MOD_ID, path);
    }

    /** Adds a row; an id registered twice is a bug. */
    public static synchronized void register(Row row) {
        for (Row existing : ROWS) {
            if (existing.id().equals(row.id())) {
                throw new IllegalArgumentException("Entry menu row registered twice: " + row.id());
            }
        }
        ROWS.add(row);
        ROWS.sort(Comparator.comparingInt(Row::order).thenComparing(row2 -> row2.id().toString()));
    }

    /** The rows to show for {@code target}, in order. Allocates; once per menu opening. */
    public static synchronized List<Row> rowsFor(Target target) {
        List<Row> shown = new ArrayList<>();
        for (Row row : ROWS) {
            if (row.shown().test(target)) {
                shown.add(row);
            }
        }
        return shown;
    }
}
