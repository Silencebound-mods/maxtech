package dev.silencebound.maxtech.lib.api.showcase;

import java.util.Optional;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

/** What a {@link StepCheck} found: passed, failed with a reason, or not settled yet. Immutable; any thread. */
@ApiStatus.Experimental
public final class StepResult {
    private static final StepResult PASS = new StepResult(true, null);
    private static final StepResult WAITING = new StepResult(false, null);

    private final boolean passed;
    private final @Nullable Component failure;

    private StepResult(boolean passed, @Nullable Component failure) {
        this.passed = passed;
        this.failure = failure;
    }

    /** The step did what it should. */
    public static StepResult pass() {
        return PASS;
    }

    /** Not settled yet; the check runs again next tick. */
    public static StepResult waiting() {
        return WAITING;
    }

    /** The step failed; {@code why} says what was found instead of what was expected. */
    public static StepResult fail(Component why) {
        return new StepResult(false, why);
    }

    /** Passes when {@code condition} holds, else fails with {@code why}; for checks that need no waiting. */
    public static StepResult expect(boolean condition, Component why) {
        return condition ? PASS : fail(why);
    }

    /** Whether the step passed. */
    public boolean passed() {
        return passed;
    }

    /** The failure's reason, or empty for a pass or a waiting check. */
    public Optional<Component> failure() {
        return Optional.ofNullable(failure);
    }

    /** Whether the check is not settled yet. */
    public boolean isWaiting() {
        return !passed && failure == null;
    }
}
