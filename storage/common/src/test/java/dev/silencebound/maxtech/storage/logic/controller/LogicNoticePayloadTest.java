package dev.silencebound.maxtech.storage.logic.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

class LogicNoticePayloadTest {
    private static final int MAX = LogicNoticePayload.MAX_LENGTH;

    @Test
    void shortTextIsKept() {
        assertEquals("hello", new LogicNoticePayload("hello").text());
    }

    @Test
    void longTextIsCutToTheLimit() {
        assertEquals(MAX, new LogicNoticePayload("a".repeat(MAX + 40)).text().length());
    }

    @Test
    void cutNeverEndsInHalfASurrogatePair() {
        // The pair's high half sits at the last kept index, so the cut drops it.
        String text = "a".repeat(MAX - 1) + "😀" + "tail";
        String cut = new LogicNoticePayload(text).text();
        assertEquals(MAX - 1, cut.length());
        assertFalse(Character.isHighSurrogate(cut.charAt(cut.length() - 1)));
    }

    @Test
    void aPairEndingExactlyAtTheLimitIsKept() {
        String text = "a".repeat(MAX - 2) + "😀" + "tail";
        assertEquals(MAX, new LogicNoticePayload(text).text().length());
    }
}
