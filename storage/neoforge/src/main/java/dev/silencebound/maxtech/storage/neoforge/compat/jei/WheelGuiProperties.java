package dev.silencebound.maxtech.storage.neoforge.compat.jei;

import dev.silencebound.maxtech.storage.tool.wheel.client.WheelScreen;
import mezz.jei.api.gui.handlers.IGuiProperties;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;

/** The request wheel's bounds for JEI: the ring, so JEI's ingredient list sits beside it and takes drops onto it. */
final class WheelGuiProperties implements IGuiProperties {
    private final WheelScreen screen;
    private final Rect2i bounds;

    private WheelGuiProperties(WheelScreen screen) {
        this.screen = screen;
        this.bounds = screen.bounds();
    }

    static IGuiProperties of(WheelScreen screen) {
        return new WheelGuiProperties(screen);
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
