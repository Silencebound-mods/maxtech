package dev.silencebound.maxtech.lib.client.logic;

/**
 * Reads one live value of a running rule from the host's own value type (Storage's editor payloads), so the canvas and
 * the diagram take the host's lists without copying them. Client thread.
 *
 * @param <V>
 *            the host's live value type
 */
public interface LiveReader<V> {
    /** The node the value belongs to. */
    int node(V value);

    /** The output (or live line entry) the value is for. */
    String output(V value);

    /** The value. */
    long value(V value);
}
