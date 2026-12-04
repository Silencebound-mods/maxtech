package dev.silencebound.maxtech.lib.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import dev.silencebound.maxtech.lib.api.config.ConfigFile;
import dev.silencebound.maxtech.lib.api.network.UnloadedChunkMode;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Merge order and checks of datapack balance files ({@link BalanceFiles}). */
class BalanceFilesTest {
    private static final SpecFile FILE = new SpecFile();

    @Test
    void laterPackWinsWhateverTheFileNames() {
        var overlay = BalanceFiles.overlay(
                List.of(source(1, "a:z", Map.of("scheduler.ownerBudgetMicros", new JsonPrimitive(300))),
                        source(0, "z:a", Map.of("scheduler.ownerBudgetMicros", new JsonPrimitive(100)))),
                FILE, "preset");

        assertEquals(Map.of("scheduler.ownerBudgetMicros", 300), overlay.values());
        assertEquals(List.of(), overlay.problems());
    }

    @Test
    void withinAPackTheLaterFileNameWins() {
        var overlay = BalanceFiles
                .overlay(
                        List.of(source(0, "pack:b", Map.of("networks.allowAnchors", new JsonPrimitive(false))),
                                source(0, "pack:a",
                                        Map.of("networks.allowAnchors", new JsonPrimitive(true),
                                                "networks.unloadedChunkMode", new JsonPrimitive("pause")))),
                        FILE, "preset");

        assertEquals(Map.of("networks.allowAnchors", false, "networks.unloadedChunkMode", UnloadedChunkMode.PAUSE),
                overlay.values());
    }

    @Test
    void unknownKeysWrongTypesAndThePresetAreReportedAndLeftOut() {
        Map<String, JsonElement> values = new LinkedHashMap<>();
        values.put("preset", new JsonPrimitive("pack"));
        values.put("no.such.value", new JsonPrimitive(1));
        values.put("scheduler.ownerBudgetMicros", new JsonPrimitive("lots"));
        values.put("networks.allowAnchors", new JsonPrimitive(false));

        var overlay = BalanceFiles.overlay(List.of(source(0, "pack:bad", values)), FILE, "preset");

        assertEquals(Map.of("networks.allowAnchors", false), overlay.values());
        assertEquals(3, overlay.problems().size(), overlay.problems().toString());
        assertTrue(
                overlay.problems().get(1).contains("no.such.value") && overlay.problems().get(1).contains("pack:bad"),
                overlay.problems().toString());
    }

    private static BalanceFiles.Source source(int pack, String name, Map<String, JsonElement> values) {
        return new BalanceFiles.Source(pack, name, "pack" + pack, values);
    }

    /** A spec with a few of Lib's paths; only paths() and defaultValue() are read. */
    private static final class SpecFile implements ConfigFile {
        final Map<String, Object> defaults = new LinkedHashMap<>();

        SpecFile() {
            defaults.put("preset", "standalone");
            defaults.put("networks.unloadedChunkMode", UnloadedChunkMode.TRUNCATE);
            defaults.put("networks.allowAnchors", true);
            defaults.put("scheduler.ownerBudgetMicros", 250);
        }

        @Override
        public Set<String> paths() {
            return defaults.keySet();
        }

        @Override
        public boolean isLoaded() {
            return false;
        }

        @Override
        public Object get(String path) {
            throw new IllegalStateException("not loaded");
        }

        @Override
        public Object defaultValue(String path) {
            return Objects.requireNonNull(defaults.get(path), path);
        }

        @Override
        public void set(String path, Object value) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void save() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void onLoad(Consumer<@Nullable Path> listener) {
        }
    }
}
