package dev.silencebound.maxtech.storage.hologram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.silencebound.maxtech.storage.network.AccessLevel;
import org.junit.jupiter.api.Test;

class ProjectorSettingsTest {
    @Test
    void fieldIdsFollowDeclarationOrder() {
        ProjectorSettings.Field[] fields = ProjectorSettings.Field.values();
        for (int i = 0; i < fields.length; i++) {
            assertEquals(i, fields[i].id(), fields[i].name());
        }
    }

    @Test
    void outOfRangeValuesAreClamped() {
        ProjectorSettings wild = new ProjectorSettings(500, -3, 9999, -9999, -500, 720, -400, true, false, true,
                ProjectionStyle.PANEL, 99, AccessLevel.NONE);
        assertEquals(AccessLevel.VIEW, wild.pressLevel());
        assertEquals(ProjectorSettings.MAX_NEAR, wild.nearRange());
        assertEquals(ProjectorSettings.MIN_NEAR,
                ProjectorSettings.DEFAULT.with(ProjectorSettings.Field.NEAR_RANGE, 0).nearRange());
        assertEquals(ProjectorSettings.MAX_SIZE, wild.width());
        assertEquals(1, wild.height());
        assertEquals(ProjectorSettings.MAX_OFFSET, wild.offsetX());
        assertEquals(ProjectorSettings.MIN_OFFSET_Y, wild.offsetY());
        assertEquals(-ProjectorSettings.MAX_OFFSET, wild.distance());
        assertEquals(ProjectorSettings.MAX_ANGLE, wild.yaw());
        assertEquals(-ProjectorSettings.MAX_TILT, wild.tilt());
    }

    @Test
    void stepsStayWithinTheGroupSize() {
        ProjectorSettings settings = ProjectorSettings.DEFAULT.with(ProjectorSettings.Field.WIDTH, 3);
        ProjectorSettings stepped = settings.step(ProjectorSettings.Field.WIDTH, true, false, 3, 3);
        assertEquals(3, stepped.width(), "a basic projector stops at 3");
        assertEquals(4, settings.step(ProjectorSettings.Field.WIDTH, true, false, 8, 8).width());
        ProjectorSettings tilted = ProjectorSettings.DEFAULT.step(ProjectorSettings.Field.TILT, false, true, 3, 3);
        assertEquals(-15, tilted.tilt(), "a sneaking click takes the large step");
        assertEquals(1, ProjectorSettings.DEFAULT.with(ProjectorSettings.Field.HEIGHT, 1)
                .step(ProjectorSettings.Field.HEIGHT, false, false, 3, 3).height(), "never below 1");
    }

    @Test
    void fittedShrinksOnlyWhatIsTooLarge() {
        ProjectorSettings big = ProjectorSettings.DEFAULT.with(ProjectorSettings.Field.WIDTH, 8)
                .with(ProjectorSettings.Field.HEIGHT, 6);
        ProjectorSettings fitted = big.fitted(3, 8);
        assertEquals(3, fitted.width());
        assertEquals(6, fitted.height());
        assertSame(big, big.fitted(8, 8), "settings that fit stay the same object");
    }

    @Test
    void codecKeepsEveryValue() {
        ProjectorSettings settings = new ProjectorSettings(5, 4, -12, 30, 7, -45, 15, true, false, true,
                ProjectionStyle.CHART, 13, AccessLevel.LOGIC);
        ProjectorSettings read = ProjectorSettings.CODEC
                .parse(JsonOps.INSTANCE, ProjectorSettings.CODEC.encodeStart(JsonOps.INSTANCE, settings).getOrThrow())
                .getOrThrow();
        assertEquals(settings, read);
    }

    @Test
    void savesWithoutAStyleLoadAsPanels() {
        JsonObject old = new JsonObject();
        old.addProperty("width", 3);
        ProjectorSettings read = ProjectorSettings.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow();
        assertEquals(ProjectionStyle.PANEL, read.style());
        assertEquals(3, read.width());
        assertEquals(ProjectionStyle.ITEM, ProjectionStyle.PANEL.next());
        assertEquals(ProjectionStyle.BUTTON, ProjectionStyle.CHART.next());
        assertEquals(ProjectionStyle.PANEL, ProjectionStyle.BUTTON.next());
        assertEquals(ProjectorSettings.DEFAULT_NEAR, read.nearRange(), "saves before the range load with the default");
        assertEquals(ProjectionStyle.PANEL, ProjectionStyle.byId(99));
    }

    @Test
    void groupCapacityIsTheSumOfItsProjectors() {
        assertEquals(6, ProjectorGroups.capacity(3, 3));
        assertEquals(11, ProjectorGroups.capacity(3, 8));
        assertEquals(ProjectorSettings.MAX_SIZE, ProjectorGroups.capacity(8, 8, 8, 8, 8, 8, 8, 8, 8));
    }

    @Test
    void drawScalesWithProjectorsAndArea() {
        assertEquals(10 + 6 * 4, ProjectorPower.drawPerSecond(1, 6, 10, 4));
        assertEquals(3 * 10 + 18 * 4, ProjectorPower.drawPerSecond(3, 18, 10, 4));
        assertEquals(0, ProjectorPower.drawPerSecond(2, 4, -5, -1), "negative config values draw nothing");
    }
}
