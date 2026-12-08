package dev.silencebound.maxtech.lib.neoforge.datagen.lang;

import dev.silencebound.maxtech.lib.api.machine.PulseOverflow;
import dev.silencebound.maxtech.lib.api.machine.RedstoneControl;
import dev.silencebound.maxtech.lib.api.machine.RedstoneMode;
import dev.silencebound.maxtech.lib.api.menu.MenuChoice;
import java.util.function.BiConsumer;

/** The redstone mode button and the pulse overflow switch. */
final class RedstoneLang {
    private RedstoneLang() {
    }

    static void addTo(BiConsumer<String, String> lang) {
        lang.accept(RedstoneMode.BUTTON_KEY, "Redstone: %s");
        choice(lang, RedstoneMode.IGNORE, "Ignore", "Runs whatever the redstone signal");
        choice(lang, RedstoneMode.WITH_SIGNAL, "With signal", "Runs only with a redstone signal");
        choice(lang, RedstoneMode.WITHOUT_SIGNAL, "Without signal", "Runs only without a redstone signal");
        choice(lang, RedstoneMode.PULSE, "Pulse", "Runs once for each redstone pulse");
        choice(lang, PulseOverflow.DROP, "Drop", "A pulse while it runs is ignored");
        choice(lang, PulseOverflow.QUEUE, "Queue",
                "Each pulse while it runs adds a run, up to " + RedstoneControl.MAX_QUEUED);
    }

    private static void choice(BiConsumer<String, String> lang, MenuChoice choice, String name, String hint) {
        lang.accept(choice.translationKey(), name);
        lang.accept(choice.hintKey(), hint);
    }
}
