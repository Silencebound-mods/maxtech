package dev.silencebound.maxtech.lib.conduit;

import dev.silencebound.maxtech.lib.shim.saving.Nbt;
import dev.silencebound.maxtech.lib.shim.saving.ValueInput;
import dev.silencebound.maxtech.lib.shim.saving.ValueOutput;

/**
 * How a conduit's render value ({@link ConduitBlockEntity#renderValue()}) is saved and synced: under its own key, and
 * only when non-zero, so conduits that never set one (all of Storage's cables) save and sync exactly as before.
 */
final class ConduitRenderValue {
    static final String KEY = "render_value";

    private ConduitRenderValue() {
    }

    static void write(ValueOutput output, int renderValue) {
        if (renderValue != 0) {
            output.putInt(KEY, renderValue);
        }
    }

    /** The saved value, or 0 for data without one. */
    static int read(ValueInput input) {
        return Nbt.getIntOr(input, KEY, 0);
    }
}
