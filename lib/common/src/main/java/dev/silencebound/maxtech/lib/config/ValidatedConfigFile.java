package dev.silencebound.maxtech.lib.config;

import dev.silencebound.maxtech.lib.api.config.ConfigFile;

/**
 * A {@link ConfigFile} that can say whether a value fits the spec's own range or validator, which {@link #set} does not
 * check. The loader's file implements it; datapack balance values are checked through it before they are applied.
 */
public interface ValidatedConfigFile extends ConfigFile {
    /** Whether {@code value}, already of the value's type, passes the spec's range or validator for {@code path}. */
    boolean accepts(String path, Object value);
}
