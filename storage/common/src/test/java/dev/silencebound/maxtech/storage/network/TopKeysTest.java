package dev.silencebound.maxtech.storage.network;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import java.util.Random;
import org.junit.jupiter.api.Test;

class TopKeysTest {
    @Test
    void picksTheLargestInOrder() {
        Int2LongOpenHashMap totals = new Int2LongOpenHashMap();
        totals.put(1, 50);
        totals.put(2, 900);
        totals.put(3, 7);
        totals.put(4, 300);
        totals.put(5, 300);
        int[] ids = new int[3];
        long[] counts = new long[3];
        assertEquals(3, TopKeys.select(totals, id -> true, ids, counts));
        assertArrayEquals(new int[]{2, 4, 5}, ids);
        assertArrayEquals(new long[]{900, 300, 300}, counts);
    }

    @Test
    void fewerKeysThanWanted() {
        Int2LongOpenHashMap totals = new Int2LongOpenHashMap();
        totals.put(8, 5);
        totals.put(9, 0);
        int[] ids = new int[4];
        long[] counts = new long[4];
        assertEquals(1, TopKeys.select(totals, id -> true, ids, counts));
        assertEquals(8, ids[0]);
        assertEquals(0, TopKeys.select(totals, id -> true, new int[0], new long[0]));
    }

    @Test
    void skipsKeysTheFilterRefuses() {
        Int2LongOpenHashMap totals = new Int2LongOpenHashMap();
        totals.put(1, 100);
        totals.put(2, 90);
        totals.put(3, 80);
        int[] ids = new int[2];
        long[] counts = new long[2];
        assertEquals(2, TopKeys.select(totals, id -> id != 1, ids, counts));
        assertArrayEquals(new int[]{2, 3}, ids);
    }

    @Test
    void matchesAFullSortOnRandomTotals() {
        Random random = new Random(7);
        Int2LongOpenHashMap totals = new Int2LongOpenHashMap();
        for (int id = 0; id < 5000; id++) {
            totals.put(id, random.nextInt(300));
        }
        int[] ids = new int[16];
        long[] counts = new long[16];
        int found = TopKeys.select(totals, id -> true, ids, counts);
        long[] sorted = totals.values().longStream().filter(v -> v > 0).sorted().toArray();
        assertEquals(16, found);
        for (int i = 0; i < found; i++) {
            assertEquals(sorted[sorted.length - 1 - i], counts[i]);
            assertEquals(totals.get(ids[i]), counts[i]);
        }
    }
}
