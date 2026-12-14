package dev.silencebound.maxtech.farms.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.silencebound.maxtech.farms.rack.RackPanel;
import dev.silencebound.maxtech.farms.rack.RackPanelLines;
import dev.silencebound.maxtech.farms.stall.StallPanel;
import dev.silencebound.maxtech.farms.vat.VatPanelLines;
import dev.silencebound.maxtech.farms.vat.VatPanelLines.Kind;
import dev.silencebound.maxtech.farms.vat.VatPanelLines.Line;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;
import dev.silencebound.maxtech.lib.neoforge.testing.RecordingBuffers;
import dev.silencebound.maxtech.lib.testing.Faces;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/**
 * What a rack's hologram paints on its panels ({@link RackHologramRenderer#paint}, through {@link VatHologram}, which
 * the vats' panels share): the Full and Idle markers, and a panel with every kind of line, its bars and progress bar at
 * empty, part and full. The panel itself is Lib's ({@code Holograms}), and the text is not drawn here (the test font
 * has no glyphs).
 */
class RackHologramRendererTest {
    private static final float[] FILLS = {0F, 0.37F, 1F};

    @Test
    void panelsDoNotZFight() {
        StallHologramRenderer renderer = new StallHologramRenderer(TestAtlas.context(TestAtlas.font()));
        for (RackPanel.Marker marker : new RackPanel.Marker[]{RackPanel.Marker.FULL, RackPanel.Marker.IDLE}) {
            RackHologramRenderer.Part<StallPanel> part = new RackHologramRenderer.Part<>();
            part.layout = renderer.hologram.layout(RackPanelLines.marker(marker), 38);
            RecordingBuffers buffers = RecordingBuffers.withUvKeys();
            renderer.paint(part, new PoseStack(), buffers, 1F, part.layout.height(), 0F);
            Faces.assertNoOverlaps("marker " + marker, buffers.faces(), 1.0E-4);
        }
        for (float fill : FILLS) {
            List<Line> lines = List.of(new Line(Kind.TITLE, Component.literal("Title"), 0F, MenuStatus.Tone.OK),
                    new Line(Kind.TEXT, Component.literal("Some text"), 0F, MenuStatus.Tone.OK),
                    new Line(Kind.BAR, Component.literal("Water"), fill, MenuStatus.Tone.OK),
                    new Line(Kind.BAR, Component.literal("Light level"), 1F - fill, MenuStatus.Tone.OK),
                    new Line(Kind.STATUS, Component.literal("Running"), 0F, MenuStatus.Tone.OK),
                    new Line(Kind.PROGRESS, Component.empty(), 0F, MenuStatus.Tone.OK));
            VatHologram.Layout layout = renderer.hologram.layout(lines);
            RecordingBuffers buffers = RecordingBuffers.withUvKeys();
            renderer.hologram.paint(layout, fill, new PoseStack(), buffers, layout.height());
            if (buffers.faces().isEmpty()) {
                throw new AssertionError("the panel drew no bars at " + fill);
            }
            Faces.assertNoOverlaps("panel at " + fill, buffers.faces(), 1.0E-4);
        }
    }
}
