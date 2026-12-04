package dev.silencebound.maxtech.storage.terminal.encoding;

import dev.silencebound.maxtech.storage.network.NetworkDevice;
import dev.silencebound.maxtech.storage.terminal.TerminalSource;

/**
 * An encoding terminal in either form, the block or the part on a cable: a network terminal that also holds the recipe
 * being written ({@link EncodingState}). {@code TerminalMenu} opens with the encoding panel for any source of this
 * type. Server thread.
 */
public interface EncodingTerminal extends TerminalSource, NetworkDevice {
    /** The recipe being written, saved with the terminal. */
    EncodingState encoding();
}
