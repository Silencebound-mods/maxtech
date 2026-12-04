package dev.silencebound.maxtech.lib.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.silencebound.maxtech.lib.api.config.ConfigFile;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

/**
 * Datapack-driven balance: every preset config ({@link LibPresetConfig}) reads its mod's balance files
 * ({@code data/<namespace>/<modid>/balance/*.json}) on server start and {@code /reload} and lays them over its preset
 * ({@link PresetSync}). Problems in the files are logged once per reload. Values land in the config file, so readers
 * keep reading the usual config suppliers; nothing is looked up per read.
 */
public final class BalanceData {
    /** The folder under {@code data/<namespace>/<modid>/} that holds balance files. */
    public static final String FOLDER = "balance";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<Entry> CONFIGS = new CopyOnWriteArrayList<>();

    private record Entry(String modId, ConfigFile file, String presetPath, PresetSync sync) {
    }

    private BalanceData() {
    }

    /** Adds a registered preset config; {@link LibPresetConfig#register()} calls it during mod construction. */
    static void register(String modId, ConfigFile file, String presetPath, PresetSync sync) {
        CONFIGS.add(new Entry(modId, file, presetPath, sync));
    }

    /** The server reload listener; the loader adds it on {@code AddReloadListenerEvent}. */
    public static SimplePreparableReloadListener<?> reloadListener() {
        return new Listener(FOLDER);
    }

    /**
     * Reads every mod's balance files from {@code folder} and applies them, as a reload does. Server thread. Returns
     * the problems found (each also logged once). The GameTests read a test folder through this.
     */
    public static List<String> reload(ResourceManager manager, String folder) {
        return apply(read(manager, folder, modIds()));
    }

    private static List<String> modIds() {
        List<String> ids = new ArrayList<>();
        for (Entry entry : CONFIGS) {
            ids.add(entry.modId());
        }
        return ids;
    }

    /**
     * The balance files of each of {@code modIds} in {@code manager}, in no merge order yet; unreadable ones are logged
     * and left out.
     */
    static Map<String, List<BalanceFiles.Source>> read(ResourceManager manager, String folder, List<String> modIds) {
        Map<String, Integer> packOrder = new HashMap<>();
        List<PackResources> packs = manager.listPacks().toList();
        for (int i = 0; i < packs.size(); i++) {
            packOrder.put(packs.get(i).packId(), i);
        }
        Map<String, List<BalanceFiles.Source>> sources = new LinkedHashMap<>();
        for (String modId : modIds) {
            List<BalanceFiles.Source> files = new ArrayList<>();
            FileToIdConverter lister = FileToIdConverter.json(modId + "/" + folder);
            for (Map.Entry<ResourceLocation, List<Resource>> stack : lister.listMatchingResourceStacks(manager)
                    .entrySet()) {
                String name = lister.fileToId(stack.getKey()).toString();
                List<Resource> resources = stack.getValue();
                for (int i = 0; i < resources.size(); i++) {
                    Resource resource = resources.get(i);
                    // A pack not in the list (none expected) sorts after the known ones, in stack order.
                    int pack = packOrder.getOrDefault(resource.sourcePackId(), packs.size() + i);
                    readFile(resource, name).ifPresent(
                            values -> files.add(new BalanceFiles.Source(pack, name, resource.sourcePackId(), values)));
                }
            }
            sources.put(modId, files);
        }
        return sources;
    }

    private static Optional<Map<String, JsonElement>> readFile(Resource resource, String name) {
        try (Reader reader = resource.openAsReader()) {
            JsonElement root = JsonParser.parseReader(reader);
            if (root instanceof JsonObject object) {
                Map<String, JsonElement> values = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                    values.put(entry.getKey(), entry.getValue());
                }
                return Optional.of(values);
            }
            LOGGER.warn("Ignoring balance file {} ({}): not a JSON object", name, resource.sourcePackId());
        } catch (IOException | JsonParseException e) {
            LOGGER.warn("Ignoring balance file {} ({}): {}", name, resource.sourcePackId(), e.getMessage());
        }
        return Optional.empty();
    }

    private static List<String> apply(Map<String, List<BalanceFiles.Source>> sources) {
        List<String> problems = new ArrayList<>();
        for (Entry entry : CONFIGS) {
            List<BalanceFiles.Source> files = sources.getOrDefault(entry.modId(), List.of());
            BalanceFiles.Overlay overlay = BalanceFiles.overlay(files, entry.file(), entry.presetPath());
            for (String problem : overlay.problems()) {
                LOGGER.warn("{}: {}", entry.modId(), problem);
            }
            problems.addAll(overlay.problems());
            if (!overlay.values().isEmpty()) {
                LOGGER.info("{}: datapack balance values for {}", entry.modId(), overlay.values().keySet());
            }
            entry.sync().setOverlay(overlay.values());
        }
        return problems;
    }

    /** Reads the files on the reload's worker thread and applies them on the server thread. */
    private static final class Listener extends SimplePreparableReloadListener<Map<String, List<BalanceFiles.Source>>> {
        private final String folder;

        Listener(String folder) {
            this.folder = folder;
        }

        @Override
        protected Map<String, List<BalanceFiles.Source>> prepare(ResourceManager manager, ProfilerFiller profiler) {
            return read(manager, folder, modIds());
        }

        @Override
        protected void apply(Map<String, List<BalanceFiles.Source>> sources, ResourceManager manager,
                ProfilerFiller profiler) {
            BalanceData.apply(sources);
        }
    }
}
