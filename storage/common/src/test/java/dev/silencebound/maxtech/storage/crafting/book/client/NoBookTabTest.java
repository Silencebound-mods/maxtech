package dev.silencebound.maxtech.storage.crafting.book.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import dev.silencebound.maxtech.storage.crafting.client.CraftingScreens;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * The terminal's rail has no Recipe Book tab, on every terminal (wireless and universal ones share the rail's tabs):
 * the book and its editor open only from the encoding terminal's Recipe Book button. Registering the tabs needs the
 * game, so this checks the code that did it: the crafting tabs' registration names no book screen, and neither book
 * screen registers a tab or lights one on the rail.
 */
class NoBookTabTest {
    private static boolean declares(Class<?> type, String method) {
        for (Method declared : type.getDeclaredMethods()) {
            if (declared.getName().equals(method)) {
                return true;
            }
        }
        return false;
    }

    @Test
    void craftingTabsNameNoBookScreen() throws IOException {
        String path = CraftingScreens.class.getName().replace('.', '/') + ".class";
        try (InputStream in = CraftingScreens.class.getClassLoader().getResourceAsStream(path)) {
            assertNotNull(in, path);
            String constants = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
            assertFalse(constants.contains("RecipeBookScreen"), "CraftingScreens registers the Recipe Book screen");
            assertFalse(constants.contains("RecipeEditorScreen"), "CraftingScreens registers the recipe editor");
        }
    }

    @Test
    void bookScreensAreNoRailTabs() {
        assertFalse(declares(RecipeBookScreen.class, "registerTab"), "the Recipe Book registers a terminal tab");
        assertFalse(declares(RecipeBookScreen.class, "railTab"), "the Recipe Book lights a rail tab");
        assertFalse(declares(RecipeEditorScreen.class, "railTab"), "the recipe editor lights a rail tab");
    }
}
