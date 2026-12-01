package dev.silencebound.maxtech.lib.api.save;

import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;
import org.jetbrains.annotations.ApiStatus;

/**
 * Turns the game's saving views into {@link SaveInput} and {@link SaveOutput} and back, for block entities that hand
 * their save to api types. On Minecraft 1.21.1 the game's views are Lib's stand-ins for 26.1's
 * {@code ValueInput}/{@code ValueOutput} ({@code lib.shim.saving}, internal); a move to 26.1 changes these signatures
 * to the real types (a Lib major version). Views are cheap and not cached; make them where the save or load happens.
 * Any thread, as long as each view stays on one.
 */
@ApiStatus.Experimental
public final class SaveViews {
    private SaveViews() {
    }

    /** A {@link SaveInput} reading {@code input}. */
    public static SaveInput input(ValueInput input) {
        return new ValueSaveInput(input);
    }

    /** A {@link SaveOutput} writing into {@code output}. */
    public static SaveOutput output(ValueOutput output) {
        return new ValueSaveOutput(output);
    }

    /**
     * The game's view under {@code input}, for code that hands it on to something that takes the game's type.
     *
     * @throws IllegalArgumentException
     *             when {@code input} was not made by Lib (every input Lib passes to api code is)
     */
    public static ValueInput unwrap(SaveInput input) {
        if (input instanceof ValueSaveInput view) {
            return view.delegate();
        }
        throw new IllegalArgumentException("Not a SaveInput made by MaxTech Lib: " + input.getClass().getName());
    }

    /**
     * The game's view under {@code output}, for code that hands it on to something that takes the game's type.
     *
     * @throws IllegalArgumentException
     *             when {@code output} was not made by Lib (every output Lib passes to api code is)
     */
    public static ValueOutput unwrap(SaveOutput output) {
        if (output instanceof ValueSaveOutput view) {
            return view.delegate();
        }
        throw new IllegalArgumentException("Not a SaveOutput made by MaxTech Lib: " + output.getClass().getName());
    }
}
