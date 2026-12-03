package dev.silencebound.maxtech.lib.client.showcase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Screenshot mode's hiding on a fake level: the sign and post stay hidden when the server sends them again, markers
 * that come into view after hiding are hidden too, and restoring puts back what the server sent last.
 */
class PadHiderTest {
    private static final BlockPos SIGN = new BlockPos(5, 0, 0);
    private static final BlockPos POST = new BlockPos(9, 0, 0);

    /** A marker: visible or not. */
    private static final class Marker {
        boolean visible = true;
        boolean removed;
    }

    /** Blocks as names ("air" for none) and data strings; markers in a list. */
    private static final class FakeLevel implements PadHider.View<String, String, Marker> {
        final Map<BlockPos, String> blocks = new HashMap<>();
        final Map<BlockPos, String> data = new HashMap<>();
        final List<Marker> markers = new ArrayList<>();

        @Override
        public String block(BlockPos pos) {
            return blocks.getOrDefault(pos, "air");
        }

        @Override
        public boolean isAir(String state) {
            return state.equals("air");
        }

        @Override
        public @Nullable String data(BlockPos pos) {
            return data.get(pos);
        }

        @Override
        public void clear(BlockPos pos) {
            blocks.remove(pos);
            data.remove(pos);
        }

        @Override
        public void put(BlockPos pos, String state, @Nullable String saved) {
            blocks.put(pos, state);
            if (saved != null) {
                data.put(pos, saved);
            }
        }

        @Override
        public List<Marker> markers() {
            List<Marker> out = new ArrayList<>();
            for (Marker marker : markers) {
                if (!marker.removed) {
                    out.add(marker);
                }
            }
            return out;
        }

        @Override
        public String hideMarker(Marker marker) {
            marker.visible = false;
            return "shown";
        }

        @Override
        public void showMarker(Marker marker, String saved) {
            marker.visible = saved.equals("shown");
        }

        @Override
        public boolean gone(Marker marker) {
            return marker.removed;
        }
    }

    private static FakeLevel pad() {
        FakeLevel level = new FakeLevel();
        level.blocks.put(SIGN, "sign");
        level.data.put(SIGN, "Title");
        level.blocks.put(POST, "lectern");
        level.markers.add(new Marker());
        return level;
    }

    @Test
    void hidesTheSignThePostAndTheMarkers() {
        FakeLevel level = pad();
        PadHider<String, String, Marker> hider = new PadHider<>(level);
        hider.hide(List.of(SIGN, POST));
        assertEquals("air", level.block(SIGN));
        assertEquals("air", level.block(POST));
        assertFalse(level.markers.get(0).visible);
        hider.restore();
        assertEquals("sign", level.block(SIGN));
        assertEquals("Title", level.data(SIGN));
        assertEquals("lectern", level.block(POST));
        assertTrue(level.markers.get(0).visible);
    }

    @Test
    void aSignTheServerSendsAgainIsHiddenAgainAndComesBackAsSent() {
        FakeLevel level = pad();
        PadHider<String, String, Marker> hider = new PadHider<>(level);
        hider.hide(List.of(SIGN, POST));
        // A block update from the server puts the sign back, with new text.
        level.blocks.put(SIGN, "sign");
        level.data.put(SIGN, "New title");
        hider.tick();
        assertEquals("air", level.block(SIGN), "the sign showed again");
        hider.restore();
        assertEquals("New title", level.data(SIGN), "the sign came back as the server sent it last");
    }

    @Test
    void aMarkerThatComesIntoViewLaterIsHiddenToo() {
        FakeLevel level = pad();
        PadHider<String, String, Marker> hider = new PadHider<>(level);
        hider.hide(List.of(SIGN, POST));
        Marker late = new Marker();
        level.markers.add(late);
        hider.tick();
        assertFalse(late.visible, "a marker loaded after hiding stayed visible");
        assertEquals(2, hider.hiddenMarkers());
        level.markers.get(0).removed = true;
        hider.tick();
        assertEquals(1, hider.hiddenMarkers(), "a removed marker is still held");
        hider.restore();
        assertTrue(late.visible);
    }

    @Test
    void restoringLeavesWhatTheServerPutThereSince() {
        FakeLevel level = pad();
        PadHider<String, String, Marker> hider = new PadHider<>(level);
        hider.hide(List.of(SIGN));
        hider.restore();
        level.blocks.put(SIGN, "stone");
        hider.restore();
        assertEquals("stone", level.block(SIGN));
        assertEquals(0, hider.hiddenBlocks());
    }
}
