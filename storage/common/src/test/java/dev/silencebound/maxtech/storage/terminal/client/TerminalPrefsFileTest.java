package dev.silencebound.maxtech.storage.terminal.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.lib.api.resource.StoredKey;
import dev.silencebound.maxtech.storage.terminal.TerminalKind;
import dev.silencebound.maxtech.storage.terminal.TerminalPrefs;
import dev.silencebound.maxtech.storage.terminal.TerminalSize;
import dev.silencebound.maxtech.storage.terminal.ResourceTypeChoice;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The prefs file's JSON without a game: the kind choices and tabs survive a write and a read (no pins, so no
 * registries).
 */
class TerminalPrefsFileTest {
    private static final ResourceLocation FLUID = ResourceLocation.fromNamespaceAndPath("maxtech_lib", "fluid");
    private static final ResourceLocation CHEMICAL = ResourceLocation.fromNamespaceAndPath("maxtech_lib",
            "mekanism_chemical");

    @Test
    void choicesAndTabsSurviveTheFile() {
        TerminalPrefs<StoredKey<?>> saved = new TerminalPrefs<>();
        saved.addTab("@minecraft");
        ResourceTypeChoice chemicalsOnly = ResourceTypeChoice.only(Set.of(CHEMICAL));
        ResourceTypeChoice noFluids = ResourceTypeChoice.hiding(Set.of(FLUID));
        saved.setChoice(TerminalKind.TERMINAL, chemicalsOnly);
        saved.setChoice(TerminalKind.PATTERN, noFluids);
        saved.setSize(TerminalKind.PATTERN, TerminalSize.FIT);
        saved.setSize(TerminalKind.TERMINAL, TerminalSize.TALL);
        JsonObject json = TerminalPrefsFile.write(saved, JsonOps.INSTANCE);
        assertFalse(json.has("view"), "the old shared view is no longer written");

        TerminalPrefs<StoredKey<?>> loaded = new TerminalPrefs<>();
        TerminalPrefsFile.read(JsonParser.parseString(json.toString()).getAsJsonObject(), JsonOps.INSTANCE, loaded);
        assertEquals(chemicalsOnly, loaded.choice(TerminalKind.TERMINAL));
        assertEquals(noFluids, loaded.choice(TerminalKind.PATTERN));
        assertEquals(ResourceTypeChoice.ALL, loaded.choice(TerminalKind.CRAFTING));
        assertEquals(List.of("@minecraft"), loaded.tabs());
        assertEquals(TerminalSize.FIT, loaded.size(TerminalKind.PATTERN));
        assertEquals(TerminalSize.TALL, loaded.size(TerminalKind.TERMINAL));
        assertEquals(TerminalSize.SMALL, loaded.size(TerminalKind.CRAFTING));
    }

    /** The rail starts expanded; a collapse is saved, and a file without the key stays expanded. */
    @Test
    void theRailStateSurvivesTheFile() {
        TerminalPrefs<StoredKey<?>> saved = new TerminalPrefs<>();
        assertTrue(saved.railExpanded());
        assertTrue(TerminalPrefsFile.write(saved, JsonOps.INSTANCE).get("railExpanded").getAsBoolean());
        saved.setRailExpanded(false);
        assertTrue(saved.isDirty());
        JsonObject json = TerminalPrefsFile.write(saved, JsonOps.INSTANCE);

        TerminalPrefs<StoredKey<?>> loaded = new TerminalPrefs<>();
        TerminalPrefsFile.read(JsonParser.parseString(json.toString()).getAsJsonObject(), JsonOps.INSTANCE, loaded);
        assertFalse(loaded.railExpanded());
        assertFalse(loaded.isDirty());

        TerminalPrefsFile.read(JsonParser.parseString("{}").getAsJsonObject(), JsonOps.INSTANCE, loaded);
        assertTrue(loaded.railExpanded());
    }

    /** The last tab of each rail group survives the file; a file without it has none. */
    @Test
    void theLastTabOfAGroupSurvivesTheFile() {
        TerminalPrefs<StoredKey<?>> saved = new TerminalPrefs<>();
        assertEquals(null, saved.groupTab("maxtech_storage:group_crafting"));
        saved.setGroupTab("maxtech_storage:group_crafting", "maxtech_storage:order_list");
        assertTrue(saved.isDirty());
        JsonObject json = TerminalPrefsFile.write(saved, JsonOps.INSTANCE);

        TerminalPrefs<StoredKey<?>> loaded = new TerminalPrefs<>();
        TerminalPrefsFile.read(JsonParser.parseString(json.toString()).getAsJsonObject(), JsonOps.INSTANCE, loaded);
        assertEquals("maxtech_storage:order_list", loaded.groupTab("maxtech_storage:group_crafting"));
        assertFalse(loaded.isDirty());
        TerminalPrefsFile.read(JsonParser.parseString("{}").getAsJsonObject(), JsonOps.INSTANCE, loaded);
        assertEquals(null, loaded.groupTab("maxtech_storage:group_crafting"));
    }

    /** The search history survives the file in order; a file without it has none. */
    @Test
    void theSearchHistorySurvivesTheFile() {
        TerminalPrefs<StoredKey<?>> saved = new TerminalPrefs<>();
        saved.recordSearch("iron");
        saved.recordSearch("gold");
        JsonObject json = TerminalPrefsFile.write(saved, JsonOps.INSTANCE);

        TerminalPrefs<StoredKey<?>> loaded = new TerminalPrefs<>();
        TerminalPrefsFile.read(JsonParser.parseString(json.toString()).getAsJsonObject(), JsonOps.INSTANCE, loaded);
        assertEquals(List.of("gold", "iron"), loaded.history().entries());
        TerminalPrefsFile.read(JsonParser.parseString("{}").getAsJsonObject(), JsonOps.INSTANCE, loaded);
        assertEquals(List.of(), loaded.history().entries());
    }

    /** An old file's shared view becomes the same ticks on every terminal type that has no choice of its own. */
    @Test
    void anOldViewMigratesToTicks() {
        TerminalPrefs<StoredKey<?>> loaded = new TerminalPrefs<>();
        TerminalPrefsFile.read(JsonParser.parseString("{\"view\":\"items\"}").getAsJsonObject(), JsonOps.INSTANCE,
                loaded);
        for (TerminalKind kind : TerminalKind.values()) {
            ResourceTypeChoice choice = loaded.choice(kind);
            assertTrue(choice.shows(ResourceTypeChoice.ITEM), kind + ": items");
            assertFalse(choice.shows(FLUID), kind + ": no fluids");
            assertFalse(choice.shows(CHEMICAL), kind + ": no chemicals");
        }
        TerminalPrefsFile.read(JsonParser
                .parseString("{\"view\":\"fluids\",\"kinds\":{\"pattern\":{\"only\":[\"maxtech_lib:item\"]}}}")
                .getAsJsonObject(), JsonOps.INSTANCE, loaded);
        ResourceTypeChoice terminal = loaded.choice(TerminalKind.TERMINAL);
        assertFalse(terminal.shows(ResourceTypeChoice.ITEM), "fluids view: no items");
        assertTrue(terminal.shows(FLUID) && terminal.shows(CHEMICAL), "fluids view: every other kind");
        assertEquals(ResourceTypeChoice.only(Set.of(ResourceTypeChoice.ITEM)), loaded.choice(TerminalKind.PATTERN),
                "a saved choice wins over the old view");
    }

    /** An old file's sizes map to the nearest preset: tall (three rows) is medium now, fill is fit. */
    @Test
    void oldSizesMapToTheNearestPreset() {
        TerminalPrefs<StoredKey<?>> loaded = new TerminalPrefs<>();
        TerminalPrefsFile.read(JsonParser
                .parseString("{\"sizes\":{\"terminal\":\"tall\",\"crafting\":\"small\",\"pattern\":\"fill\"}}")
                .getAsJsonObject(), JsonOps.INSTANCE, loaded);
        assertEquals(TerminalSize.MEDIUM, loaded.size(TerminalKind.TERMINAL));
        assertEquals(TerminalSize.SMALL, loaded.size(TerminalKind.CRAFTING));
        assertEquals(TerminalSize.FIT, loaded.size(TerminalKind.PATTERN));
        assertEquals(TerminalSize.MEDIUM, TerminalSize.fromLegacy("tall"));
    }

    @Test
    void unknownSizesAreSkipped() {
        TerminalPrefs<StoredKey<?>> loaded = new TerminalPrefs<>();
        TerminalPrefsFile.read(JsonParser
                .parseString("{\"sizes\":{\"crafting\":\"fill\",\"robot\":\"tall\",\"pattern\":3}}").getAsJsonObject(),
                JsonOps.INSTANCE, loaded);
        assertEquals(TerminalSize.FIT, loaded.size(TerminalKind.CRAFTING));
        assertEquals(TerminalSize.SMALL, loaded.size(TerminalKind.PATTERN), "a size that is not a string");
        assertEquals(1, loaded.sizes().size(), "an unknown kind is skipped");
    }

    @Test
    void anOlderFileWithoutAViewShowsAll() {
        TerminalPrefs<StoredKey<?>> loaded = new TerminalPrefs<>();
        loaded.setChoice(TerminalKind.TERMINAL, ResourceTypeChoice.NONE);
        TerminalPrefsFile.read(JsonParser.parseString("{\"pins\":[],\"tabs\":[\"x\"]}").getAsJsonObject(),
                JsonOps.INSTANCE, loaded);
        assertEquals(ResourceTypeChoice.ALL, loaded.choice(TerminalKind.TERMINAL));
        TerminalPrefsFile.read(JsonParser.parseString("{\"view\":7}").getAsJsonObject(), JsonOps.INSTANCE, loaded);
        assertEquals(ResourceTypeChoice.ALL, loaded.choice(TerminalKind.TERMINAL), "a view that is not a string");
    }
}
