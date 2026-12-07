package dev.silencebound.maxtech.lib.api.menu;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** A status line draws its dot and text only for a state with text. */
class MenuStatusTest {
    private enum Note implements MenuStatus {
        NONE(""), BOOSTING("test.boosting");

        private final String key;

        Note(String key) {
            this.key = key;
        }

        @Override
        public String translationKey() {
            return key;
        }

        @Override
        public Tone tone() {
            return Tone.OFF;
        }
    }

    @Test
    void emptyStateDrawsNothing() {
        assertFalse(Note.NONE.shown());
    }

    @Test
    void stateWithTextDrawsItsDot() {
        assertTrue(Note.BOOSTING.shown());
    }
}
