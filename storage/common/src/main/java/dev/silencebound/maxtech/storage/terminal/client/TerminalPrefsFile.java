package dev.silencebound.maxtech.storage.terminal.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.terminal.TerminalKind;
import dev.silencebound.maxtech.storage.terminal.TerminalPins;
import dev.silencebound.maxtech.storage.terminal.TerminalPrefs;
import dev.silencebound.maxtech.storage.terminal.TerminalSize;
import dev.silencebound.maxtech.storage.terminal.TerminalView;
import dev.silencebound.maxtech.storage.terminal.ResourceTypeChoice;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import org.slf4j.Logger;

/**
 * Keeps the player's {@link TerminalPrefs} in {@code config/maxtech_storage-terminal.json} of the game directory, so
 * pins, tabs, the grid's view and the screen sizes follow the player into every world and server on this machine. Keys
 * are written with the registries of the world that is open; a pin whose item no longer exists is skipped on load and
 * dropped at the next save. Client thread.
 */
public final class TerminalPrefsFile {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FILE = "maxtech_storage-terminal.json";
    private static final TerminalPrefs<StoredKey<?>> PREFS = new TerminalPrefs<>();
    private static boolean loaded;

    private TerminalPrefsFile() {
    }

    /** The prefs, read from the file the first time a terminal opens in this game session. */
    public static TerminalPrefs<StoredKey<?>> get(RegistryAccess registries) {
        if (!loaded) {
            loaded = true;
            load(registries);
        }
        return PREFS;
    }

    /** Writes the pins, tabs and view if they changed; called when a terminal screen closes. */
    public static void save(RegistryAccess registries) {
        if (!PREFS.isDirty()) {
            return;
        }
        JsonObject root = write(PREFS, registries.createSerializationContext(JsonOps.INSTANCE));
        try {
            Path path = path();
            Files.createDirectories(path.getParent());
            Files.writeString(path, root.toString(), StandardCharsets.UTF_8);
            PREFS.markSaved();
        } catch (IOException e) {
            LOGGER.warn("Could not save the terminal pins and tabs", e);
        }
    }

    private static void load(RegistryAccess registries) {
        Path path = path();
        if (!Files.isRegularFile(path)) {
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
            read(root, registries.createSerializationContext(JsonOps.INSTANCE), PREFS);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read the terminal pins and tabs from {}", path, e);
        }
    }

    /** The prefs as the file's JSON: {@code pins}, {@code tabs}, {@code view} and {@code sizes} by terminal kind. */
    static JsonObject write(TerminalPrefs<StoredKey<?>> prefs, DynamicOps<JsonElement> ops) {
        JsonObject root = new JsonObject();
        JsonArray pins = TerminalPins.write(prefs.pins(), ops);
        JsonArray tabs = new JsonArray();
        for (String tab : prefs.tabs()) {
            tabs.add(tab);
        }
        root.add("pins", pins);
        root.add("tabs", tabs);
        JsonObject kinds = new JsonObject();
        for (Map.Entry<TerminalKind, ResourceTypeChoice> entry : prefs.choices().entrySet()) {
            ResourceTypeChoice choice = entry.getValue();
            JsonObject saved = new JsonObject();
            JsonArray ids = new JsonArray();
            for (ResourceLocation id : choice.named()) {
                ids.add(id.toString());
            }
            saved.add(choice.isOnly() ? "only" : "hiding", ids);
            kinds.add(entry.getKey().serialName(), saved);
        }
        root.add("kinds", kinds);
        JsonObject sizes = new JsonObject();
        for (Map.Entry<TerminalKind, TerminalSize> entry : prefs.sizes().entrySet()) {
            sizes.addProperty(entry.getKey().serialName(), entry.getValue().serialName());
        }
        root.add("terminalSizes", sizes);
        root.addProperty("railExpanded", prefs.railExpanded());
        JsonObject groupTabs = new JsonObject();
        for (Map.Entry<String, String> entry : prefs.groupTabs().entrySet()) {
            groupTabs.addProperty(entry.getKey(), entry.getValue());
        }
        root.add("groupTabs", groupTabs);
        JsonArray history = new JsonArray();
        for (String search : prefs.history().entries()) {
            history.add(search);
        }
        root.add("searchHistory", history);
        return root;
    }

    /**
     * Loads {@code root} into {@code prefs}. A terminal kind without a saved choice takes the one the file's old
     * {@code view} ({@code all}, {@code items}, {@code fluids}, shared by every terminal) stands for, else
     * {@link ResourceTypeChoice#ALL}.
     */
    static void read(JsonObject root, DynamicOps<JsonElement> ops, TerminalPrefs<StoredKey<?>> prefs) {
        List<StoredKey<?>> pins = root.get("pins") instanceof JsonArray array
                ? TerminalPins.read(array, ops)
                : List.of();
        List<String> tabs = new ArrayList<>();
        if (root.get("tabs") instanceof JsonArray array) {
            for (JsonElement element : array) {
                if (element.isJsonPrimitive()) {
                    tabs.add(element.getAsString());
                }
            }
        }
        String view = root.get("view") instanceof JsonPrimitive primitive && primitive.isString()
                ? primitive.getAsString()
                : null;
        Map<TerminalKind, TerminalSize> sizes = new EnumMap<>(TerminalKind.class);
        // The sizes' names changed (tall is medium now, fill is fit): old files keep theirs under "sizes".
        boolean legacy = !(root.get("terminalSizes") instanceof JsonObject);
        if ((legacy ? root.get("sizes") : root.get("terminalSizes")) instanceof JsonObject object) {
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                TerminalKind kind = TerminalKind.bySerialName(entry.getKey());
                if (kind != null && entry.getValue() instanceof JsonPrimitive size && size.isString()) {
                    sizes.put(kind,
                            legacy
                                    ? TerminalSize.fromLegacy(size.getAsString())
                                    : TerminalSize.bySerialName(size.getAsString()));
                }
            }
        }
        Map<TerminalKind, ResourceTypeChoice> choices = new EnumMap<>(TerminalKind.class);
        if (root.get("kinds") instanceof JsonObject object) {
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                TerminalKind kind = TerminalKind.bySerialName(entry.getKey());
                ResourceTypeChoice choice = entry.getValue() instanceof JsonObject saved ? choice(saved) : null;
                if (kind != null && choice != null) {
                    choices.put(kind, choice);
                }
            }
        }
        ResourceTypeChoice old = ResourceTypeChoice.of(TerminalView.bySerialName(view));
        if (!old.equals(ResourceTypeChoice.ALL)) {
            for (TerminalKind kind : TerminalKind.values()) {
                choices.putIfAbsent(kind, old);
            }
        }
        boolean rail = !(root.get("railExpanded") instanceof JsonPrimitive primitive && primitive.isBoolean())
                || primitive.getAsBoolean();
        prefs.load(pins, tabs, choices, sizes, rail);
        Map<String, String> lastTabs = new java.util.LinkedHashMap<>();
        if (root.get("groupTabs") instanceof JsonObject object) {
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                if (entry.getValue() instanceof JsonPrimitive tab && tab.isString()) {
                    lastTabs.put(entry.getKey(), tab.getAsString());
                }
            }
        }
        prefs.loadGroupTabs(lastTabs);
        List<String> searches = new ArrayList<>();
        if (root.get("searchHistory") instanceof JsonArray array) {
            for (JsonElement element : array) {
                if (element instanceof JsonPrimitive primitive && primitive.isString()) {
                    searches.add(primitive.getAsString());
                }
            }
        }
        prefs.history().load(searches);
    }

    /** A saved choice: {@code only} or {@code hiding} with kind ids; null when it is neither. */
    private static @Nullable ResourceTypeChoice choice(JsonObject saved) {
        boolean only = saved.has("only");
        if (!(saved.get(only ? "only" : "hiding") instanceof JsonArray array)) {
            return null;
        }
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        for (JsonElement element : array) {
            ResourceLocation id = element instanceof JsonPrimitive primitive && primitive.isString()
                    ? ResourceLocation.tryParse(primitive.getAsString())
                    : null;
            if (id != null) {
                ids.add(id);
            }
        }
        return only ? ResourceTypeChoice.only(ids) : ResourceTypeChoice.hiding(ids);
    }

    private static Path path() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(FILE);
    }
}
