package dev.silencebound.maxtech.lib.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.silencebound.maxtech.lib.api.config.PresetConfig;
import dev.silencebound.maxtech.lib.api.network.UnloadedChunkMode;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PresetSyncTest {
    @TempDir
    Path dir;

    private FakeConfig config;
    private PresetSync sync;
    private Path configPath;
    private Path statePath;

    @BeforeEach
    void setUp() throws IOException {
        Files.createDirectories(dir.resolve("presets"));
        config = new FakeConfig();
        sync = new PresetSync(config, "preset", new Presets(Presets.class, "maxtech_lib"), dir.resolve("presets"));
        config.onLoad(sync::sync);
        configPath = dir.resolve("maxtech_lib-server.toml");
        statePath = dir.resolve("maxtech_lib-server-preset.json");
    }

    @Test
    void freshConfigIsBroughtToThePresetAndSavedOnce() {
        config.values.put("scheduler.ownerBudgetMicros", 300);

        sync.sync(configPath);

        assertEquals(250, config.values.get("scheduler.ownerBudgetMicros"));
        assertEquals(1, config.saves, "save() re-enters sync(); the nested call must not save again");
        assertTrue(Files.isRegularFile(statePath));
    }

    @Test
    void editSurvivesSwitchingToAnotherPreset() throws IOException {
        sync.sync(configPath);
        config.values.put("scheduler.ownerBudgetMicros", 200);
        Files.writeString(dir.resolve("presets/strict.json"),
                "{\"scheduler.ownerBudgetMicros\": 50, \"networks.allowAnchors\": false}");
        config.values.put("preset", "strict");

        sync.sync(configPath);

        assertEquals(200, config.values.get("scheduler.ownerBudgetMicros"));
        assertEquals(false, config.values.get("networks.allowAnchors"));
    }

    private Map<String, Object> datapack(Map<String, JsonElement> json) {
        return BalanceFiles.overlay(List.of(new BalanceFiles.Source(0, "pack:test", "pack", json)), config, "preset")
                .values();
    }

    @Test
    void anOutOfRangeDatapackValueNeverGoesLiveOrCountsAsAnEdit() {
        sync.sync(configPath);
        Map<String, JsonElement> bad = new LinkedHashMap<>();
        bad.put("scheduler.ownerBudgetMicros", new JsonPrimitive(100_000_000));
        bad.put("networks.allowAnchors", new JsonPrimitive(false));

        sync.setOverlay(datapack(bad));

        assertEquals(250, config.values.get("scheduler.ownerBudgetMicros"));
        assertEquals(false, config.values.get("networks.allowAnchors"));
        // The ignored value must not have been recorded as what the datapack wrote: a later valid one still applies.
        sync.setOverlay(datapack(Map.of("scheduler.ownerBudgetMicros", new JsonPrimitive(400))));
        assertEquals(400, config.values.get("scheduler.ownerBudgetMicros"));
    }

    @Test
    void aSaveKeepsADatapackValueUnedited() {
        sync.sync(configPath);
        sync.setOverlay(datapack(Map.of("scheduler.ownerBudgetMicros", new JsonPrimitive(400))));

        config.save();
        sync.sync(configPath);
        sync.setOverlay(datapack(Map.of("scheduler.ownerBudgetMicros", new JsonPrimitive(500))));

        assertEquals(500, config.values.get("scheduler.ownerBudgetMicros"), "still following the datapack");
    }

    @Test
    void reloadWithoutTheFileRestoresThePresetValue() {
        sync.sync(configPath);
        sync.setOverlay(datapack(Map.of("scheduler.ownerBudgetMicros", new JsonPrimitive(400))));
        assertEquals(400, config.values.get("scheduler.ownerBudgetMicros"));

        sync.setOverlay(Map.of());

        assertEquals(250, config.values.get("scheduler.ownerBudgetMicros"));
    }

    @Test
    void customChangesNothingAndWritesNoState() {
        config.values.put("preset", PresetConfig.CUSTOM_PRESET);
        config.values.put("scheduler.ownerBudgetMicros", 300);

        sync.sync(configPath);

        assertEquals(300, config.values.get("scheduler.ownerBudgetMicros"));
        assertEquals(0, config.saves);
        assertFalse(Files.exists(statePath));
    }

    @Test
    void unknownPresetChangesNothing() {
        config.values.put("preset", "nonexistent");
        config.values.put("scheduler.ownerBudgetMicros", 300);

        sync.sync(configPath);

        assertEquals(300, config.values.get("scheduler.ownerBudgetMicros"));
        assertFalse(Files.exists(statePath));
    }

    @Test
    void syncedClientCopyWithoutFileIsIgnored() {
        config.values.put("scheduler.ownerBudgetMicros", 300);

        sync.sync(null);

        assertEquals(300, config.values.get("scheduler.ownerBudgetMicros"));
        assertEquals(0, config.saves);
    }

    @Test
    void unreadableStateFileCountsAsNoState() throws IOException {
        Files.writeString(statePath, "{ broken");
        config.values.put("scheduler.ownerBudgetMicros", 300);

        sync.sync(configPath);

        assertEquals(250, config.values.get("scheduler.ownerBudgetMicros"));
    }

    @Test
    void datapackValueBeatsThePresetAndLeavesWhenTheFileGoes() {
        sync.sync(configPath);
        sync.setOverlay(Map.of("scheduler.ownerBudgetMicros", 400));

        assertEquals(400, config.values.get("scheduler.ownerBudgetMicros"));

        sync.setOverlay(Map.of());

        assertEquals(250, config.values.get("scheduler.ownerBudgetMicros"), "untouched value back to the preset");
    }

    @Test
    void overlayBeforeTheFileLoadsAppliesOnLoad() {
        sync.setOverlay(Map.of("scheduler.ownerBudgetMicros", 400));
        assertEquals(0, config.saves, "nothing to apply to before the first load");

        sync.sync(configPath);

        assertEquals(400, config.values.get("scheduler.ownerBudgetMicros"));
    }

    @Test
    void handEditedValueSurvivesADatapackReloadAndIsLoggedOncePerReload() {
        List<String> infos = new ArrayList<>();
        sync.infoLog(infos::add);
        sync.sync(configPath);
        sync.setOverlay(Map.of("scheduler.ownerBudgetMicros", 400));
        config.values.put("scheduler.ownerBudgetMicros", 123);
        sync.sync(configPath);

        sync.setOverlay(Map.of("scheduler.ownerBudgetMicros", 500));
        sync.sync(configPath);
        sync.sync(configPath);

        assertEquals(123, config.values.get("scheduler.ownerBudgetMicros"));
        assertEquals(1, infos.size(), infos.toString());
        assertTrue(infos.get(0).contains("scheduler.ownerBudgetMicros"), infos.toString());
    }

    @Test
    void revertingTheEditHandsTheValueToTheDatapack() {
        sync.sync(configPath);
        sync.setOverlay(Map.of("scheduler.ownerBudgetMicros", 400));
        config.values.put("scheduler.ownerBudgetMicros", 123);
        sync.sync(configPath);

        config.values.put("scheduler.ownerBudgetMicros", 400);
        sync.setOverlay(Map.of("scheduler.ownerBudgetMicros", 500));

        assertEquals(500, config.values.get("scheduler.ownerBudgetMicros"));
    }

    @Test
    void customIgnoresTheDatapack() {
        List<String> infos = new ArrayList<>();
        sync.infoLog(infos::add);
        config.values.put("preset", PresetConfig.CUSTOM_PRESET);
        config.values.put("scheduler.ownerBudgetMicros", 300);
        sync.sync(configPath);

        sync.setOverlay(Map.of("scheduler.ownerBudgetMicros", 400));

        assertEquals(300, config.values.get("scheduler.ownerBudgetMicros"));
        assertEquals(1, infos.size(), infos.toString());
    }

    /** Map-backed stand-in whose save() fires the load listeners, as NeoForge's reload does. */
    private final class FakeConfig implements ValidatedConfigFile {
        final Map<String, Object> defaults = new LinkedHashMap<>();
        final Map<String, Object> values = new LinkedHashMap<>();
        final List<Consumer<@Nullable Path>> listeners = new ArrayList<>();
        int saves;

        FakeConfig() {
            defaults.put("preset", "standalone");
            defaults.put("networks.unloadedChunkMode", UnloadedChunkMode.TRUNCATE);
            defaults.put("networks.allowAnchors", true);
            defaults.put("scheduler.ownerBudgetMicros", 250);
            values.putAll(defaults);
        }

        @Override
        public Set<String> paths() {
            return defaults.keySet();
        }

        @Override
        public boolean isLoaded() {
            return true;
        }

        @Override
        public Object get(String path) {
            return Objects.requireNonNull(values.get(path), path);
        }

        @Override
        public Object defaultValue(String path) {
            return Objects.requireNonNull(defaults.get(path), path);
        }

        @Override
        public void set(String path, Object value) {
            values.put(path, value);
        }

        @Override
        public boolean accepts(String path, Object value) {
            return !path.equals("scheduler.ownerBudgetMicros") || ((Integer) value >= 1 && (Integer) value <= 10_000);
        }

        @Override
        public void save() {
            saves++;
            // NeoForge corrects a value its spec rejects to the default when it writes the file.
            for (String path : List.copyOf(values.keySet())) {
                if (!accepts(path, get(path))) {
                    values.put(path, defaults.get(path));
                }
            }
            for (Consumer<@Nullable Path> listener : listeners) {
                listener.accept(configPath);
            }
        }

        @Override
        public void onLoad(Consumer<@Nullable Path> listener) {
            listeners.add(listener);
        }
    }
}
