package dev.silencebound.maxtech.lib.api.showcase;

import java.util.Objects;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.ApiStatus;

/**
 * One step of a station's checklist: what to try and what you should see. Players tick steps off by hand; the smoke
 * test runs the step's {@link StepCheck}, if it has one. Steps are numbered from 1 in the order the station lists them,
 * and the pad's floor markers ({@link StationPad#marker}) carry those numbers. Immutable; any thread.
 *
 * @param tryText
 *            what to do, usually a translatable component
 * @param expect
 *            what should happen
 * @param check
 *            the smoke test's check of the step, or empty for a step only a person can judge
 */
@ApiStatus.Experimental
public record ChecklistStep(Component tryText, Component expect, Optional<StepCheck> check) {
    /** Checks that no part is null. */
    public ChecklistStep {
        Objects.requireNonNull(tryText, "tryText");
        Objects.requireNonNull(expect, "expect");
        Objects.requireNonNull(check, "check");
    }

    /** A step only a person can judge. */
    public static ChecklistStep of(Component tryText, Component expect) {
        return new ChecklistStep(tryText, expect, Optional.empty());
    }

    /** A step the smoke test checks with {@code check}. */
    public static ChecklistStep checked(Component tryText, Component expect, StepCheck check) {
        return new ChecklistStep(tryText, expect, Optional.of(check));
    }
}
