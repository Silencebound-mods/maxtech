package dev.silencebound.maxtech.storage.neoforge.compat.polymorph;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.silencebound.maxtech.storage.terminal.crafting.CraftingRecipeChoice;
import org.junit.jupiter.api.Test;

/** Without Polymorph the compat installs nothing and loads none of its classes. */
class PolymorphCompatTest {
    @Test
    void absentPolymorphInstallsNothing() {
        // The unit test classpath has no Polymorph (compile-only), as a game without the mod.
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("com.illusivesoulworks.polymorph.api.PolymorphApi"));
        CraftingRecipeChoice.install(null);
        PolymorphCompat.install(false);
        assertFalse(CraftingRecipeChoice.installed(), "no chooser without Polymorph");
    }
}
