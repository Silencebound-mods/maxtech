package dev.silencebound.maxtech.lib.config;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.config.ConfigFile;
import dev.silencebound.maxtech.lib.api.config.PresetConfig;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Applies the configured preset to a loaded config file. What the preset last wrote is kept in a state file next to the
 * config ({@code <config>-preset.json}); {@link PresetApplier} uses it to tell untouched values from edited ones.
 *
 * <p>
 * The world's datapack balance files ({@link BalanceFiles}) lie over the preset: an untouched value follows the
 * datapack, an edited one is kept (server config wins), and {@code custom} ignores them as it ignores presets. Values
 * are written to the file, so they reach the usual config readers and the clients' synced copy.
 */
final class PresetSync {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String STATE_SUFFIX = "-preset.json";

    private final ConfigFile file;
    private final String presetPath;
    private final Presets presets;
    private final Path overrideDirectory;
    private final ReentrantLock lock = new ReentrantLock();
    /** The latest reload not yet applied: one that came while another thread held {@link #lock}. */
    private final AtomicReference<@Nullable Path> pending = new AtomicReference<>();
    private Map<String, Object> overlay = Map.of();
    // Bumped per datapack reload; shadowed keys and an ignored overlay are logged once per generation.
    private int overlayGeneration;
    private int reportedGeneration;
    private @Nullable Path lastPath;
    private Consumer<String> info = LOGGER::info;

    PresetSync(ConfigFile file, String presetPath, Presets presets, Path overrideDirectory) {
        this.file = file;
        this.presetPath = presetPath;
        this.presets = presets;
        this.overrideDirectory = overrideDirectory;
    }

    /**
     * The config file loaded or reloaded: applies the preset. FML calls this while holding the mod's config lock, from
     * its file watcher thread too, and saving takes that lock. So while another thread applies the preset (and saves,
     * which fires its own reload) this leaves the reload to that thread and returns at once: waiting deadlocked a
     * datapack reload on the server thread against the watcher.
     */
    void sync(@Nullable Path configPath) {
        // A client's synced copy of the server config has no file; the server has already applied the preset. save()
        // fires a reload that re-enters here on the same thread; the nested call has nothing left to do.
        if (configPath == null || lock.isHeldByCurrentThread()) {
            return;
        }
        pending.set(configPath);
        applyPending();
    }

    /**
     * Applies a reload no thread has applied yet. A thread that finds the lock taken leaves its reload here for the
     * holder, which checks again after unlocking, so none is lost.
     */
    private void applyPending() {
        while (pending.get() != null && lock.tryLock()) {
            try {
                Path path = pending.getAndSet(null);
                if (path != null) {
                    syncLocked(path);
                }
            } finally {
                lock.unlock();
            }
        }
    }

    private void syncLocked(Path configPath) {
        lastPath = configPath;
        try {
            if (apply(configPath)) {
                file.save();
            }
        } catch (IOException e) {
            LOGGER.error("Could not apply the config preset to {}", configPath, e);
        }
    }

    /**
     * Replaces the datapack values laid over the preset and applies them at once if the file is loaded (on
     * {@code /reload}); otherwise the next load applies them (on world load the datapacks load before server configs).
     */
    void setOverlay(Map<String, Object> values) {
        lock.lock();
        try {
            overlay = values;
            overlayGeneration++;
            Path path = lastPath;
            if (path != null && file.isLoaded()) {
                syncLocked(path);
            }
        } finally {
            lock.unlock();
        }
        applyPending();
    }

    /** Where the once-per-reload info lines go; tests capture them. */
    void infoLog(Consumer<String> sink) {
        info = sink;
    }

    /** Sets the values the preset and the overlay change; true when the file needs saving. */
    private boolean apply(Path configPath) throws IOException {
        String name = (String) file.get(presetPath);
        boolean report = overlayGeneration != reportedGeneration;
        reportedGeneration = overlayGeneration;
        if (PresetConfig.CUSTOM_PRESET.equals(name)) {
            if (report && !overlay.isEmpty()) {
                info.accept("Config preset is custom; datapack balance values " + overlay.keySet() + " are ignored");
            }
            return false;
        }
        Optional<Map<String, JsonElement>> preset = presets.load(name, overrideDirectory);
        if (preset.isEmpty()) {
            LOGGER.warn("Unknown config preset '{}'; leaving values as they are. Built-in presets are standalone, pack"
                    + " and custom; others go in {}", name, overrideDirectory);
            return false;
        }
        Map<String, Object> target = typed(preset.get(), "preset " + name);
        target.putAll(overlay);
        Map<String, Object> current = new LinkedHashMap<>();
        for (String path : target.keySet()) {
            current.put(path, file.get(path));
        }
        Path statePath = statePath(configPath);
        PresetApplier.Result result = PresetApplier.apply(target, current, readState(statePath));
        boolean changed = !result.changes().isEmpty();
        if (changed) {
            result.changes().forEach(file::set);
            LOGGER.info("Config preset '{}' set {}", name, result.changes().keySet());
        }
        writeState(statePath, name, result.applied());
        if (report) {
            reportShadowed(current, result.changes());
        }
        return changed;
    }

    /** Logs the datapack values an edited config value keeps from taking effect. */
    private void reportShadowed(Map<String, Object> current, Map<String, Object> changes) {
        List<String> shadowed = new ArrayList<>();
        for (Map.Entry<String, Object> entry : overlay.entrySet()) {
            String path = entry.getKey();
            Object value = changes.containsKey(path) ? changes.get(path) : current.get(path);
            if (!entry.getValue().equals(value)) {
                shadowed.add(path);
            }
        }
        if (!shadowed.isEmpty()) {
            info.accept("Edited server config values win over the datapack balance values for " + shadowed);
        }
    }

    /** Converts JSON to typed values, skipping (with a warning) paths the config lacks and values of the wrong type. */
    private Map<String, Object> typed(Map<String, JsonElement> json, String source) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
            String path = entry.getKey();
            if (path.equals(presetPath) || !file.paths().contains(path)) {
                LOGGER.warn("Ignoring '{}' in {}: not a config value", path, source);
                continue;
            }
            Optional<Object> value = PresetValues.fromJson(entry.getValue(), file.defaultValue(path));
            if (value.isEmpty()) {
                LOGGER.warn("Ignoring '{}' in {}: {} does not fit the value's type", path, source, entry.getValue());
                continue;
            }
            values.put(path, value.get());
        }
        return values;
    }

    private Map<String, Object> readState(Path statePath) {
        if (!Files.isRegularFile(statePath)) {
            return Map.of();
        }
        try (Reader reader = Files.newBufferedReader(statePath, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (root.isJsonObject() && root.getAsJsonObject().get("values") instanceof JsonObject values) {
                Map<String, JsonElement> json = new LinkedHashMap<>();
                values.entrySet().forEach(entry -> json.put(entry.getKey(), entry.getValue()));
                return typed(json, statePath.toString());
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Ignoring unreadable preset state {}; untouched values will be reset to the preset", statePath,
                    e);
        }
        return Map.of();
    }

    private static void writeState(Path statePath, String preset, Map<String, Object> applied) throws IOException {
        JsonObject values = new JsonObject();
        applied.forEach((path, value) -> values.add(path, PresetValues.toJson(value)));
        JsonObject root = new JsonObject();
        root.addProperty("preset", preset);
        root.add("values", values);
        try (Writer writer = Files.newBufferedWriter(statePath, StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(root, writer);
        }
    }

    private static Path statePath(Path configPath) {
        String fileName = configPath.getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        return configPath.resolveSibling(base + STATE_SUFFIX);
    }
}
