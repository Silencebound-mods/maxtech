package dev.silencebound.maxtech.storage.terminal.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.storage.terminal.TerminalStatus;
import org.junit.jupiter.api.Test;

/** The rail lists the same entries whatever the network's state; the screens just grey out. */
class RailModelTest {
    @Test
    void screensStayListedWithoutNetworkOrPowerAndOnlyGreyOut() {
        for (TerminalStatus status : TerminalStatus.values()) {
            assertEquals(status != TerminalStatus.LOCAL, RailModel.listsScreens(status), status.name());
        }
        for (TerminalStatus status : new TerminalStatus[]{TerminalStatus.NO_NETWORK, TerminalStatus.NO_POWER,
                TerminalStatus.STOPPED}) {
            assertTrue(RailModel.listsScreens(status), status + " keeps the group");
            assertFalse(RailModel.screensEnabled(status), status + " greys it");
        }
        assertTrue(RailModel.screensEnabled(TerminalStatus.ONLINE));
    }
}
