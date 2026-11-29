package dev.silencebound.maxtech.lib.shim.transfer.transaction;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Opens skip the stack walk for the opener's class unless {@code -Dmaxtech_lib.transactionCallers=true}; the misuse
 * messages still say what happened and how to name the caller.
 */
class TransactionCallerTest {
    @Test
    void callersAreNotRecordedByDefault() {
        assertFalse(Transaction.TRACK_CALLERS, "the test JVM sets no maxtech_lib.transactionCallers");
        try (Transaction root = Transaction.openRoot()) {
            assertTrue(root.getDebugName().contains("maxtech_lib.transactionCallers"), root.getDebugName());
        }
    }

    @Test
    void aSecondRootStillFailsWithAMessage() {
        try (Transaction root = Transaction.openRoot()) {
            IllegalStateException e = assertThrows(IllegalStateException.class, Transaction::openRoot);
            assertTrue(e.getMessage().contains("is already active"), e.getMessage());
            assertTrue(e.getMessage().contains("unrecorded caller"), e.getMessage());
        }
    }
}
