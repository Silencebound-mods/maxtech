package dev.silencebound.maxtech.storage.terminal.client;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/**
 * Every sprite the rail draws has a PNG in the mod's resources, so a renamed or missing icon fails here and not as a
 * purple square.
 */
class RailIconsTest {
    @Test
    void everyRailSpriteHasATexture() {
        List<ResourceLocation> sprites = new ArrayList<>(
                List.of(TerminalRail.FILTER_ICON, TerminalRail.ITEMS_ICON, TerminalRail.SEARCHES_ICON,
                        TerminalRail.SAVE_SEARCH_ICON, TerminalRail.COLLAPSE_ICON, TerminalRail.EXPAND_ICON));
        for (TerminalTabGroup group : TerminalTabs.groups()) {
            sprites.add(group.icon());
        }
        for (ResourceLocation sprite : sprites) {
            String path = "assets/" + sprite.getNamespace() + "/textures/gui/sprites/" + sprite.getPath() + ".png";
            assertNotNull(getClass().getClassLoader().getResource(path), path);
        }
    }
}
