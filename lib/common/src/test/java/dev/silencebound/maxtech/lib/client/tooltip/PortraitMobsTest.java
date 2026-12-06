package dev.silencebound.maxtech.lib.client.tooltip;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class PortraitMobsTest {
    /** Counts how often a mob was made; "broken" throws, "missing" fails as a class missing at runtime would. */
    private static final class Maker implements PortraitMobs.Factory<String, Object, Object> {
        int made;

        @Override
        public @Nullable Object make(String type, Object level) {
            made++;
            if (type.equals("broken")) {
                throw new IllegalStateException("broken mob");
            }
            if (type.equals("missing")) {
                throw new NoClassDefFoundError("some/mod/Missing");
            }
            return type.equals("boat") ? null : new Object();
        }
    }

    @Test
    void theSameTypeAndLevelReuseTheMob() {
        Maker maker = new Maker();
        PortraitMobs<String, Object, Object> mobs = new PortraitMobs<>(maker);
        Object level = new Object();
        Object cow = mobs.get("cow", level);
        assertSame(cow, mobs.get("cow", level));
        assertEquals(1, maker.made);
    }

    @Test
    void aNewLevelOrLogoutDropsTheMobs() {
        Maker maker = new Maker();
        PortraitMobs<String, Object, Object> mobs = new PortraitMobs<>(maker);
        Object first = new Object();
        Object cow = mobs.get("cow", first);
        assertNotSame(cow, mobs.get("cow", new Object()), "another level makes a new mob");
        Object again = mobs.get("cow", first);
        mobs.clear();
        assertNotSame(again, mobs.get("cow", first), "logout drops the kept mob");
        assertEquals(4, maker.made);
        assertNull(mobs.get("cow", null), "no level, no mob");
    }

    @Test
    void aTypeThatCannotBeMadeFallsBackAndIsNotTriedAgain() {
        Maker maker = new Maker();
        PortraitMobs<String, Object, Object> mobs = new PortraitMobs<>(maker);
        Object level = new Object();
        assertNull(mobs.get("broken", level));
        assertNull(mobs.get("broken", level));
        assertNull(mobs.get("missing", level), "a missing class is caught too");
        assertEquals(2, maker.made);
        assertNull(mobs.get("boat", level), "not a living entity");
        mobs.get("cow", level);
        mobs.markBroken("cow");
        assertNull(mobs.get("cow", level), "a renderer that threw stops the mob");
        assertEquals(4, maker.made);
    }
}
