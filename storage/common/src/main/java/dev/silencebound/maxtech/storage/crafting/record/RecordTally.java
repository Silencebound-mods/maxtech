package dev.silencebound.maxtech.storage.crafting.record;

import it.unimi.dsi.fastutil.objects.Object2LongLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What one machine took in and gave out while it was recorded, from looks at its contents (batch D). Each look gives
 * the amounts per key in slots that take inserts (input slots) and in slots that do not (output slots). The first look
 * is the baseline.
 *
 * <p>
 * An input is a key that rose in an input slot before the machine used anything, counted as its highest rise above the
 * baseline, so a stack that is put in, used and topped up again stays one craft's worth. An output is every rise in an
 * output slot, summed, and a key new to the input slots that rose once the machine used something (a machine whose
 * output tank or slot also takes inserts). Falls only mark that the machine used something; taking outputs out changes
 * nothing. Plain logic; not thread-safe.
 *
 * @param <K>
 *            the key type
 */
public final class RecordTally<K> {
    private final Object2LongOpenHashMap<K> lastIn = new Object2LongOpenHashMap<>();
    private final Object2LongOpenHashMap<K> lastOut = new Object2LongOpenHashMap<>();
    private final Object2LongOpenHashMap<K> baseIn = new Object2LongOpenHashMap<>();
    private final Object2LongLinkedOpenHashMap<K> inputs = new Object2LongLinkedOpenHashMap<>();
    private final Object2LongLinkedOpenHashMap<K> outputs = new Object2LongLinkedOpenHashMap<>();
    private boolean started;
    private boolean used;

    /**
     * One look at the machine: {@code in} holds the amounts in its input slots, {@code out} those in its output slots.
     * Returns whether anything changed since the last look; the first look only sets the baseline.
     */
    public boolean observe(Map<K, Long> in, Map<K, Long> out) {
        if (!started) {
            started = true;
            copy(in, lastIn);
            copy(in, baseIn);
            copy(out, lastOut);
            return false;
        }
        boolean changed = false;
        // Falls first: a key that shows up in an input slot in the same look the machine used something is an output.
        for (Object2LongMap.Entry<K> last : lastIn.object2LongEntrySet()) {
            if (amount(in, last.getKey()) < last.getLongValue()) {
                used = true;
                changed = true;
            }
        }
        for (Map.Entry<K, Long> entry : in.entrySet()) {
            K key = entry.getKey();
            long now = entry.getValue();
            long rise = now - lastIn.getLong(key);
            if (rise <= 0) {
                continue;
            }
            changed = true;
            if (!used || inputs.containsKey(key)) {
                long above = now - baseIn.getLong(key);
                if (above > inputs.getLong(key)) {
                    inputs.put(key, above);
                }
            } else {
                outputs.addTo(key, rise);
            }
        }
        for (Map.Entry<K, Long> entry : out.entrySet()) {
            long rise = entry.getValue() - lastOut.getLong(entry.getKey());
            if (rise > 0) {
                outputs.addTo(entry.getKey(), rise);
                changed = true;
            }
        }
        for (Object2LongMap.Entry<K> last : lastOut.object2LongEntrySet()) {
            if (amount(out, last.getKey()) < last.getLongValue()) {
                changed = true;
            }
        }
        copy(in, lastIn);
        copy(out, lastOut);
        return changed;
    }

    private static <K> long amount(Map<K, Long> map, K key) {
        Long value = map.get(key);
        return value == null ? 0 : value;
    }

    private static <K> void copy(Map<K, Long> from, Object2LongOpenHashMap<K> into) {
        into.clear();
        for (Map.Entry<K, Long> entry : from.entrySet()) {
            if (entry.getValue() > 0) {
                into.put(entry.getKey(), entry.getValue().longValue());
            }
        }
    }

    /** Whether an output was seen. */
    public boolean outputsSeen() {
        return !outputs.isEmpty();
    }

    /** The inputs noted, in the order they were first seen. */
    public List<Map.Entry<K, Long>> inputs() {
        return entries(inputs);
    }

    /** The outputs noted, in the order they were first seen. */
    public List<Map.Entry<K, Long>> outputs() {
        return entries(outputs);
    }

    private static <K> List<Map.Entry<K, Long>> entries(Object2LongLinkedOpenHashMap<K> map) {
        List<Map.Entry<K, Long>> list = new ArrayList<>(map.size());
        for (Object2LongMap.Entry<K> entry : map.object2LongEntrySet()) {
            list.add(Map.entry(entry.getKey(), entry.getLongValue()));
        }
        return list;
    }
}
