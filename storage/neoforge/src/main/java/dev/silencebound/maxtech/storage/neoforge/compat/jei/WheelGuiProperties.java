package dev.silencebound.maxtech.storage.neoforge.compat.jei;

import dev.silencebound.maxtech.storage.crafting.book.client.RecipeEditorScreen;
import dev.silencebound.maxtech.storage.tool.wheel.client.WheelScreen;
import mezz.jei.api.gui.handlers.IGuiProperties;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;

/**
 * The bounds of a screen that is no container screen, for JEI: the request wheel's ring and the recipe editor's panel,
 * so JEI's ingredient list sits beside them and takes drops onto them.
 */
final class WheelGuiProperties implements IGuiProperties {
    private final Screen screen;
    private final Rect2i bounds;

    private WheelGuiProperties(Screen screen, Rect2i bounds) {
        this.screen = screen;
        this.bounds = bounds;
    }

    static IGuiProperties of(WheelScreen screen) {
        return new WheelGuiProperties(screen, screen.bounds());
    }

    static IGuiProperties of(RecipeEditorScreen screen) {
        return new WheelGuiProperties(screen, screen.bounds());
    }

    @Override
    public Class<? extends Screen> screenClass() {
        return screen.getClass();
    }

    @Override
    public int guiLeft() {
        return bounds.getX();
    }

    @Override
    public int guiTop() {
        return bounds.getY();
    }

    @Override
    public int guiXSize() {
        return bounds.getWidth();
    }

    @Override
    public int guiYSize() {
        return bounds.getHeight();
    }

    @Override
    public int screenWidth() {
        return screen.width;
    }

    @Override
    public int screenHeight() {
        return screen.height;
    }
}
