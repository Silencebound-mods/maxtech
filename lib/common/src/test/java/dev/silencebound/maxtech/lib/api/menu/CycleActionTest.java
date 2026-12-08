package dev.silencebound.maxtech.lib.api.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** A {@link CycleAction}'s choices: all constants, or a subset in declaration order, and stepping through them. */
class CycleActionTest {
    private enum Speed implements MenuChoice {
        SLOW, MEDIUM, FAST, TURBO;

        @Override
        public String translationKey() {
            return "test.speed." + name();
        }
    }

    private static CycleAction<Speed> action(List<Speed> only) {
        return new CycleAction<>(0, new EnumValue<>(0, Speed.class), only);
    }

    @Test
    void everyConstantWithoutSubset() {
        CycleAction<Speed> all = new CycleAction<>(0, new EnumValue<>(0, Speed.class), null);
        assertEquals(List.of(Speed.values()), all.choices());
        assertTrue(all.offers(Speed.TURBO));
        assertEquals(Speed.SLOW, all.next(Speed.TURBO));
        assertEquals(Speed.TURBO, all.previous(Speed.SLOW));
    }

    @Test
    void subsetKeepsDeclarationOrderAndDropsDuplicates() {
        CycleAction<Speed> some = action(List.of(Speed.FAST, Speed.SLOW, Speed.FAST));
        assertEquals(List.of(Speed.SLOW, Speed.FAST), some.choices());
        assertEquals(List.of(Speed.values()), some.constants());
        assertTrue(some.offers(Speed.FAST));
        assertFalse(some.offers(Speed.MEDIUM));
        assertFalse(some.offers(Speed.TURBO));
    }

    @Test
    void subsetSteps() {
        CycleAction<Speed> some = action(List.of(Speed.SLOW, Speed.FAST));
        assertEquals(Speed.FAST, some.next(Speed.SLOW));
        assertEquals(Speed.SLOW, some.next(Speed.FAST));
        assertEquals(Speed.FAST, some.previous(Speed.SLOW));
        assertEquals(Speed.SLOW, some.previous(Speed.FAST));
    }

    @Test
    void valueOutsideSubsetStepsToTheEnds() {
        CycleAction<Speed> some = action(List.of(Speed.SLOW, Speed.FAST));
        assertEquals(Speed.SLOW, some.next(Speed.MEDIUM), "next of a non-choice is the first");
        assertEquals(Speed.FAST, some.previous(Speed.TURBO), "previous of a non-choice is the last");
    }

    @Test
    void singleChoiceStepsToItself() {
        CycleAction<Speed> one = action(List.of(Speed.MEDIUM));
        assertEquals(Speed.MEDIUM, one.next(Speed.MEDIUM));
        assertEquals(Speed.MEDIUM, one.previous(Speed.MEDIUM));
        assertEquals(Speed.MEDIUM, one.next(Speed.FAST));
    }

    @Test
    void emptySubsetIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> action(List.of()));
    }
}
