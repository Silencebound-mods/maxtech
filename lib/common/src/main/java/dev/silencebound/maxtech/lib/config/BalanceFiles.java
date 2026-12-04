package dev.silencebound.maxtech.lib.config;

import com.google.gson.JsonElement;
import dev.silencebound.maxtech.lib.api.config.ConfigFile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Datapack balance files of one mod ({@code data/<namespace>/<modid>/balance/*.json}): flat objects of dotted config
 * paths to values, the same keys as the preset JSON. They are merged in pack order (a later pack wins) and, within a
 * pack, in file name order, and checked against the config's spec. Pure; reload threads.
 */
final class BalanceFiles {
    private BalanceFiles() {
    }

    /**
     * One balance file.
     *
     * @param pack
     *            the position of its pack in the server's pack list; higher is applied later and wins
     * @param name
     *            the file's id, for ordering within a pack and for messages
     * @param packId
     *            the pack's id, for messages
     */
    record Source(int pack, String name, String packId, Map<String, JsonElement> values) {
    }

    /**
     * @param values
     *            typed values to lay over the preset, by config path
     * @param problems
     *            one message per ignored entry, to log once per reload
     */
    record Overlay(Map<String, Object> values, List<String> problems) {
        static final Overlay EMPTY = new Overlay(Map.of(), List.of());
    }

    /**
     * Merges {@code sources} into typed values for {@code file}. Keys that are no config value, the {@code presetPath}
     * itself, values that do not fit the value's type and values the spec's range or validator rejects are left out and
     * reported.
     */
    static Overlay overlay(List<Source> sources, ConfigFile file, String presetPath) {
        List<Source> ordered = new ArrayList<>(sources);
        ordered.sort(Comparator.comparingInt(Source::pack).thenComparing(Source::name));
        Map<String, Object> values = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        for (Source source : ordered) {
            for (Map.Entry<String, JsonElement> entry : source.values().entrySet()) {
                String path = entry.getKey();
                if (path.equals(presetPath)) {
                    problems.add("Ignoring '" + path + "' in balance file " + source.name() + " (" + source.packId()
                            + "): the preset is chosen in the server config only");
                    continue;
                }
                if (!file.paths().contains(path)) {
                    problems.add("Ignoring '" + path + "' in balance file " + source.name() + " (" + source.packId()
                            + "): not a config value");
                    continue;
                }
                Optional<Object> value = PresetValues.fromJson(entry.getValue(), file.defaultValue(path));
                if (value.isEmpty()) {
                    problems.add("Ignoring '" + path + "' in balance file " + source.name() + " (" + source.packId()
                            + "): " + entry.getValue() + " does not fit the value's type");
                    continue;
                }
                if (file instanceof ValidatedConfigFile checked && !checked.accepts(path, value.get())) {
                    problems.add("Ignoring '" + path + "' in balance file " + source.name() + " (" + source.packId()
                            + "): " + entry.getValue() + " is outside the allowed values");
                    continue;
                }
                values.put(path, value.get());
            }
        }
        return new Overlay(Collections.unmodifiableMap(values), List.copyOf(problems));
    }
}
