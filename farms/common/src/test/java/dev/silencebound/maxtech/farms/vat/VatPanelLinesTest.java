package dev.silencebound.maxtech.farms.vat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.silencebound.maxtech.farms.vat.VatPanelLines.Kind;
import dev.silencebound.maxtech.farms.vat.VatPanelLines.Line;
import dev.silencebound.maxtech.lib.api.menu.MenuStatus;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/**
 * The gel vat's hologram panel: a running vat's lines and their values, a vat that does not run shows its status in
 * place of the kills and the bar, an empty vat its name and "No specimen"; seconds and the cycle's progress.
 */
class VatPanelLinesTest {
    private static final ResourceLocation ENDERMAN = ResourceLocation.withDefaultNamespace("enderman");
    private static final Component NAME = Component.literal("Enderman");

    private static VatPanel panel(VatStatus status, long phase) {
        return new VatPanel(ENDERMAN, 0.6F, 2.9F, status, 2, 5, 5, 3, 4, 58, 180, 104, phase);
    }

    @Test
    void aRunningVatShowsItsValuesAndTheBar() {
        List<Line> lines = VatPanelLines.of(panel(VatStatus.RUNNING, 20), NAME);
        assertArrayEquals(new Kind[]{Kind.TITLE, Kind.TEXT, Kind.BAR, Kind.BAR, Kind.BAR, Kind.TEXT, Kind.TEXT,
                Kind.TEXT, Kind.PROGRESS}, kinds(lines));
        assertEquals(NAME, lines.get(0).text());
        TranslatableContents classLine = translatable(lines.get(1));
        assertEquals(VatPanelLines.CLASS_KEY, classLine.getKey());
        assertEquals("specimen.maxtech_farms.danger_class.ii",
                ((TranslatableContents) ((Component) classLine.getArgs()[0]).getContents()).getKey());
        assertEquals(5, classLine.getArgs()[1], "generation");
        assertEquals(VatPanelLines.GROWTH_KEY, translatable(lines.get(2)).getKey());
        assertEquals(0.5F, lines.get(2).bar(), "Growth 5 of 10");
        assertEquals(0.3F, lines.get(3).bar(), 1.0E-6F, "Gain 3");
        assertEquals(0.4F, lines.get(4).bar(), 1.0E-6F, "Strength 4");
        assertLine(lines.get(5), VatPanelLines.CHANCE_KEY, 58);
        assertLine(lines.get(6), VatPanelLines.CYCLE_KEY, "9");
        assertLine(lines.get(7), VatPanelLines.KILLS_KEY, 104);
    }

    @Test
    void aLockedVatShowsItsStatusInsteadOfKills() {
        List<Line> lines = VatPanelLines.of(panel(VatStatus.NEEDS_RESEARCH, -1), NAME);
        assertArrayEquals(
                new Kind[]{Kind.TITLE, Kind.TEXT, Kind.BAR, Kind.BAR, Kind.BAR, Kind.TEXT, Kind.TEXT, Kind.STATUS},
                kinds(lines));
        Line status = lines.get(7);
        assertEquals(VatStatus.NEEDS_RESEARCH.translationKey(), translatable(status).getKey());
        assertEquals(MenuStatus.Tone.ERROR, status.tone());
        assertEquals(MenuStatus.Tone.WARN, VatPanelLines.of(panel(VatStatus.PAUSED, -1), NAME).get(7).tone());
    }

    @Test
    void anEmptyVatShowsItsNameAndNoSpecimen() {
        List<Line> lines = VatPanelLines.of(new VatPanel(), NAME);
        assertArrayEquals(new Kind[]{Kind.TITLE, Kind.STATUS}, kinds(lines));
        assertEquals(VatMenu.TITLE_KEY, translatable(lines.get(0)).getKey());
        assertEquals(VatStatus.EMPTY.translationKey(), translatable(lines.get(1)).getKey());
        assertEquals(MenuStatus.Tone.OFF, lines.get(1).tone());
    }

    @Test
    void secondsShowATenthUnderTen() {
        assertEquals("9", VatPanelLines.seconds(180));
        assertEquals("4.5", VatPanelLines.seconds(90));
        assertEquals("0.5", VatPanelLines.seconds(10));
        assertEquals("0", VatPanelLines.seconds(1));
        assertEquals("10", VatPanelLines.seconds(200));
        assertEquals("13", VatPanelLines.seconds(250), "rounded");
    }

    @Test
    void progressFollowsThePhaseCycleAfterCycle() {
        // A 180-tick cycle whose rolls fall on game times 20, 200, 380 ...
        VatPanel running = panel(VatStatus.RUNNING, 20);
        assertEquals(0F, running.progress(20, 0F), "a roll just now");
        assertEquals(0.5F, running.progress(110, 0F), 1.0E-6F, "half way");
        assertEquals(0.5F, running.progress(110 + 180 * 1000, 0F), 1.0E-6F, "a thousand cycles on");
        assertEquals(179.5F / 180F, running.progress(199, 0.5F), 1.0E-6F, "just before the next");
        assertEquals(0F, panel(VatStatus.PAUSED, -1).progress(110, 0F), "no cycle runs");
    }

    private static Kind[] kinds(List<Line> lines) {
        Kind[] kinds = new Kind[lines.size()];
        for (int i = 0; i < kinds.length; i++) {
            kinds[i] = lines.get(i).kind();
        }
        return kinds;
    }

    private static TranslatableContents translatable(Line line) {
        return (TranslatableContents) line.text().getContents();
    }

    private static void assertLine(Line line, String key, Object value) {
        TranslatableContents contents = translatable(line);
        assertEquals(key, contents.getKey());
        assertEquals(value, contents.getArgs()[0]);
    }
}
